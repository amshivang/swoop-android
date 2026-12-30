// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

import CoreBluetooth
import Foundation

final class PairController: NSObject, ObservableObject, CBPeripheralManagerDelegate {
    enum Phase: Equatable {
        case entry
        case startingBluetooth
        case advertising(deviceName: String)
        case museConnected(deviceName: String)
        case verifying
        case ready(qrJson: String, deviceName: String)
        case failed(String)
    }

    @Published var phase: Phase = .entry
    @Published var sdkToken: String = ""
    @Published var errorMessage: String?

    private let serviceUUID = CBUUID(string: MuseProtocolConstants.serviceUUID)
    private let rxChar = CBMutableCharacteristic(
        type: CBUUID(string: MuseProtocolConstants.rxUUID),
        properties: [.write, .writeWithoutResponse],
        value: nil,
        permissions: [.writeable]
    )
    private let txChar = CBMutableCharacteristic(
        type: CBUUID(string: MuseProtocolConstants.txUUID),
        properties: [.read, .notify],
        value: nil,
        permissions: [.readable]
    )

    private var manager: CBPeripheralManager?
    private var responder: MusePairingResponder?
    private var central: CBCentral?
    private var owner: UUID?
    private var queue = [Data]()
    private var lastSent = Data()
    private var serviceAdded = false

    func startPairing() {
        let trimmed = sdkToken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard MusePairingResponder.looksLikeSdkToken(trimmed) else {
            errorMessage = "Enter a valid SDK token starting with mgst_."
            return
        }
        errorMessage = nil
        resetBle()
        let resp = MusePairingResponder(sdkToken: trimmed)
        responder = resp
        phase = .startingBluetooth
        let mgr = CBPeripheralManager(delegate: self, queue: .main)
        manager = mgr
        if mgr.state == .poweredOn {
            publishService(on: mgr)
        }
    }

    func reset() {
        resetBle()
        errorMessage = nil
        phase = .entry
    }

    func stop() {
        resetBle()
    }

    private func resetBle() {
        if let mgr = manager {
            mgr.stopAdvertising()
            mgr.removeAllServices()
        }
        serviceAdded = false
        central = nil
        owner = nil
        queue.removeAll()
        lastSent = Data()
        responder = nil
    }

    private func publishService(on peripheral: CBPeripheralManager) {
        guard !serviceAdded else { return }
        serviceAdded = true
        let service = CBMutableService(type: serviceUUID, primary: true)
        service.characteristics = [rxChar, txChar]
        peripheral.add(service)
    }

    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        switch peripheral.state {
        case .unknown, .resetting:
            break
        case .poweredOn:
            publishService(on: peripheral)
        case .unauthorized:
            phase = .failed("Allow Bluetooth access for Swoop Muse Pair in System Settings › Privacy & Security › Bluetooth.")
        case .poweredOff:
            phase = .failed("Turn on Bluetooth on this Mac and try again.")
        default:
            phase = .failed("Bluetooth is unavailable on this Mac.")
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didAdd service: CBService, error: Error?) {
        guard let responder else { return }
        guard error == nil else {
            phase = .failed("Could not start the Bluetooth setup service.")
            return
        }
        peripheral.startAdvertising([
            CBAdvertisementDataServiceUUIDsKey: [serviceUUID],
            CBAdvertisementDataLocalNameKey: responder.advertisedName,
        ])
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        guard let responder else { return }
        guard error == nil else {
            phase = .failed("Could not advertise over Bluetooth.")
            return
        }
        phase = .advertising(deviceName: responder.advertisedName)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral, didSubscribeTo characteristic: CBCharacteristic) {
        guard characteristic.uuid == txChar.uuid, let responder, owner == nil || owner == central.identifier else { return }
        owner = central.identifier
        self.central = central
        peripheral.stopAdvertising()
        phase = .museConnected(deviceName: responder.advertisedName)
        drain()
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral, didUnsubscribeFrom characteristic: CBCharacteristic) {
        guard characteristic.uuid == txChar.uuid, owner == central.identifier, let responder else { return }
        if !responder.completed {
            responder.disconnected()
            self.central = nil
            owner = nil
            queue.removeAll()
            peripheral.startAdvertising([
                CBAdvertisementDataServiceUUIDsKey: [serviceUUID],
                CBAdvertisementDataLocalNameKey: responder.advertisedName,
            ])
            phase = .advertising(deviceName: responder.advertisedName)
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        guard central != nil,
              owner == request.central.identifier,
              request.characteristic.uuid == txChar.uuid,
              request.offset <= lastSent.count
        else {
            peripheral.respond(to: request, withResult: .readNotPermitted)
            return
        }
        request.value = lastSent.dropFirst(request.offset)
        peripheral.respond(to: request, withResult: .success)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveWrite requests: [CBATTRequest]) {
        guard let first = requests.first else { return }
        guard let owner, central != nil, let responder else {
            peripheral.respond(to: first, withResult: .writeNotPermitted)
            return
        }
        var writes = [Data]()
        for request in requests {
            guard request.characteristic.uuid == rxChar.uuid,
                  request.central.identifier == owner,
                  let data = request.value,
                  !data.isEmpty
            else {
                peripheral.respond(to: first, withResult: .writeNotPermitted)
                return
            }
            if request.offset == 0 {
                writes.append(data)
            } else if request.offset == writes.last?.count {
                writes[writes.count - 1].append(data)
            } else {
                peripheral.respond(to: first, withResult: .invalidOffset)
                return
            }
        }
        guard writes.allSatisfy({ $0.count <= BleFraming.maxMessageBytes }) else {
            peripheral.respond(to: first, withResult: .invalidAttributeValueLength)
            return
        }
        peripheral.respond(to: first, withResult: .success)

        let mtu = first.central.maximumUpdateValueLength + 3
        for data in writes {
            let step = responder.receive(data)
            enqueue(step.outgoing, mtu: mtu)
            if let record = step.provisioned {
                verifyAndFinish(record: record, mtu: mtu)
            }
        }
    }

    func peripheralManagerIsReady(toUpdateSubscribers peripheral: CBPeripheralManager) {
        drain()
    }

    private func enqueue(_ messages: [OutgoingMessage], mtu: Int) {
        for message in messages {
            for packet in message.packets(mtu: mtu) {
                if queue.count < 512 { queue.append(packet) }
            }
        }
        drain()
    }

    private func drain() {
        guard let central, let mgr = manager else { return }
        while let data = queue.first {
            guard mgr.updateValue(data, for: txChar, onSubscribedCentrals: [central]) else { return }
            lastSent = queue.removeFirst()
        }
    }

    private func verifyAndFinish(record: SwoopPairingRecord, mtu: Int) {
        phase = .verifying
        let apiRoot = MuseProtocolConstants.allowedApiUrls.contains(record.apiUrlV2)
            ? record.apiUrlV2.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
            : MuseProtocolConstants.defaultApiBase
        guard let url = URL(string: "\(apiRoot)/fetch_vms") else {
            finish(record: record, ok: false, mtu: mtu)
            return
        }
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = "GET"
        request.setValue("Bearer \(record.accessToken)", forHTTPHeaderField: "Authorization")
        request.setValue("1.0.0", forHTTPHeaderField: "X-API-Version")
        request.setValue("swoop-android/1.0.0", forHTTPHeaderField: "User-Agent")

        URLSession.shared.dataTask(with: request) { [weak self] _, response, _ in
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            DispatchQueue.main.async {
                self?.finish(record: record, ok: status == 200, mtu: mtu)
            }
        }.resume()
    }

    private func finish(record: SwoopPairingRecord, ok: Bool, mtu: Int) {
        guard let responder else { return }
        enqueue(responder.verified(ok), mtu: mtu)
        if ok, let qrJson = record.toSortedJsonString() {
            let name = responder.advertisedName
            phase = .ready(qrJson: qrJson, deviceName: name)
            manager?.stopAdvertising()
        } else {
            phase = .failed("Muse did not accept the pairing credentials. Restart pairing and try again.")
        }
    }
}

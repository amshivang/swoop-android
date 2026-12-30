// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

import CoreFoundation
import CryptoKit
import Foundation

enum MuseProtocolConstants {
    static let serviceUUID = "7fdd3d1c-38ea-46cf-8b46-314ecf5f240c"
    static let rxUUID = "4d593029-28a2-4a6e-a1f0-3c2d5e8f9b01"
    static let txUUID = "d75dc4ca-7b2b-4e9c-8f0a-1d2e3f4a5b6c"
    static let defaultApiBase = "https://api.muse.ai"
    static let defaultNoiseHost = "hatch.metaaivm.com"
    static let allowedApiUrls: Set<String> = ["https://api.muse.ai", "https://hatch-api.meta.ai"]
    static let allowedNoiseHosts: Set<String> = ["hatch.metaaivm.com"]
    static let pairingVersion = 5
    static let model = "hatch_link"
    static let cipherSuite = "p256-hkdf-sha256-aes-gcm-v1"
    static let policyApp = "confirm_app"
    static let authCommunity = "none"
    static let recordLabel = "hatch-link ble setup v1"
    static let sessionIdLabel = "hatch-link session id v1"
}

enum PairingCryptoError: Error {
    case status(String)
}

struct SwoopPairingRecord: Equatable {
    let nodeId: String
    let accessToken: String
    let refreshToken: String
    let username: String
    let apiUrl: String
    let apiUrlV2: String
    let noiseHost: String
    let preferredVmId: String
    let sdkToken: String

    func toSortedJsonString() -> String? {
        let dict: [String: Any] = [
            "node_id": nodeId,
            "access_token": accessToken,
            "refresh_token": refreshToken,
            "username": username,
            "api_url": apiUrl,
            "api_url_v2": apiUrlV2,
            "noise_host": noiseHost,
            "preferred_vm_id": preferredVmId,
            "sdk_token": sdkToken,
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: dict, options: [.sortedKeys, .withoutEscapingSlashes]) else {
            return nil
        }
        return String(data: data, encoding: .utf8)
    }
}

enum Base64Url {
    static func encode(_ data: Data) -> String {
        data.base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    static func decode(_ text: Any?, maxChars: Int = 4096) throws -> Data {
        guard let s = text as? String,
              !s.isEmpty,
              s.count <= maxChars,
              s.count % 4 != 1,
              s.unicodeScalars.allSatisfy({ ch in
                  (ch.value >= 65 && ch.value <= 90) ||
                  (ch.value >= 97 && ch.value <= 122) ||
                  (ch.value >= 48 && ch.value <= 57) ||
                  ch == "-" || ch == "_"
              })
        else {
            throw PairingCryptoError.status("error_pairing_invalid_hello")
        }
        var padded = s.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        let rem = padded.count % 4
        if rem > 0 { padded += String(repeating: "=", count: 4 - rem) }
        guard let out = Data(base64Encoded: padded) else {
            throw PairingCryptoError.status("error_pairing_invalid_hello")
        }
        return out
    }
}

enum MuseCrypto {
    static func randomBytes(_ count: Int) -> Data {
        var bytes = [UInt8](repeating: 0, count: count)
        let status = SecRandomCopyBytes(kSecRandomDefault, count, &bytes)
        precondition(status == errSecSuccess, "SecRandomCopyBytes failed")
        return Data(bytes)
    }

    static func sha256(_ parts: Data...) -> Data {
        var hasher = SHA256()
        for part in parts { hasher.update(data: part) }
        return Data(hasher.finalize())
    }

    static func hmacSha256(key: Data, data: Data) -> Data {
        let effectiveKey = key.isEmpty ? Data([0]) : key
        let mac = HMAC<SHA256>.authenticationCode(for: data, using: SymmetricKey(data: effectiveKey))
        return Data(mac)
    }

    static func hkdf(ikm: Data, salt: Data, info: Data, length: Int) -> Data {
        let prk = hmacSha256(key: salt.isEmpty ? Data(count: 32) : salt, data: ikm)
        return hkdfExpand(prk: prk, info: info, length: length)
    }

    static func hkdfExpand(prk: Data, info: Data, length: Int) -> Data {
        var out = Data()
        var previous = Data()
        var counter: UInt8 = 1
        while out.count < length {
            var input = Data()
            input.append(previous)
            input.append(info)
            input.append(counter)
            previous = hmacSha256(key: prk, data: input)
            out.append(previous)
            counter &+= 1
        }
        return out.prefix(length)
    }

    static func nonceIv(direction: UInt8, counter: UInt64) -> Data {
        var iv = Data(count: 12)
        iv[0] = direction
        var be = counter.bigEndian
        withUnsafeBytes(of: &be) { raw in
            iv.replaceSubrange(4..<12, with: raw)
        }
        return iv
    }

    static func aesGcmSeal(key: Data, nonce: Data, plaintext: Data, aad: Data) throws -> (ciphertext: Data, tag: Data) {
        let gcmNonce = try AES.GCM.Nonce(data: nonce)
        let box = try AES.GCM.seal(plaintext, using: SymmetricKey(data: key), nonce: gcmNonce, authenticating: aad)
        return (box.ciphertext, box.tag)
    }

    static func aesGcmOpen(key: Data, nonce: Data, ciphertext: Data, tag: Data, aad: Data) throws -> Data {
        let gcmNonce = try AES.GCM.Nonce(data: nonce)
        let box = try AES.GCM.SealedBox(nonce: gcmNonce, ciphertext: ciphertext, tag: tag)
        return try AES.GCM.open(box, using: SymmetricKey(data: key), authenticating: aad)
    }

    static func sortedJson(_ dict: [String: Any]) -> Data? {
        try? JSONSerialization.data(withJSONObject: dict, options: [.sortedKeys, .withoutEscapingSlashes])
    }
}

enum BleFraming {
    static let chunkMagic: UInt8 = 0xFE
    static let headerBytes = 3
    static let maxPacketBytes = 160
    static let maxChunks = 255
    static let maxMessageBytes = 8192

    static func encodeChunks(_ data: Data, mtu: Int) throws -> [Data] {
        let notifyMax = min(max(mtu - 3, 20), maxPacketBytes)
        let usable = max(1, notifyMax - headerBytes)
        if data.isEmpty { return [Data([chunkMagic, 0, 1])] }
        let total = (data.count + usable - 1) / usable
        guard total <= maxChunks else { throw PairingCryptoError.status("error_payload_too_large") }
        return (0..<total).map { i in
            let start = i * usable
            let end = min(start + usable, data.count)
            var packet = Data([chunkMagic, UInt8(i), UInt8(total)])
            packet.append(data[start..<end])
            return packet
        }
    }
}

final class BleChunkAssembler {
    private var buffer = Data()
    private var total = 0
    private var next = 0

    func reset() {
        buffer.removeAll(keepingCapacity: false)
        total = 0
        next = 0
    }

    func feed(_ packet: Data) -> Data? {
        if packet.count < BleFraming.headerBytes || packet[0] != BleFraming.chunkMagic {
            reset()
            return packet.count > BleFraming.maxMessageBytes ? nil : packet
        }
        let index = Int(packet[1])
        let tot = Int(packet[2])
        let fragment = packet.dropFirst(BleFraming.headerBytes)
        if tot == 0 {
            reset()
            return nil
        }
        if index == 0 || tot != total {
            reset()
            total = tot
        }
        if index != next || index >= total || buffer.count + fragment.count > BleFraming.maxMessageBytes {
            reset()
            return nil
        }
        buffer.append(fragment)
        next = index + 1
        if next < total { return nil }
        let message = buffer
        reset()
        return message
    }
}

enum OutgoingMessage {
    case json([String: Any])
    case rawStatus(String)

    func packets(mtu: Int) -> [Data] {
        switch self {
        case .json(let dict):
            guard let data = MuseCrypto.sortedJson(dict) else { return [] }
            return (try? BleFraming.encodeChunks(data, mtu: mtu)) ?? []
        case .rawStatus(let status):
            return [Data(status.utf8)]
        }
    }
}

final class MusePairingResponder {
    enum State { case idle, waitClientFinished, ready, provisioning }

    let nodeId: String
    let advertisedName: String
    let deviceId: String
    let mac: String
    let firmwareVersion: String
    private let sdkToken: String

    private var state: State = .idle
    private var rxKey: Data?
    private var txKey: Data?
    private var sessionIdB64 = ""
    private var rxCounter: UInt64 = 0
    private var txCounter: UInt64 = 0
    private var plaintextBlocked = false
    private(set) var completed = false
    private let assembler = BleChunkAssembler()

    private static let sensitiveActions: Set<String> = [
        "provision", "provision_v2", "wifi_scan", "ota", "device.ota", "unpair", "set_wifi", "set_auth",
    ]

    init(sdkToken: String, appVersion: String = "1.0.0") {
        let randomHex = MuseCrypto.randomBytes(3).map { String(format: "%02x", $0) }.joined()
        let b1 = randomHex.prefix(2)
        let b2 = randomHex.dropFirst(2).prefix(2)
        let b3 = randomHex.dropFirst(4).prefix(2)
        self.nodeId = "gadget-\(randomHex)"
        self.advertisedName = "MG-\(randomHex)"
        self.mac = "02:ad:70:\(b1):\(b2):\(b3)"
        self.deviceId = "hatch-link:\(mac)"
        self.firmwareVersion = appVersion
        self.sdkToken = sdkToken.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func looksLikeSdkToken(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.hasPrefix("mgst_") && trimmed.count >= 12
    }

    func resetSession() {
        state = .idle
        rxKey = nil
        txKey = nil
        sessionIdB64 = ""
        rxCounter = 0
        txCounter = 0
    }

    func disconnected() {
        guard !completed else { return }
        assembler.reset()
        plaintextBlocked = false
        resetSession()
    }

    func verified(_ ok: Bool) -> [OutgoingMessage] {
        if ok { completed = true }
        return [statusMessage(ok ? "auth_ok" : "error_auth_failed")]
    }

    func receive(_ write: Data) -> (outgoing: [OutgoingMessage], provisioned: SwoopPairingRecord?) {
        guard let message = assembler.feed(write) else { return ([], nil) }
        var outgoing = [OutgoingMessage]()
        let record = handle(raw: message, decrypted: false, outgoing: &outgoing)
        return (outgoing, record)
    }

    private func handle(raw: Data, decrypted: Bool, outgoing: inout [OutgoingMessage]) -> SwoopPairingRecord? {
        guard let obj = (try? JSONSerialization.jsonObject(with: raw)) as? [String: Any] else {
            outgoing.append(statusMessage("error_invalid_command"))
            return nil
        }
        let action = (obj["action"] as? String) ?? ""
        if !decrypted && action == "pairing_client_hello" {
            do {
                outgoing.append(.json(try handleHello(obj)))
                plaintextBlocked = true
            } catch PairingCryptoError.status(let s) {
                outgoing.append(statusMessage(s))
            } catch {
                outgoing.append(statusMessage("error_pairing_invalid_hello"))
            }
            return nil
        }
        if !decrypted && action == "pairing_encrypted" {
            do {
                let inner = try decrypt(obj)
                return handle(raw: inner, decrypted: true, outgoing: &outgoing)
            } catch PairingCryptoError.status(let s) {
                outgoing.append(statusMessage(s))
            } catch {
                outgoing.append(statusMessage("error_pairing_decrypt"))
            }
            return nil
        }
        if action == "get_device_info" {
            outgoing.append(.json(deviceInfo()))
            return nil
        }
        if !decrypted && plaintextBlocked {
            return nil
        }
        if !decrypted && Self.sensitiveActions.contains(action) {
            outgoing.append(statusMessage("error_encryption_required"))
            return nil
        }
        if decrypted && action == "pairing_client_finished" {
            if obj.count == 1 && state == .waitClientFinished && rxCounter == 1 {
                state = .ready
                outgoing.append(statusMessage("pairing_confirmed"))
            } else {
                resetSession()
                outgoing.append(statusMessage("error_pairing_decrypt"))
            }
            return nil
        }
        if decrypted && Self.sensitiveActions.contains(action) && !(state == .ready || state == .provisioning) {
            outgoing.append(statusMessage("error_pairing_confirm_required"))
            return nil
        }
        if decrypted && action == "wifi_scan" {
            let result: [String: Any] = [
                "type": "wifi_scan_result",
                "networks": [
                    ["ssid": "Use current connection", "rssi": -40, "secure": false] as [String: Any],
                ],
            ]
            if let wrapped = encryptJson(result) { outgoing.append(.json(wrapped)) }
            return nil
        }
        if decrypted && action == "provision_v2" {
            return handleProvision(obj, outgoing: &outgoing)
        }
        outgoing.append(statusMessage("error_unknown_action"))
        return nil
    }

    private func deviceInfo() -> [String: Any] {
        [
            "type": "device_info",
            "node_id": nodeId,
            "version": firmwareVersion,
            "device_id": deviceId,
            "mac": mac,
            "model": MuseProtocolConstants.model,
            "pairing_protocol": MuseProtocolConstants.pairingVersion,
            "pairing_auth": MuseProtocolConstants.authCommunity,
            "pairing_auth_epoch": 0,
            "pairing_policy": MuseProtocolConstants.policyApp,
            "build_sha": "",
            "network_ready": true,
        ]
    }

    private func handleHello(_ message: [String: Any]) throws -> [String: Any] {
        guard let versionNum = message["version"] as? NSNumber,
              CFGetTypeID(versionNum) != CFBooleanGetTypeID(),
              versionNum.intValue == MuseProtocolConstants.pairingVersion,
              (message["pairing_auth"] as? String) == MuseProtocolConstants.authCommunity,
              (message["pairing_policy"] as? String) == MuseProtocolConstants.policyApp
        else {
            throw PairingCryptoError.status("error_pairing_invalid_hello")
        }
        resetSession()
        let mobilePubData = try Base64Url.decode(message["mobile_pub"])
        let mobileNonce = try Base64Url.decode(message["mobile_nonce"])
        guard mobilePubData.count == 65, mobilePubData[0] == 0x04, mobileNonce.count == 16 else {
            throw PairingCryptoError.status("error_pairing_invalid_hello")
        }
        let deviceKey = P256.KeyAgreement.PrivateKey()
        let peerPub: P256.KeyAgreement.PublicKey
        do {
            peerPub = try P256.KeyAgreement.PublicKey(x963Representation: mobilePubData)
        } catch {
            resetSession()
            throw PairingCryptoError.status("error_pairing_invalid_hello")
        }
        let sharedSecret = try deviceKey.sharedSecretFromKeyAgreement(with: peerPub)
        let sharedData = sharedSecret.withUnsafeBytes { Data($0) }
        let devicePubData = deviceKey.publicKey.x963Representation
        let deviceNonce = MuseCrypto.randomBytes(16)

        let mobilePubB64 = Base64Url.encode(mobilePubData)
        let devicePubB64 = Base64Url.encode(devicePubData)
        let mobileNonceB64 = Base64Url.encode(mobileNonce)
        let deviceNonceB64 = Base64Url.encode(deviceNonce)

        let transcript = [
            "hatch-link-pairing-v\(MuseProtocolConstants.pairingVersion)",
            "version=\(MuseProtocolConstants.pairingVersion)",
            "initiator_role=mobile",
            "responder_role=link",
            "device_id=\(deviceId)",
            "node_id=\(nodeId)",
            "mac=\(mac)",
            "model=\(MuseProtocolConstants.model)",
            "firmware_version=\(firmwareVersion)",
            "selected_cipher_suite=\(MuseProtocolConstants.cipherSuite)",
            "pairing_auth=\(MuseProtocolConstants.authCommunity)",
            "pairing_auth_epoch=0",
            "pairing_policy=\(MuseProtocolConstants.policyApp)",
            "confirm_timeout_seconds=0",
            "mobile_pub=\(mobilePubB64)",
            "device_pub=\(devicePubB64)",
            "mobile_nonce=\(mobileNonceB64)",
            "device_nonce=\(deviceNonceB64)",
        ].joined(separator: "\n")

        let transcriptHash = MuseCrypto.sha256(Data(transcript.utf8))
        let salt = MuseCrypto.sha256(mobileNonce, deviceNonce, transcriptHash)
        let sessionSecret = MuseCrypto.hkdf(ikm: sharedData, salt: salt, info: Data(MuseProtocolConstants.recordLabel.utf8), length: 32)
        rxKey = MuseCrypto.hkdfExpand(prk: sessionSecret, info: Data("mobile->device".utf8), length: 32)
        txKey = MuseCrypto.hkdfExpand(prk: sessionSecret, info: Data("device->mobile".utf8), length: 32)
        let sessionId = MuseCrypto.sha256(Data(MuseProtocolConstants.sessionIdLabel.utf8), transcriptHash, sharedData).prefix(16)
        sessionIdB64 = Base64Url.encode(Data(sessionId))
        state = .waitClientFinished

        return [
            "type": "pairing_ready",
            "version": MuseProtocolConstants.pairingVersion,
            "device_id": deviceId,
            "node_id": nodeId,
            "mac": mac,
            "model": MuseProtocolConstants.model,
            "firmware_version": firmwareVersion,
            "pairing_auth": MuseProtocolConstants.authCommunity,
            "pairing_auth_epoch": 0,
            "pairing_policy": MuseProtocolConstants.policyApp,
            "device_pub": devicePubB64,
            "device_nonce": deviceNonceB64,
            "transcript_hash": Base64Url.encode(transcriptHash),
            "session_id": sessionIdB64,
        ]
    }

    private func decrypt(_ envelope: [String: Any]) throws -> Data {
        guard state != .idle, let key = rxKey else {
            resetSession()
            throw PairingCryptoError.status("error_pairing_decrypt")
        }
        guard (envelope["session_id"] as? String) == sessionIdB64,
              let counterText = envelope["counter"] as? String,
              !counterText.isEmpty,
              counterText.allSatisfy({ $0.isASCII && $0.isNumber }),
              let counter = UInt64(counterText),
              counter == rxCounter
        else {
            resetSession()
            throw PairingCryptoError.status("error_pairing_decrypt")
        }
        do {
            let ct = try Base64Url.decode(envelope["ciphertext"], maxChars: 16384)
            let tag = try Base64Url.decode(envelope["tag"])
            guard tag.count == 16 else { throw PairingCryptoError.status("error_pairing_decrypt") }
            let nonce = MuseCrypto.nonceIv(direction: 0, counter: counter)
            let aad = Data("\(MuseProtocolConstants.recordLabel)|\(sessionIdB64)|m2d|\(counter)".utf8)
            let plain = try MuseCrypto.aesGcmOpen(key: key, nonce: nonce, ciphertext: ct, tag: tag, aad: aad)
            rxCounter += 1
            return plain
        } catch {
            resetSession()
            throw PairingCryptoError.status("error_pairing_decrypt")
        }
    }

    private func encryptJson(_ dict: [String: Any]) -> [String: Any]? {
        guard state != .idle, let key = txKey, let plain = MuseCrypto.sortedJson(dict) else { return nil }
        let counter = txCounter
        let nonce = MuseCrypto.nonceIv(direction: 1, counter: counter)
        let aad = Data("\(MuseProtocolConstants.recordLabel)|\(sessionIdB64)|d2m|\(counter)".utf8)
        guard let sealed = try? MuseCrypto.aesGcmSeal(key: key, nonce: nonce, plaintext: plain, aad: aad) else { return nil }
        txCounter += 1
        return [
            "type": "pairing_encrypted",
            "session_id": sessionIdB64,
            "counter": String(counter),
            "ciphertext": Base64Url.encode(sealed.ciphertext),
            "tag": Base64Url.encode(sealed.tag),
        ]
    }

    private func statusMessage(_ status: String) -> OutgoingMessage {
        var payload: [String: Any] = ["type": "status", "status": status]
        if !sdkToken.isEmpty && status == "pairing_confirmed" {
            payload["sdk_token"] = sdkToken
        }
        if let wrapped = encryptJson(payload) {
            return .json(wrapped)
        }
        return .rawStatus(status)
    }

    private func handleProvision(_ cmd: [String: Any], outgoing: inout [OutgoingMessage]) -> SwoopPairingRecord? {
        func str(_ key: String) -> String { (cmd[key] as? String) ?? "" }
        guard cmd["ssid"] is String,
              cmd["password"] is String,
              !str("access_token").isEmpty,
              !str("refresh_token").isEmpty,
              str("token_type") == "device"
        else {
            outgoing.append(statusMessage("error_missing_credentials"))
            return nil
        }
        let apiUrl = str("api_url")
        let apiUrlV2 = str("api_url_v2")
        let noiseHost = str("noise_host")
        let apiOk = apiUrl.isEmpty || MuseProtocolConstants.allowedApiUrls.contains(apiUrl)
        let apiV2Ok = apiUrlV2.isEmpty || MuseProtocolConstants.allowedApiUrls.contains(apiUrlV2)
        let noiseOk = noiseHost.isEmpty || MuseProtocolConstants.allowedNoiseHosts.contains(noiseHost)
        guard apiOk && apiV2Ok && noiseOk else {
            outgoing.append(statusMessage("error_invalid_host"))
            return nil
        }
        if state == .ready { state = .provisioning }
        guard state == .provisioning else {
            outgoing.append(statusMessage("error_pairing_confirm_required"))
            return nil
        }
        outgoing.append(statusMessage("wifi_connecting"))
        outgoing.append(statusMessage("wifi_connected"))
        let rawVm = str("preferred_vm_id")
        let preferredVm = (rawVm.count <= 64 && rawVm.unicodeScalars.allSatisfy { $0.value >= 0x21 && $0.value <= 0x7E }) ? rawVm : ""
        return SwoopPairingRecord(
            nodeId: nodeId,
            accessToken: str("access_token"),
            refreshToken: str("refresh_token"),
            username: str("username"),
            apiUrl: apiUrl,
            apiUrlV2: apiUrlV2.isEmpty ? MuseProtocolConstants.defaultApiBase : apiUrlV2,
            noiseHost: noiseHost.isEmpty ? MuseProtocolConstants.defaultNoiseHost : noiseHost,
            preferredVmId: preferredVm,
            sdkToken: sdkToken
        )
    }
}

// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

import AppKit
import SwiftUI

private enum MetaPalette {
    static let canvas = Color(red: 1.0, green: 1.0, blue: 1.0)
    static let surfaceSoft = Color(red: 241/255, green: 244/255, blue: 247/255)
    static let inkDeep = Color(red: 10/255, green: 19/255, blue: 23/255)
    static let ink = Color(red: 28/255, green: 30/255, blue: 33/255)
    static let steel = Color(red: 93/255, green: 108/255, blue: 123/255)
    static let hairline = Color(red: 222/255, green: 227/255, blue: 233/255)
    static let cobalt = Color(red: 0/255, green: 100/255, blue: 224/255)
    static let cobaltDeep = Color(red: 4/255, green: 87/255, blue: 203/255)
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.regular)
        NSApp.activate(ignoringOtherApps: true)
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        true
    }
}

@main
struct SwoopPairApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @StateObject private var controller = PairController()

    var body: some Scene {
        WindowGroup("Swoop Muse Pair") {
            ContentView(controller: controller)
                .frame(width: 440)
                .fixedSize(horizontal: false, vertical: true)
                .background(MetaPalette.canvas)
                .onDisappear { controller.stop() }
        }
        .windowResizability(.contentSize)
    }
}

private struct SwoopMark: View {
    var body: some View {
        Path { path in
            path.move(to: CGPoint(x: 6, y: 12))
            path.addCurve(to: CGPoint(x: 16, y: 12), control1: CGPoint(x: 6, y: 5), control2: CGPoint(x: 14, y: 5))
            path.addCurve(to: CGPoint(x: 26, y: 12), control1: CGPoint(x: 18, y: 19), control2: CGPoint(x: 26, y: 19))
            path.addCurve(to: CGPoint(x: 16, y: 12), control1: CGPoint(x: 26, y: 5), control2: CGPoint(x: 18, y: 5))
            path.addCurve(to: CGPoint(x: 6, y: 12), control1: CGPoint(x: 14, y: 19), control2: CGPoint(x: 6, y: 19))
        }
        .stroke(MetaPalette.cobalt, style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
        .frame(width: 32, height: 24)
    }
}

private struct PrimaryPillStyle: ButtonStyle {
    var background: Color = MetaPalette.cobalt
    var pressedBackground: Color = MetaPalette.cobaltDeep

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 14, weight: .semibold))
            .foregroundColor(.white)
            .frame(maxWidth: .infinity, minHeight: 44)
            .background(RoundedRectangle(cornerRadius: 22).fill(configuration.isPressed ? pressedBackground : background))
            .scaleEffect(configuration.isPressed ? 0.97 : 1.0)
            .animation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.15), value: configuration.isPressed)
    }
}

private struct SecondaryPillStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: 14, weight: .semibold))
            .foregroundColor(MetaPalette.inkDeep)
            .frame(maxWidth: .infinity, minHeight: 42)
            .background(RoundedRectangle(cornerRadius: 21).fill(configuration.isPressed ? MetaPalette.surfaceSoft : .clear))
            .overlay(RoundedRectangle(cornerRadius: 21).stroke(MetaPalette.inkDeep, lineWidth: 1.5))
            .scaleEffect(configuration.isPressed ? 0.97 : 1.0)
            .animation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.15), value: configuration.isPressed)
    }
}

private struct ContentView: View {
    @ObservedObject var controller: PairController

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            HStack(spacing: 10) {
                SwoopMark()
                Text("Swoop Muse Pair")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundColor(MetaPalette.inkDeep)
                Spacer()
            }

            switch controller.phase {
            case .entry:
                EntryView(controller: controller)
            case .startingBluetooth:
                StatusCard(
                    title: "Starting Bluetooth",
                    bodyText: "Allow Bluetooth access if macOS asks.",
                    showSpinner: true,
                    actionTitle: "Cancel",
                    action: controller.reset
                )
            case .advertising(let deviceName):
                InstructionsCard(
                    title: "Pair in the Muse app",
                    deviceName: deviceName,
                    onCancel: controller.reset
                )
            case .museConnected(let deviceName):
                StatusCard(
                    title: "Muse connected",
                    bodyText: "Finishing pairing with \(deviceName). Choose \"Use current connection\" on the Wi-Fi screen if asked.",
                    showSpinner: true,
                    actionTitle: "Cancel",
                    action: controller.reset
                )
            case .verifying:
                StatusCard(
                    title: "Verifying pairing",
                    bodyText: "Checking credentials with Muse.",
                    showSpinner: true,
                    actionTitle: nil,
                    action: nil
                )
            case .ready(let qrJson, _):
                QrReadyView(
                    qrJson: qrJson,
                    onPairAnother: controller.reset,
                    onClose: { NSApp.terminate(nil) }
                )
            case .failed(let message):
                StatusCard(
                    title: "Pairing stopped",
                    bodyText: message,
                    showSpinner: false,
                    actionTitle: "Try again",
                    action: controller.reset
                )
            }
        }
        .padding(24)
        .background(MetaPalette.canvas)
    }
}

private struct EntryView: View {
    @ObservedObject var controller: PairController

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 4) {
                Text("Swoop Android pairing")
                    .font(.system(size: 22, weight: .medium))
                    .foregroundColor(MetaPalette.inkDeep)
                Text("Create a pairing QR code on this Mac and scan it inside Swoop Android.")
                    .font(.system(size: 13))
                    .foregroundColor(MetaPalette.steel)
            }

            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("1. Get your SDK token (free)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(MetaPalette.inkDeep)
                    Button("Open gadgets.muse.ai") {
                        if let url = URL(string: "https://gadgets.muse.ai/settings/sdk-tokens") {
                            NSWorkspace.shared.open(url)
                        }
                    }
                    .buttonStyle(SecondaryPillStyle())
                }

                Divider().overlay(MetaPalette.hairline)

                VStack(alignment: .leading, spacing: 6) {
                    Text("2. Paste the token")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(MetaPalette.inkDeep)
                    SecureField("mgst_...", text: $controller.sdkToken)
                        .textFieldStyle(.plain)
                        .font(.system(size: 13, design: .monospaced))
                        .padding(.horizontal, 12)
                        .frame(height: 40)
                        .background(RoundedRectangle(cornerRadius: 8).fill(MetaPalette.canvas))
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(MetaPalette.hairline, lineWidth: 1))
                }

                if let error = controller.errorMessage {
                    Text(error)
                        .font(.system(size: 12))
                        .foregroundColor(MetaPalette.inkDeep)
                }
            }
            .padding(16)
            .background(RoundedRectangle(cornerRadius: 16).fill(MetaPalette.surfaceSoft))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(MetaPalette.hairline, lineWidth: 1))

            Button("Start pairing") {
                controller.startPairing()
            }
            .buttonStyle(PrimaryPillStyle())
        }
    }
}

private struct InstructionsCard: View {
    let title: String
    let deviceName: String
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.system(size: 20, weight: .medium))
                    .foregroundColor(MetaPalette.inkDeep)
                Text("Advertising as \(deviceName)")
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundColor(MetaPalette.steel)
            }

            VStack(alignment: .leading, spacing: 8) {
                Text("Open Muse on your phone → Settings → Devices.")
                Text("Turn on Developer Mode and allow community devices.")
                Text("Add \(deviceName), and choose \"Use current connection\" on the Wi-Fi screen.")
            }
            .font(.system(size: 13))
            .foregroundColor(MetaPalette.ink)
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 16).fill(MetaPalette.surfaceSoft))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(MetaPalette.hairline, lineWidth: 1))

            Button("Cancel", action: onCancel)
                .buttonStyle(SecondaryPillStyle())
        }
    }
}

private struct StatusCard: View {
    let title: String
    let bodyText: String
    let showSpinner: Bool
    let actionTitle: String?
    let action: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 10) {
                if showSpinner {
                    ProgressView().controlSize(.small)
                }
                Text(title)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundColor(MetaPalette.inkDeep)
            }
            Text(bodyText)
                .font(.system(size: 13))
                .foregroundColor(MetaPalette.steel)
            if let actionTitle, let action {
                Button(actionTitle, action: action)
                    .buttonStyle(SecondaryPillStyle())
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16).fill(MetaPalette.surfaceSoft))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(MetaPalette.hairline, lineWidth: 1))
    }
}

private struct QrReadyView: View {
    let qrJson: String
    let onPairAnother: () -> Void
    let onClose: () -> Void

    @State private var qrImage: NSImage?
    @State private var saved = false

    var body: some View {
        VStack(alignment: .center, spacing: 14) {
            Text("Scan in Swoop Android")
                .font(.system(size: 20, weight: .medium))
                .foregroundColor(MetaPalette.inkDeep)

            if let qrImage {
                Image(nsImage: qrImage)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 240, height: 240)
                    .padding(12)
                    .background(RoundedRectangle(cornerRadius: 16).fill(Color.white))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(MetaPalette.hairline, lineWidth: 1))
            }

            Text("Keep this QR private — it contains account credentials.")
                .font(.system(size: 12))
                .foregroundColor(MetaPalette.steel)
                .multilineTextAlignment(.center)

            Button(saved ? "Save QR again" : "Save QR") {
                QrExporter.savePng(payload: qrJson)
                saved = true
            }
            .buttonStyle(PrimaryPillStyle())

            HStack(spacing: 10) {
                Button("Pair another", action: onPairAnother)
                    .buttonStyle(SecondaryPillStyle())
                Button("Done", action: onClose)
                    .buttonStyle(PrimaryPillStyle(background: MetaPalette.inkDeep, pressedBackground: MetaPalette.steel))
            }
        }
        .onAppear {
            qrImage = QrExporter.renderImage(from: qrJson, size: 720)
        }
    }
}

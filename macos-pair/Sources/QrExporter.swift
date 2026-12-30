// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

import AppKit
import CoreImage
import UniformTypeIdentifiers

enum QrExporter {
    static func renderImage(from payload: String, size: CGFloat = 768) -> NSImage? {
        guard let data = payload.data(using: .utf8),
              let filter = CIFilter(name: "CIQRCodeGenerator")
        else { return nil }
        filter.setValue(data, forKey: "inputMessage")
        filter.setValue("M", forKey: "inputCorrectionLevel")
        guard let ciImage = filter.outputImage else { return nil }

        let extent = ciImage.extent.integral
        let quietZone: CGFloat = 24
        let qrSide = size - quietZone * 2
        let scale = max(1, floor(qrSide / max(extent.width, extent.height)))
        let scaled = ciImage.transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        let context = CIContext()
        guard let cgImage = context.createCGImage(scaled, from: scaled.extent) else { return nil }

        let target = NSSize(width: size, height: size)
        let image = NSImage(size: target)
        image.lockFocus()
        NSColor.white.setFill()
        NSRect(origin: .zero, size: target).fill()
        let drawW = CGFloat(cgImage.width)
        let drawH = CGFloat(cgImage.height)
        let origin = NSPoint(x: (size - drawW) / 2, y: (size - drawH) / 2)
        NSGraphicsContext.current?.imageInterpolation = .none
        NSGraphicsContext.current?.cgContext.draw(cgImage, in: NSRect(origin: origin, size: NSSize(width: drawW, height: drawH)))
        image.unlockFocus()
        return image
    }

    static func savePng(payload: String, defaultName: String = "swoop-pairing-qr.png") {
        guard let image = renderImage(from: payload, size: 840),
              let tiff = image.tiffRepresentation,
              let rep = NSBitmapImageRep(data: tiff),
              let png = rep.representation(using: .png, properties: [:])
        else { return }
        let panel = NSSavePanel()
        panel.allowedContentTypes = [.png]
        panel.nameFieldStringValue = defaultName
        panel.canCreateDirectories = true
        panel.begin { response in
            if response == .OK, let url = panel.url {
                try? png.write(to: url, options: .atomic)
            }
        }
    }
}

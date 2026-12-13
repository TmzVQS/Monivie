// Icône de l'appli : dégradé rouge-orangé de Moni-vie, cœur blanc et petite flèche d'envoi.
import AppKit
let size = 1024.0
let img = NSImage(size: NSSize(width: size, height: size))
img.lockFocus()
let ctx = NSGraphicsContext.current!.cgContext
let colors = [NSColor(red: 0.85, green: 0.20, blue: 0.23, alpha: 1).cgColor, NSColor(red: 1.0, green: 0.54, blue: 0.30, alpha: 1).cgColor] as CFArray
let g = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 1])!
ctx.drawLinearGradient(g, start: CGPoint(x: 0, y: size), end: CGPoint(x: size, y: 0), options: [])
// Cœur
let heart = NSBezierPath()
let cx = size / 2, cy = size * 0.47, s = size * 0.30
heart.move(to: NSPoint(x: cx, y: cy - s * 1.05))
heart.curve(to: NSPoint(x: cx - s * 1.25, y: cy + s * 0.35), controlPoint1: NSPoint(x: cx - s * 0.45, y: cy - s * 0.55), controlPoint2: NSPoint(x: cx - s * 1.25, y: cy - s * 0.25))
heart.curve(to: NSPoint(x: cx, y: cy + s * 0.75), controlPoint1: NSPoint(x: cx - s * 1.25, y: cy + s * 1.05), controlPoint2: NSPoint(x: cx - s * 0.25, y: cy + s * 1.15))
heart.curve(to: NSPoint(x: cx + s * 1.25, y: cy + s * 0.35), controlPoint1: NSPoint(x: cx + s * 0.25, y: cy + s * 1.15), controlPoint2: NSPoint(x: cx + s * 1.25, y: cy + s * 1.05))
heart.curve(to: NSPoint(x: cx, y: cy - s * 1.05), controlPoint1: NSPoint(x: cx + s * 1.25, y: cy - s * 0.25), controlPoint2: NSPoint(x: cx + s * 0.45, y: cy - s * 0.55))
NSColor.white.setFill(); heart.fill()
// Tracé « pouls » rouge dans le cœur
let pulse = NSBezierPath()
pulse.lineWidth = size * 0.035; pulse.lineCapStyle = .round; pulse.lineJoinStyle = .round
let y0 = cy + s * 0.05
pulse.move(to: NSPoint(x: cx - s * 0.85, y: y0))
pulse.line(to: NSPoint(x: cx - s * 0.35, y: y0))
pulse.line(to: NSPoint(x: cx - s * 0.15, y: y0 + s * 0.45))
pulse.line(to: NSPoint(x: cx + s * 0.10, y: y0 - s * 0.45))
pulse.line(to: NSPoint(x: cx + s * 0.30, y: y0))
pulse.line(to: NSPoint(x: cx + s * 0.85, y: y0))
NSColor(red: 0.85, green: 0.20, blue: 0.23, alpha: 1).setStroke(); pulse.stroke()
img.unlockFocus()
let rep = NSBitmapImageRep(cgImage: img.cgImage(forProposedRect: nil, context: nil, hints: nil)!)
try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: CommandLine.arguments[1]))

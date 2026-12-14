import Foundation
import CryptoKit

/// Archive zip « stockée » (sans compression : le tout est compressé ensuite d'un bloc).
public enum Zip {
    private static let table: [UInt32] = (0..<256).map { i -> UInt32 in
        var c = UInt32(i)
        for _ in 0..<8 { c = (c & 1) != 0 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }
        return c
    }

    public static func crc32(_ d: Data) -> UInt32 {
        var c: UInt32 = 0xFFFF_FFFF
        d.withUnsafeBytes { (p: UnsafeRawBufferPointer) in
            for b in p { c = table[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }
        }
        return c ^ 0xFFFF_FFFF
    }

    public static func make(_ entries: [(name: String, data: Data)]) -> Data {
        var out = Data()
        var central = Data()
        func u16(_ v: Int, _ d: inout Data) { var x = UInt16(truncatingIfNeeded: v).littleEndian; d.append(Data(bytes: &x, count: 2)) }
        func u32(_ v: UInt32, _ d: inout Data) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 4)) }
        for e in entries {
            let name = Data(e.name.utf8)
            let crc = crc32(e.data)
            let offset = UInt32(out.count)
            u32(0x04034b50, &out); u16(20, &out); u16(0x0800, &out); u16(0, &out); u16(0, &out); u16(0, &out)
            u32(crc, &out); u32(UInt32(e.data.count), &out); u32(UInt32(e.data.count), &out)
            u16(name.count, &out); u16(0, &out); out.append(name); out.append(e.data)
            u32(0x02014b50, &central); u16(20, &central); u16(20, &central); u16(0x0800, &central); u16(0, &central); u16(0, &central); u16(0, &central)
            u32(crc, &central); u32(UInt32(e.data.count), &central); u32(UInt32(e.data.count), &central)
            u16(name.count, &central); u16(0, &central); u16(0, &central); u16(0, &central); u16(0, &central); u32(0, &central)
            u32(offset, &central); central.append(name)
        }
        let cdOffset = UInt32(out.count)
        out.append(central)
        u32(0x06054b50, &out); u16(0, &out); u16(0, &out); u16(entries.count, &out); u16(entries.count, &out)
        u32(UInt32(central.count), &out); u32(cdOffset, &out); u16(0, &out)
        return out
    }
}

/// Chiffrement des échanges avec Moni-vie Android : AES-256-GCM, nonce (12) + chiffré + étiquette (16),
/// le chemin de la requête en données associées. Compression « deflate » brute avant chiffrement.
public enum Box {
    public static func seal(_ plain: Data, key: Data, path: String) throws -> Data {
        let box = try AES.GCM.seal(plain, using: SymmetricKey(data: key), authenticating: Data(path.utf8))
        return box.combined!
    }

    public static func open(_ data: Data, key: Data, path: String) throws -> Data {
        try AES.GCM.open(AES.GCM.SealedBox(combined: data), using: SymmetricKey(data: key), authenticating: Data(path.utf8))
    }

    public static func deflate(_ d: Data) throws -> Data { try (d as NSData).compressed(using: .zlib) as Data }
    public static func inflate(_ d: Data) throws -> Data { try (d as NSData).decompressed(using: .zlib) as Data }
}

/// Lien de jumelage lu dans le QR code de Moni-vie Android :
/// `monivie://relier?k=<clé base64url>&h=<adresse>&p=<port>&n=<nom>`.
public struct Pairing: Equatable, Codable {
    public var key: Data
    public var host: String
    public var port: Int
    public var name: String
    /// Nom du téléphone sur le Wi-Fi (Bonjour), pour le retrouver si son adresse change.
    public var service: String?

    public init(key: Data, host: String, port: Int, name: String, service: String? = nil) {
        self.key = key; self.host = host; self.port = port; self.name = name; self.service = service
    }

    public init?(link: String) {
        guard let u = URLComponents(string: link), u.scheme == "monivie", u.host == "relier" else { return nil }
        func q(_ n: String) -> String? { u.queryItems?.first { $0.name == n }?.value }
        guard var k = q("k") else { return nil }
        k = k.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while k.count % 4 != 0 { k += "=" }
        guard let key = Data(base64Encoded: k), key.count == 32 else { return nil }
        self.key = key
        host = q("h") ?? ""
        port = Int(q("p") ?? "") ?? 47821
        name = q("n") ?? "Android"
    }
}

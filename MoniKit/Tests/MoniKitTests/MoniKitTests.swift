import XCTest
@testable import MoniKit
import CryptoKit

final class MoniKitTests: XCTestCase {
    let key = Data((0..<32).map { UInt8($0) })

    func testWorkoutMetadataAndStats() {
        var b = ExportBuilder()
        let start = Date(timeIntervalSince1970: 1_800_000_000)
        b.workout(activityType: "HKWorkoutActivityTypeRunning", start: start, end: start.addingTimeInterval(1800), source: "Watch",
                  stats: [.init(type: "HKQuantityTypeIdentifierRunningPower", unit: "W", average: 245, maximum: 410)],
                  metadata: [("HKElevationAscended", "4523 cm")])
        let xml = String(decoding: b.finish(), as: UTF8.self)
        XCTAssertTrue(xml.contains("<MetadataEntry key=\"HKElevationAscended\" value=\"4523 cm\"/>"))
        XCTAssertTrue(xml.contains("type=\"HKQuantityTypeIdentifierRunningPower\""))
        XCTAssertTrue(xml.contains("average=\"245\" maximum=\"410\""))
        XCTAssertEqual(ExportBuilder.num(4523), "4523")
    }

    /// L'ordre choisi tient d'une version à l'autre ; rien ne se perd ni ne se dédouble, quel que soit le déplacement.
    func testAgencement() {
        let d: [(page: String, blocs: [String])] = [("jour", ["a", "b", "c", "d"]), ("sante", ["x", "y"]), ("masques", [])]
        var g = Agencement(texte: "", defaut: d)
        XCTAssertEqual(g.blocs, ["jour": ["a", "b", "c", "d"], "sante": ["x", "y"], "masques": []])
        // lignes : jour a b c d sante x y masques
        g.deplace([3], vers: 7); XCTAssertEqual(g.blocs["sante"], ["x", "c", "y"])
        g.deplace([1], vers: 0); XCTAssertEqual(g.blocs["jour"], ["a", "b", "d"], "au-dessus du titre : en tête de la première page")
        g.met("b", dans: "masques", enTete: true)
        XCTAssertEqual(Agencement(texte: g.texte, defaut: d), g)
        // Mise à jour : « n » arrive après « a », « y » n'existe plus
        let n = Agencement(texte: g.texte, defaut: [("jour", ["a", "n", "b", "c", "d"]), ("sante", ["x"]), ("masques", [])])
        XCTAssertEqual(n.blocs, ["jour": ["a", "n", "d"], "sante": ["x", "c"], "masques": ["b"]])
        for abime in ["{", "[]", #"{"jour":["a","a","zz"]}"#] { XCTAssertEqual(Agencement(texte: abime, defaut: d).blocs.values.flatMap { $0 }.sorted(), ["a", "b", "c", "d", "x", "y"]) }
        for i in 0..<g.lignes.count { for v in 0...g.lignes.count { var h = g; h.deplace([i], vers: v); XCTAssertEqual(h.blocs.values.flatMap { $0 }.sorted(), ["a", "b", "c", "d", "x", "y"]) } }
    }

    /// Un relevé fait en dormant, même quand deux appareils ont noté la même nuit ; un réveil au milieu n'en est pas un.
    func testNuits() {
        let t = { Date(timeIntervalSince1970: $0) }
        let n = Nuits([DateInterval(start: t(200), end: t(300)), DateInterval(start: t(0), end: t(100)), DateInterval(start: t(50), end: t(120))])
        XCTAssertEqual([-1, 0, 110, 120, 150, 200, 299, 300].map { n.contient(t($0)) }, [false, true, true, false, false, true, true, false])
        XCTAssertNil(Nuits([]).debut); XCTAssertFalse(Nuits([]).contient(t(1)))
    }

    /// Un jumelage gardé par une version d'avant se relit, et se reconnaît (à refaire).
    func testOldPairing() throws {
        let old = #"{"key":"AAEC","host":"192.168.1.20","port":47821,"name":"Pixel"}"#
        XCTAssertNil(try JSONDecoder().decode(Pairing.self, from: Data(old.utf8)).version)
        let new = Pairing(key: key, host: "h", port: 1, name: "n")
        XCTAssertEqual(try JSONDecoder().decode(Pairing.self, from: JSONEncoder().encode(new)).version, 2)
    }

    /// Les mêmes valeurs sont vérifiées par DomoTech (Mac) et Moni-vie (Android).
    func testSharedValues() {
        XCTAssertEqual(MacPairing.seal("/v2/envoi\n42\ncomplet\n2026-12-20\niPhone\n100", key: key).map { String(format: "%02x", $0) }.joined(), "fd98d3766b8f59e37e449f2e2328fa3558b50cda2a7f974b721fc5df3871e33b")
        XCTAssertEqual(MacPairing.wakeID(key: key, "service"), "0FC17DDF-C3D5-48E6-9DA2-4DC2C4C6D877")
        XCTAssertEqual(PairingCrypto.code(key), "558419")
    }

    func testBoxRoundTripAndTamper() throws {
        let sealed = try Box.seal(Data("bonjour".utf8), key: key, path: "/v1/etat")
        XCTAssertEqual(String(data: try Box.open(sealed, key: key, path: "/v1/etat"), encoding: .utf8), "bonjour")
        XCTAssertThrowsError(try Box.open(sealed, key: key, path: "/v1/envoi"), "le chemin est authentifié")
    }

    /// Les deux côtés du jumelage avec le Mac trouvent la même clé, et l'empreinte engage bien la clé.
    func testMacPairing() throws {
        let phone = P256.KeyAgreement.PrivateKey(), mac = P256.KeyAgreement.PrivateKey()
        let k = try MacPairing.sharedKey(mine: phone, macPub: mac.publicKey.x963Representation)
        let other = try mac.sharedSecretFromKeyAgreement(with: phone.publicKey)
            .hkdfDerivedSymmetricKey(using: SHA256.self, salt: Data("domotech-jumelage-v1".utf8), sharedInfo: phone.publicKey.x963Representation + mac.publicKey.x963Representation, outputByteCount: 32)
        XCTAssertEqual(k, other.withUnsafeBytes { Data($0) })
        let salt = MacPairing.randomSalt()
        XCTAssertEqual(salt.count, 32)
        XCTAssertNotEqual(MacPairing.commitment(pub: phone.publicKey.x963Representation, salt: salt), MacPairing.commitment(pub: mac.publicKey.x963Representation, salt: salt))
    }

    func testMacMessage() throws {
        let m = try MacMessage(path: "/v2/envoi", plain: Data("bonjour".utf8), key: key, counter: 42, kind: "complet", since: "2026-12-20", device: "iPhone")
        let head = "/v2/envoi\n42\ncomplet\n2026-12-20\niPhone\n\(m.body.count)"
        XCTAssertEqual(try Box.open(m.body, key: key, path: head), Data("bonjour".utf8))
        XCTAssertEqual(try m.open(Box.seal(Data("ok".utf8), key: key, path: "reponse\n" + head)), Data("ok".utf8))
        XCTAssertThrowsError(try m.open(Box.seal(Data("ok".utf8), key: key, path: head)))
        XCTAssertEqual(MacMessage.next(after: 10, now: Date(timeIntervalSince1970: 5)), 5000)
        XCTAssertEqual(MacMessage.next(after: 9000, now: Date(timeIntervalSince1970: 5)), 9001)
    }

    func testThinAndHeartRate() {
        let t0 = Date(timeIntervalSince1970: 1_700_000_000)
        let pts = (0..<10).map { RoutePoint(time: t0.addingTimeInterval(Double($0)), lat: 45, lon: 6, ele: nil, hr: nil) }
        XCTAssertEqual(GPX.thin(pts, seconds: 3).count, 4)    // 0, 3, 6 s, puis le dernier (9 s)
        let withHr = GPX.withHeartRate(pts, hr: [(t0.addingTimeInterval(2), 120), (t0.addingTimeInterval(6), 140)])
        XCTAssertNil(withHr[1].hr); XCTAssertEqual(withHr[3].hr, 120); XCTAssertEqual(withHr[8].hr, 140)
    }

    /// Envoi de référence, lu par le test Android (IphoneLinkTest) : même clé, même contenu.
    func testReferenceEnvoi() throws {
        let tz = TimeZone(identifier: "Europe/Paris")!
        var b = ExportBuilder(timeZone: tz)
        let day = Date(timeIntervalSince1970: 1_765_584_000)   // 13/12/2025 01:00 à Paris
        b.dayStat(type: "HKQuantityTypeIdentifierStepCount", day: day, unit: "count", sum: 9_876)
        b.dayStat(type: "HKQuantityTypeIdentifierHeartRate", day: day, unit: "count/min", avg: 71, min: 52, max: 154)
        b.dayStat(type: "HKQuantityTypeIdentifierRestingHeartRate", day: day, unit: "count/min", avg: 55)
        b.record(type: "HKQuantityTypeIdentifierBodyMass", unit: "kg", value: "72.4", start: day, end: day, source: "Balance")
        let start = Date(timeIntervalSince1970: 1_765_620_000), end = start.addingTimeInterval(1800)
        b.workout(activityType: "HKWorkoutActivityTypeRunning", start: start, end: end, source: "Apple Watch de Test",
                  stats: [.init(type: "HKQuantityTypeIdentifierActiveEnergyBurned", unit: "kcal", sum: 410),
                          .init(type: "HKQuantityTypeIdentifierDistanceWalkingRunning", unit: "km", sum: 5.2),
                          .init(type: "HKQuantityTypeIdentifierHeartRate", unit: "count/min", average: 151, maximum: 176)],
                  routePath: "workout-routes/route_1.gpx")
        let pts = (0..<300).map { i in RoutePoint(time: start.addingTimeInterval(Double(i) * 6), lat: 45.9 + Double(i) * 0.00015, lon: 6.13, ele: 450 + Double(i) * 0.2, hr: 150) }
        let zip = Zip.make([("apple_health_export/export.xml", b.finish()), ("workout-routes/route_1.gpx", GPX.make(name: "Course", points: pts))])
        let sealed = try Box.seal(try Box.deflate(zip), key: key, path: "/v1/envoi")
        XCTAssertEqual(try Box.inflate(try Box.open(sealed, key: key, path: "/v1/envoi")), zip)
        if let out = ProcessInfo.processInfo.environment["MONIKIT_FIXTURE"] { try sealed.write(to: URL(fileURLWithPath: out)) }
    }
}

final class ProfilTests: XCTestCase {
    func testProfil() {
        func x(_ n: DateComponents?, _ h: Bool?) -> String { var b = ExportBuilder(); b.me(birth: n, male: h); return String(decoding: b.finish(), as: UTF8.self) }
        XCTAssertTrue(x(DateComponents(year: 1990, month: 5, day: 4), true).contains("<Me HKCharacteristicTypeIdentifierDateOfBirth=\"1990-05-04\" HKCharacteristicTypeIdentifierBiologicalSex=\"HKBiologicalSexMale\"/>"))
        XCTAssertTrue(x(nil, false).contains("<Me HKCharacteristicTypeIdentifierBiologicalSex=\"HKBiologicalSexFemale\"/>"))
        XCTAssertFalse(x(nil, nil).contains("<Me"))
    }
}

final class PairingCryptoTests: XCTestCase {
    /// Valeurs de référence recopiées dans le test Android (PairingTest) : même clé, même code.
    func testVector() throws {
        let iphone = try P256.KeyAgreement.PrivateKey(rawRepresentation: Data(repeating: 0x11, count: 32))
        let android = try P256.KeyAgreement.PrivateKey(rawRepresentation: Data(repeating: 0x22, count: 32))
        let key = try PairingCrypto.sharedKey(mine: iphone, androidPub: android.publicKey.x963Representation)
        // Le côté Android calcule la même chose à partir de sa clé privée
        let back = try android.sharedSecretFromKeyAgreement(with: iphone.publicKey)
            .hkdfDerivedSymmetricKey(using: SHA256.self, salt: PairingCrypto.salt,
                                     sharedInfo: iphone.publicKey.x963Representation + android.publicKey.x963Representation, outputByteCount: 32)
        XCTAssertEqual(key, back.withUnsafeBytes { Data($0) })
        print("VECTEUR iphonePub=\(iphone.publicKey.x963Representation.hex) androidPub=\(android.publicKey.x963Representation.hex) cle=\(key.hex) code=\(PairingCrypto.code(key))")
    }
}

extension Data { var hex: String { map { String(format: "%02x", $0) }.joined() } }

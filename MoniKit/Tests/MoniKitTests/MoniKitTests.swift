import XCTest
@testable import MoniKit

final class MoniKitTests: XCTestCase {
    let key = Data((0..<32).map { UInt8($0) })

    func testPairingLink() {
        let k = key.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
        let p = Pairing(link: "monivie://relier?k=\(k)&h=192.168.1.20&p=47821&n=Pixel%206a")
        XCTAssertEqual(p?.key, key)
        XCTAssertEqual(p?.host, "192.168.1.20")
        XCTAssertEqual(p?.name, "Pixel 6a")
        XCTAssertNil(Pairing(link: "https://exemple.fr"))
    }

    func testBoxRoundTripAndTamper() throws {
        let sealed = try Box.seal(Data("bonjour".utf8), key: key, path: "/v1/etat")
        XCTAssertEqual(String(data: try Box.open(sealed, key: key, path: "/v1/etat"), encoding: .utf8), "bonjour")
        XCTAssertThrowsError(try Box.open(sealed, key: key, path: "/v1/envoi"), "le chemin est authentifié")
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

import Foundation

/// Périodes de sommeil réunies, pour savoir vite si un relevé a été fait en dormant.
public struct Nuits {
    private let l: [DateInterval]
    public init(_ bouts: [DateInterval]) {
        var r: [DateInterval] = []
        for b in bouts.sorted(by: { $0.start < $1.start }) {
            if let d = r.last, b.start <= d.end { r[r.count - 1] = DateInterval(start: d.start, end: max(d.end, b.end)) } else { r.append(b) }
        }
        l = r
    }
    public var debut: Date? { l.first?.start }
    public func contient(_ t: Date) -> Bool {
        var a = 0, z = l.count
        while a < z { let m = (a + z) / 2; if l[m].start <= t { a = m + 1 } else { z = m } }
        return a > 0 && t < l[a - 1].end
    }
}

/// Un export au format d'Apple Santé (export.xml), lu tel quel par Moni-vie Android
/// (`AppleHealthImport`), avec un élément en plus : `DayStat`, le total ou la moyenne d'un jour,
/// déjà calculé par Santé (dédoublonné entre iPhone et Apple Watch). Bien plus léger que les
/// milliers de mesures brutes de l'export d'Apple.
public struct ExportBuilder {
    private var out = ""
    private let dateTime: DateFormatter
    private let dayFormat: DateFormatter
    public private(set) var count = 0

    public init(timeZone: TimeZone = .current) {
        dateTime = DateFormatter()
        dateTime.locale = Locale(identifier: "en_US_POSIX")
        dateTime.timeZone = timeZone
        dateTime.dateFormat = "yyyy-MM-dd HH:mm:ss Z"
        dayFormat = DateFormatter()
        dayFormat.locale = Locale(identifier: "en_US_POSIX")
        dayFormat.timeZone = timeZone
        dayFormat.dateFormat = "yyyy-MM-dd"
        out.reserveCapacity(1 << 20)
        out += "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<HealthData locale=\"fr_FR\">\n"
    }

    public static func escape(_ s: String) -> String {
        var r = ""
        r.reserveCapacity(s.count)
        for ch in s {
            switch ch {
            case "&": r += "&amp;"
            case "<": r += "&lt;"
            case ">": r += "&gt;"
            case "\"": r += "&quot;"
            case "'": r += "&apos;"
            default: r.append(ch)
            }
        }
        return r
    }

    public static func num(_ v: Double) -> String {
        if v == v.rounded() && abs(v) < 1e15 { return String(Int64(v)) }
        return String(format: "%.4f", locale: Locale(identifier: "en_US_POSIX"), v)
    }

    public func date(_ d: Date) -> String { dateTime.string(from: d) }
    public func day(_ d: Date) -> String { dayFormat.string(from: d) }

    /// Total (cumul) ou moyenne / mini / maxi d'un jour.
    public mutating func dayStat(type: String, day d: Date, unit: String, sum: Double? = nil, avg: Double? = nil,
                                 min: Double? = nil, max: Double? = nil, source: String = "Santé") {
        var s = "<DayStat type=\"\(type)\" date=\"\(day(d))\" unit=\"\(Self.escape(unit))\" sourceName=\"\(Self.escape(source))\""
        if let sum { s += " sum=\"\(Self.num(sum))\"" }
        if let avg { s += " avg=\"\(Self.num(avg))\"" }
        if let min { s += " min=\"\(Self.num(min))\"" }
        if let max { s += " max=\"\(Self.num(max))\"" }
        out += s + "/>\n"
        count += 1
    }

    /// Total ou moyenne d'une heure (pour DomoTech sur Mac).
    public mutating func hourStat(type: String, at d: Date, unit: String, sum: Double? = nil, avg: Double? = nil, min: Double? = nil, max: Double? = nil) {
        var s = "<HourStat type=\"\(type)\" date=\"\(day(d))\" hour=\"\(Calendar.current.component(.hour, from: d))\" unit=\"\(Self.escape(unit))\""
        for (n, v) in [("sum", sum), ("avg", avg), ("min", min), ("max", max)] { if let v { s += " \(n)=\"\(Self.num(v))\"" } }
        out += s + "/>\n"
        count += 1
    }

    /// Un aliment ou un repas noté par une appli (pour DomoTech sur Mac) ; [values] : kcal, protein, carbs, fat, fiber, sugar.
    public mutating func food(start: Date, source: String, name: String, meal: String, values: [(String, Double)]) {
        var s = "<Food startDate=\"\(date(start))\" sourceName=\"\(Self.escape(source))\" name=\"\(Self.escape(name))\" meal=\"\(Self.escape(meal))\""
        for (n, v) in values where v > 0 { s += " \(n)=\"\(Self.num(v))\"" }
        out += s + "/>\n"
        count += 1
    }

    /// Objectifs des anneaux d'activité (pour DomoTech sur Mac).
    public mutating func goals(move: Double, exercise: Double, stand: Double) {
        out += "<Goals move=\"\(Self.num(move))\" exercise=\"\(Self.num(exercise))\" stand=\"\(Self.num(stand))\"/>\n"
    }

    /// Date de naissance et sexe, écrits comme dans l'export d'Apple Santé (pour DomoTech sur Mac et l'affichage ici, jamais pour Android).
    public mutating func me(birth: DateComponents?, male: Bool?, wheelchair: Bool? = nil, blood: String? = nil) {
        var s = "<Me"
        // Trois nombres, sans passer par une heure : un changement de fuseau ne décale pas l'anniversaire
        if let b = birth, let a = b.year, let m = b.month, let j = b.day { s += String(format: " HKCharacteristicTypeIdentifierDateOfBirth=\"%04d-%02d-%02d\"", a, m, j) }
        if let male { s += " HKCharacteristicTypeIdentifierBiologicalSex=\"HKBiologicalSex\(male ? "Male" : "Female")\"" }
        if let wheelchair { s += " HKCharacteristicTypeIdentifierWheelchairUse=\"HKWheelchairUse\(wheelchair ? "Yes" : "No")\"" }
        if let blood { s += " HKCharacteristicTypeIdentifierBloodType=\"\(Self.escape(blood))\"" }
        if s != "<Me" { out += s + "/>\n" }
    }

    /// Mesure ponctuelle (pesée, tension…) ou période de sommeil.
    public mutating func record(type: String, unit: String = "", value: String, start: Date, end: Date, source: String) {
        out += "<Record type=\"\(type)\" sourceName=\"\(Self.escape(source))\" unit=\"\(Self.escape(unit))\" startDate=\"\(date(start))\" endDate=\"\(date(end))\" value=\"\(Self.escape(value))\"/>\n"
        count += 1
    }

    public struct Stat {
        public let type: String, unit: String
        public var sum: Double?, average: Double?, maximum: Double?
        public init(type: String, unit: String, sum: Double? = nil, average: Double? = nil, maximum: Double? = nil) {
            self.type = type; self.unit = unit; self.sum = sum; self.average = average; self.maximum = maximum
        }
    }

    /// Un entraînement, ses statistiques (calories, distance, pouls) et, s'il y en a un, son tracé GPX.
    public mutating func workout(activityType: String, start: Date, end: Date, source: String, stats: [Stat], routePath: String? = nil,
                                 metadata: [(String, String)] = []) {
        let minutes = end.timeIntervalSince(start) / 60
        out += "<Workout workoutActivityType=\"\(activityType)\" duration=\"\(Self.num(minutes))\" durationUnit=\"min\" sourceName=\"\(Self.escape(source))\" startDate=\"\(date(start))\" endDate=\"\(date(end))\">\n"
        for (k, v) in metadata { out += " <MetadataEntry key=\"\(Self.escape(k))\" value=\"\(Self.escape(v))\"/>\n" }
        for s in stats {
            var e = " <WorkoutStatistics type=\"\(s.type)\" startDate=\"\(date(start))\" endDate=\"\(date(end))\" unit=\"\(Self.escape(s.unit))\""
            if let v = s.sum { e += " sum=\"\(Self.num(v))\"" }
            if let v = s.average { e += " average=\"\(Self.num(v))\"" }
            if let v = s.maximum { e += " maximum=\"\(Self.num(v))\"" }
            out += e + "/>\n"
        }
        if let routePath { out += " <WorkoutRoute><FileReference path=\"/\(Self.escape(routePath))\"/></WorkoutRoute>\n" }
        out += "</Workout>\n"
        count += 1
    }

    /// Éléments ajoutés à un envoi déjà fini, juste avant la balise de fin.
    public static func ajoute(_ x: String, a xml: Data) -> Data {
        guard let r = xml.range(of: Data("</HealthData>".utf8), options: .backwards) else { return xml }
        return xml[..<r.lowerBound] + Data(x.utf8) + xml[r.lowerBound...]
    }

    public func finish() -> Data { Data((out + "</HealthData>\n").utf8) }
}

/// Identifiant d'une séance côté Moni-vie Android : « apple: » + début en millisecondes.
public func workoutID(start: Date) -> String { "apple:" + String(Int64((start.timeIntervalSince1970 * 1000).rounded(.down))) }

/// Un point de tracé GPS.
public struct RoutePoint {
    public let time: Date, lat: Double, lon: Double, ele: Double?, hr: Double?
    public init(time: Date, lat: Double, lon: Double, ele: Double?, hr: Double?) {
        self.time = time; self.lat = lat; self.lon = lon; self.ele = ele; self.hr = hr
    }
}

public enum GPX {
    /// Tracé GPX, pouls compris (extension Garmin, lue par Moni-vie).
    public static func make(name: String, points: [RoutePoint]) -> Data {
        let iso = ISO8601DateFormatter()
        var s = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Moni-vie iPhone\" xmlns=\"http://www.topografix.com/GPX/1/1\" xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\">\n<trk><name>\(ExportBuilder.escape(name))</name><trkseg>\n"
        let p = Locale(identifier: "en_US_POSIX")
        for pt in points {
            s += "<trkpt lat=\"\(String(format: "%.7f", locale: p, pt.lat))\" lon=\"\(String(format: "%.7f", locale: p, pt.lon))\">"
            if let e = pt.ele { s += "<ele>\(String(format: "%.1f", locale: p, e))</ele>" }
            s += "<time>\(iso.string(from: pt.time))</time>"
            if let hr = pt.hr { s += "<extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>\(Int(hr.rounded()))</gpxtpx:hr></gpxtpx:TrackPointExtension></extensions>" }
            s += "</trkpt>\n"
        }
        return Data((s + "</trkseg></trk></gpx>\n").utf8)
    }

    /// Un point toutes les [seconds] secondes au plus (la montre en note un par seconde).
    public static func thin(_ pts: [RoutePoint], seconds: TimeInterval = 2) -> [RoutePoint] {
        guard pts.count > 2 else { return pts }
        var out = [pts[0]]
        for p in pts.dropFirst().dropLast() where p.time.timeIntervalSince(out.last!.time) >= seconds { out.append(p) }
        out.append(pts.last!)
        return out
    }

    /// Pouls de chaque point : la dernière mesure de pouls à ce moment (moins de 30 s avant).
    public static func withHeartRate(_ pts: [RoutePoint], hr: [(Date, Double)]) -> [RoutePoint] {
        guard !hr.isEmpty else { return pts }
        var j = 0
        return pts.map { p in
            while j + 1 < hr.count && hr[j + 1].0 <= p.time { j += 1 }
            let (t, v) = hr[j]
            let ok = t <= p.time && p.time.timeIntervalSince(t) <= 30
            return RoutePoint(time: p.time, lat: p.lat, lon: p.lon, ele: p.ele, hr: ok ? v : nil)
        }
    }
}

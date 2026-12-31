import UIKit

/// « iPhone » ou « iPad », pour les textes : l'appli est la même sur les deux.
let appareil: String = {
    #if targetEnvironment(simulator)
    let m = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] ?? ""
    #else
    var i = utsname(); uname(&i)
    let m = withUnsafeBytes(of: &i.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    #endif
    return m.hasPrefix("iPad") ? "iPad" : "iPhone"
}()

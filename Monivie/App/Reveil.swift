import CoreBluetooth
import Foundation
import MoniKit
import Observation

/// Écoute les Mac par Bluetooth : quand DomoTech fait signe, iOS rouvre Moni-vie en arrière-plan, même fermée par le système.
/// Rien ne passe par le Bluetooth à part ce signal ; les données partent par le Wi-Fi, chiffrées.
@MainActor @Observable
final class Reveil: NSObject {
    static let ici = Reveil()
    /// Ce qu'en voit la personne : relié, en attente, ou pourquoi ça ne peut pas marcher.
    enum Etat: String { case connecte, attend, coupe, refuse, indisponible }
    private(set) var etat = Etat.attend
    private(set) var connectes: Set<String> = []
    func etat(_ l: Lien) -> Etat { etat == .attend && connectes.contains(l.id) ? .connecte : etat }

    private func constate() {
        etat = switch central?.state { case .poweredOff: .coupe; case .unauthorized: .refuse; case .unsupported: .indisponible; default: .attend }
        connectes = Set(macs.filter { $0.value.appareil?.state == .connected && $0.value.abonne }.keys)
        // Gardé pour comprendre après coup pourquoi un Mac n'a pas réveillé l'iPhone
        UserDefaults.standard.set("\(etat.rawValue), \(connectes.count)/\(macs.count) Mac, \(Date().formatted(.iso8601))", forKey: "etatBluetooth")
    }

    /// Signal d'un Mac (son identifiant de liaison) : 1 santé, 2 calendrier.
    @ObservationIgnored var signal: ((String, UInt8) async -> Void)?

    private struct Mac { let service: CBUUID, caracteristique: CBUUID; var appareil: CBPeripheral?; var abonne = false }
    @ObservationIgnored private var central: CBCentralManager?
    @ObservationIgnored private var macs: [String: Mac] = [:]
    /// Rendus par iOS au réveil, avant de savoir à quel Mac ils correspondent.
    @ObservationIgnored private var rendus: [CBPeripheral] = []
    private static let cleIds = "macsBluetooth"
    private var connus: [String: String] {
        get { UserDefaults.standard.dictionary(forKey: Self.cleIds) as? [String: String] ?? [:] }
        set { UserDefaults.standard.set(newValue, forKey: Self.cleIds) }
    }

    /// À appeler dès le lancement (iOS rend alors les connexions gardées pour l'appli) et à chaque jumelage.
    func suit(_ liens: [Lien]) {
        let l = liens.filter { $0.target == .mac }
        for (id, m) in macs where !l.contains(where: { $0.id == id }) {
            if let a = m.appareil { central?.cancelPeripheralConnection(a) }
            macs[id] = nil; connus[id] = nil
        }
        for x in l where macs[x.id] == nil {
            macs[x.id] = Mac(service: CBUUID(string: MacPairing.wakeID(key: x.pairing.key, "service")), caracteristique: CBUUID(string: MacPairing.wakeID(key: x.pairing.key, "signal")))
        }
        guard !macs.isEmpty else { if central?.state == .poweredOn { central?.stopScan() }; central = nil; return }
        if central == nil {
            central = CBCentralManager(delegate: self, queue: .main, options: [CBCentralManagerOptionRestoreIdentifierKey: "io.github.tmzvqs.monivie.reveil", CBCentralManagerOptionShowPowerAlertKey: false])
        } else { cherche() }
        constate()
    }

    private func mac(_ p: CBPeripheral) -> String? { macs.first { $0.value.appareil?.identifier == p.identifier }?.key }

    private func cherche() {
        guard let c = central, c.state == .poweredOn else { return }
        for (id, m) in macs {
            if let a = m.appareil, a.state == .connected { a.discoverServices([m.service]); continue }
            // Un Mac déjà connu : iOS attend son retour à portée, sans limite de temps et presque sans batterie
            if m.appareil == nil, let u = connus[id].flatMap(UUID.init) { macs[id]?.appareil = rendus.first { $0.identifier == u } ?? c.retrievePeripherals(withIdentifiers: [u]).first }
            if let a = macs[id]?.appareil { a.delegate = self; if a.state == .connected { a.discoverServices([m.service]) } else { c.connect(a) } }
        }
        // Rendu par iOS sans qu'on sache à quel Mac il correspond (mise à jour de l'appli) : lui demander, s'il n'en manque qu'un
        if let r = rendus.first(where: { r in !macs.values.contains { $0.appareil?.identifier == r.identifier } }) {
            let sans = macs.filter { $0.value.appareil == nil }
            if sans.count == 1, let id = sans.first?.key { macs[id]?.appareil = r; r.delegate = self; if r.state == .connected { r.discoverServices([sans.first!.value.service]) } else { c.connect(r) } }
            else { c.cancelPeripheralConnection(r) }
        }
        rendus = []
        guette()
    }

    /// Cet appareil n'offre pas le signal attendu (DomoTech fermé ou relié à nouveau, ou ce n'est pas ce Mac) : reparti de zéro.
    private func oublie(_ id: String, _ p: CBPeripheral) {
        macs[id]?.appareil = nil; macs[id]?.abonne = false; connus[id] = nil
        central?.cancelPeripheralConnection(p)
        constate(); guette()
    }

    /// Guette les Mac pas encore connectés (leur adresse Bluetooth peut aussi avoir changé).
    private func guette() {
        guard let c = central, c.state == .poweredOn else { return }
        let absents = macs.values.filter { $0.appareil?.state != .connected }.map(\.service)
        if absents.isEmpty { c.stopScan() } else { c.scanForPeripherals(withServices: absents) }
    }
}

extension Reveil: CBCentralManagerDelegate, CBPeripheralDelegate {
    nonisolated func centralManager(_ c: CBCentralManager, willRestoreState d: [String: Any]) {
        let l = d[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral] ?? []
        MainActor.assumeIsolated { rendus = l; l.forEach { $0.delegate = self } }
    }
    nonisolated func centralManagerDidUpdateState(_ c: CBCentralManager) { MainActor.assumeIsolated {
            // Bluetooth coupé : les liaisons sont perdues, tout est à refaire à son retour
            if c.state == .poweredOn { cherche() } else { for id in macs.keys { macs[id]?.abonne = false; macs[id]?.appareil = nil } }
            constate()
        } }
    nonisolated func centralManager(_ c: CBCentralManager, didDiscover p: CBPeripheral, advertisementData d: [String: Any], rssi: NSNumber) {
        let vus = (d[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? []) + (d[CBAdvertisementDataOverflowServiceUUIDsKey] as? [CBUUID] ?? [])
        MainActor.assumeIsolated {
            guard let (id, m) = macs.first(where: { vus.contains($0.value.service) }), m.appareil?.state != .connected else { return }
            if let a = m.appareil, a.identifier != p.identifier { c.cancelPeripheralConnection(a) }
            macs[id]?.appareil = p; p.delegate = self
            c.connect(p)
        }
    }
    nonisolated func centralManager(_ c: CBCentralManager, didConnect p: CBPeripheral) {
        MainActor.assumeIsolated {
            guard let id = mac(p), let m = macs[id] else { c.cancelPeripheralConnection(p); return }
            p.discoverServices([m.service]); guette()
        }
    }
    nonisolated func centralManager(_ c: CBCentralManager, didFailToConnect p: CBPeripheral, error: Error?) { MainActor.assumeIsolated { if mac(p) != nil { cherche() } } }
    nonisolated func centralManager(_ c: CBCentralManager, didDisconnectPeripheral p: CBPeripheral, error: Error?) { MainActor.assumeIsolated { if let id = mac(p) { macs[id]?.abonne = false; constate(); cherche() } } }

    nonisolated func peripheral(_ p: CBPeripheral, didDiscoverServices error: Error?) {
        MainActor.assumeIsolated {
            guard let id = mac(p), let m = macs[id] else { return }
            // DomoTech fermé sur ce Mac : attend qu'il réapparaisse
            guard let s = p.services?.first(where: { $0.uuid == m.service }) else { oublie(id, p); return }
            p.discoverCharacteristics([m.caracteristique], for: s)
        }
    }
    nonisolated func peripheral(_ p: CBPeripheral, didDiscoverCharacteristicsFor s: CBService, error: Error?) {
        MainActor.assumeIsolated {
            guard let id = mac(p), let x = s.characteristics?.first(where: { $0.uuid == macs[id]?.caracteristique }) else { return }
            connus[id] = p.identifier.uuidString
            p.setNotifyValue(true, for: x)
        }
    }
    nonisolated func peripheral(_ p: CBPeripheral, didUpdateNotificationStateFor x: CBCharacteristic, error: Error?) {
        let oui = x.isNotifying
        MainActor.assumeIsolated { if let id = mac(p) { macs[id]?.abonne = oui; constate() } }
    }
    nonisolated func peripheral(_ p: CBPeripheral, didModifyServices l: [CBService]) { MainActor.assumeIsolated { if let id = mac(p), let m = macs[id] { p.discoverServices([m.service]) } } }
    nonisolated func peripheral(_ p: CBPeripheral, didUpdateValueFor x: CBCharacteristic, error: Error?) {
        let quoi = x.value?.first
        MainActor.assumeIsolated { if error == nil, let quoi, let id = mac(p) { Task { await signal?(id, quoi) } } }
    }
}

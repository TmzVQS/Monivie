import CoreBluetooth
import Foundation
import MoniKit

/// Écoute le Mac par Bluetooth : quand DomoTech fait signe, iOS rouvre Moni-vie en arrière-plan, même fermée par le système.
/// Rien ne passe par le Bluetooth à part ce signal ; les données partent par le Wi-Fi, chiffrées.
@MainActor
final class Reveil: NSObject {
    static let ici = Reveil()
    /// Signal du Mac : 1 santé, 2 calendrier.
    var signal: ((UInt8) async -> Void)?

    private var central: CBCentralManager?
    private var mac: CBPeripheral?
    private var service: CBUUID?
    private var caracteristique: CBUUID?
    private static let cleId = "macBluetooth"

    /// À appeler dès le lancement (iOS rend alors la connexion gardée pour l'appli) et après un jumelage.
    func suit(_ p: Pairing?) {
        guard let p else {
            if let m = mac { central?.cancelPeripheralConnection(m) }
            if central?.state == .poweredOn { central?.stopScan() }
            central = nil; mac = nil; service = nil
            UserDefaults.standard.removeObject(forKey: Self.cleId)
            return
        }
        let s = CBUUID(string: MacPairing.wakeID(key: p.key, "service"))
        if s != service {
            if service != nil { UserDefaults.standard.removeObject(forKey: Self.cleId); if let m = mac { central?.cancelPeripheralConnection(m); mac = nil } }
            service = s; caracteristique = CBUUID(string: MacPairing.wakeID(key: p.key, "signal"))
        }
        if central == nil {
            central = CBCentralManager(delegate: self, queue: .main, options: [CBCentralManagerOptionRestoreIdentifierKey: "io.github.tmzvqs.monivie.reveil", CBCentralManagerOptionShowPowerAlertKey: false])
        } else { cherche() }
    }

    private func cherche() {
        guard let c = central, c.state == .poweredOn, let service else { return }
        if let m = mac, m.state == .connected { m.discoverServices([service]); return }
        // Le Mac déjà connu : iOS attend son retour à portée, sans limite de temps et presque sans batterie
        if mac == nil, let i = UserDefaults.standard.string(forKey: Self.cleId).flatMap(UUID.init) { mac = c.retrievePeripherals(withIdentifiers: [i]).first }
        if let m = mac { m.delegate = self; c.connect(m) }
        // L'adresse Bluetooth du Mac peut avoir changé : cherche aussi par l'identifiant du jumelage
        c.scanForPeripherals(withServices: [service])
    }

    private func perdu() { mac = nil; cherche() }
}

extension Reveil: CBCentralManagerDelegate, CBPeripheralDelegate {
    nonisolated func centralManager(_ c: CBCentralManager, willRestoreState d: [String: Any]) {
        let l = d[CBCentralManagerRestoredStatePeripheralsKey] as? [CBPeripheral] ?? []
        MainActor.assumeIsolated { mac = l.first; mac?.delegate = self }
    }
    nonisolated func centralManagerDidUpdateState(_ c: CBCentralManager) { MainActor.assumeIsolated { if c.state == .poweredOn { cherche() } } }
    nonisolated func centralManager(_ c: CBCentralManager, didDiscover p: CBPeripheral, advertisementData: [String: Any], rssi: NSNumber) {
        MainActor.assumeIsolated {
            if let m = mac, m.identifier != p.identifier { c.cancelPeripheralConnection(m) }
            mac = p; p.delegate = self
            c.stopScan(); c.connect(p)
        }
    }
    nonisolated func centralManager(_ c: CBCentralManager, didConnect p: CBPeripheral) {
        MainActor.assumeIsolated {
            guard p.identifier == mac?.identifier, let service else { c.cancelPeripheralConnection(p); return }
            c.stopScan(); p.discoverServices([service])
        }
    }
    nonisolated func centralManager(_ c: CBCentralManager, didFailToConnect p: CBPeripheral, error: Error?) { MainActor.assumeIsolated { if p.identifier == mac?.identifier { cherche() } } }
    nonisolated func centralManager(_ c: CBCentralManager, didDisconnectPeripheral p: CBPeripheral, error: Error?) { MainActor.assumeIsolated { if p.identifier == mac?.identifier { cherche() } } }

    nonisolated func peripheral(_ p: CBPeripheral, didDiscoverServices error: Error?) {
        MainActor.assumeIsolated {
            guard let caracteristique else { return }
            // DomoTech fermé sur le Mac : attend qu'il réapparaisse
            guard let s = p.services?.first(where: { $0.uuid == service }) else { central?.cancelPeripheralConnection(p); return }
            p.discoverCharacteristics([caracteristique], for: s)
        }
    }
    nonisolated func peripheral(_ p: CBPeripheral, didDiscoverCharacteristicsFor s: CBService, error: Error?) {
        MainActor.assumeIsolated {
            guard let x = s.characteristics?.first(where: { $0.uuid == caracteristique }) else { return }
            UserDefaults.standard.set(p.identifier.uuidString, forKey: Self.cleId)
            p.setNotifyValue(true, for: x)
        }
    }
    nonisolated func peripheral(_ p: CBPeripheral, didModifyServices l: [CBService]) { MainActor.assumeIsolated { if let service { p.discoverServices([service]) } } }
    nonisolated func peripheral(_ p: CBPeripheral, didUpdateValueFor x: CBCharacteristic, error: Error?) {
        let quoi = x.value?.first
        MainActor.assumeIsolated { if error == nil, let quoi { Task { await signal?(quoi) } } }
    }
}

import SwiftUI
import AVFoundation
import MoniKit

@main
struct MonivieApp: App {
    @State private var app = AppModel()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            HomeView()
                .environment(app)
                .tint(.monivie)
                .onChange(of: phase) { _, p in if p == .active { Task { await app.sendIfDue() } } }
                .onOpenURL { url in _ = app.pair(link: url.absoluteString) }
                #if DEBUG
                // Versions de test : jumelage par argument (« -pair monivie://relier?… »), pour les essais au simulateur
                .task {
                    let args = ProcessInfo.processInfo.arguments
                    if let i = args.firstIndex(of: "-pair"), i + 1 < args.count { _ = app.pair(link: args[i + 1]); await app.sendIfDue() }
                }
                #endif
        }
    }
}

extension Color {
    static let monivie = Color(red: 0.85, green: 0.20, blue: 0.23)
    static let monivieOrange = Color(red: 1.0, green: 0.54, blue: 0.30)
}

struct HomeView: View {
    @Environment(AppModel.self) private var app
    @State private var pairing = false
    @State private var confirmUnpair = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    hero
                    if app.pairing == nil { pairCard } else { sendCard }
                    whatCard
                    if app.pairing != nil { settingsCard }
                }
                .padding(16)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Moni-vie")
            .sheet(isPresented: $pairing) { PairSheet() }
            .confirmationDialog("Délier ce téléphone Android ?", isPresented: $confirmUnpair, titleVisibility: .visible) {
                Button("Délier", role: .destructive) { app.unpair() }
            } message: { Text("L'iPhone n'enverra plus rien. Les données déjà reçues restent sur Android.") }
        }
    }

    private var hero: some View {
        VStack(alignment: .leading, spacing: 8) {
            Image(systemName: "heart.text.square.fill").font(.system(size: 40)).foregroundStyle(.white)
            Text("Santé vers Moni-vie").font(.title.bold()).foregroundStyle(.white)
            Text("Vos pas, votre sommeil, votre cœur, votre poids et vos entraînements Apple Watch (avec leur tracé GPS), envoyés à votre téléphone Android par le Wi-Fi de la maison. Rien ne passe par Internet.")
                .font(.subheadline).foregroundStyle(.white.opacity(0.92))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(20)
        .background(LinearGradient(colors: [.monivie, .monivieOrange], startPoint: .topLeading, endPoint: .bottomTrailing), in: .rect(cornerRadius: 24))
    }

    private var pairCard: some View {
        Card {
            Text("Relier à Moni-vie Android").font(.headline)
            Text("Sur le téléphone Android : Moni-vie › Réglages › iPhone et Apple Watch. Un QR code s'affiche : scannez-le.")
                .font(.subheadline).foregroundStyle(.secondary)
            Button { pairing = true } label: {
                Label("Scanner le QR code", systemImage: "qrcode.viewfinder").frame(maxWidth: .infinity).padding(.vertical, 6)
            }.buttonStyle(.borderedProminent)
        }
    }

    private var sendCard: some View {
        Card {
            HStack {
                Image(systemName: "iphone.and.arrow.forward").foregroundStyle(Color.monivie)
                Text("Relié à « \(app.pairing?.name ?? "Android") »").font(.headline)
            }
            if let d = app.lastSent {
                Text("Dernier envoi \(d.formatted(.relative(presentation: .named)))" + (app.lastSummary.isEmpty ? "" : " : \(app.lastSummary)."))
                    .font(.subheadline).foregroundStyle(.secondary)
            } else {
                Text("Pas encore d'envoi. Le premier reprend tout l'historique de Santé : comptez quelques minutes.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
            if app.sending {
                ProgressView(value: app.progress).tint(.monivie)
                Text(app.step).font(.footnote).foregroundStyle(.secondary)
                Text("Gardez l'appli ouverte pendant l'envoi.").font(.caption).foregroundStyle(.secondary)
            } else {
                Button { Task { await app.send() } } label: {
                    Label("Envoyer maintenant", systemImage: "paperplane.fill").frame(maxWidth: .infinity).padding(.vertical, 6)
                }.buttonStyle(.borderedProminent)
            }
            if let e = app.error { Text(e).font(.footnote).foregroundStyle(.red) }
        }
    }

    private var whatCard: some View {
        Card {
            Text("Ce qui est envoyé").font(.headline)
            ForEach([
                ("figure.walk", "Pas, distance, étages, minutes d'exercice, calories"),
                ("bed.double.fill", "Sommeil et ses phases"),
                ("heart.fill", "Pouls, pouls au repos, VFC, oxygène, respiration"),
                ("scalemass.fill", "Poids, masse grasse, tension, glycémie, température"),
                ("figure.run", "Entraînements : sport, durée, distance, calories, pouls, tracé GPS"),
                ("fork.knife", "Nutrition et hydratation"),
            ], id: \.1) { icon, text in
                Label(text, systemImage: icon).font(.subheadline)
            }
            Text("Seulement ce que vous autorisez dans Santé. Tout est chiffré avec la clé du QR code, que seul votre téléphone Android connaît.")
                .font(.caption).foregroundStyle(.secondary)
        }
    }

    private var settingsCard: some View {
        @Bindable var app = app
        return Card {
            Toggle("Envoyer à l'ouverture de l'appli", isOn: $app.autoSend)
            Text("Au plus une fois par heure, si le téléphone Android est sur le même Wi-Fi.").font(.caption).foregroundStyle(.secondary)
            Divider()
            Button("Relier à nouveau (nouveau QR code)") { pairing = true }
            Button("Délier", role: .destructive) { confirmUnpair = true }
        }
    }
}

struct Card<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 10) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 20))
    }
}

struct PairSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var error: String?

    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                QRScanner { code in
                    if let e = app.pair(link: code) { error = e } else {
                        dismiss()
                        Task { await app.send() }
                    }
                }
                .clipShape(.rect(cornerRadius: 20))
                .frame(maxHeight: 420)
                Text("Visez le QR code affiché par Moni-vie sur le téléphone Android (Réglages › iPhone et Apple Watch).")
                    .font(.subheadline).multilineTextAlignment(.center).foregroundStyle(.secondary)
                if let error { Text(error).font(.footnote).foregroundStyle(.red) }
                Spacer()
            }
            .padding()
            .navigationTitle("Relier")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Annuler") { dismiss() } } }
        }
    }
}

struct QRScanner: UIViewControllerRepresentable {
    let found: (String) -> Void

    func makeUIViewController(context: Context) -> ScannerController {
        let c = ScannerController(); c.found = found; return c
    }
    func updateUIViewController(_ c: ScannerController, context: Context) {}

    final class ScannerController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
        var found: ((String) -> Void)?
        private let session = AVCaptureSession()
        private var last: String?

        override func viewDidLoad() {
            super.viewDidLoad()
            view.backgroundColor = .black
            guard let device = AVCaptureDevice.default(for: .video), let input = try? AVCaptureDeviceInput(device: device),
                  session.canAddInput(input) else {
                let l = UILabel(); l.text = "Caméra indisponible"; l.textColor = .white; l.textAlignment = .center
                l.frame = view.bounds; l.autoresizingMask = [.flexibleWidth, .flexibleHeight]; view.addSubview(l)
                return
            }
            session.addInput(input)
            let out = AVCaptureMetadataOutput()
            guard session.canAddOutput(out) else { return }
            session.addOutput(out)
            out.setMetadataObjectsDelegate(self, queue: .main)
            out.metadataObjectTypes = [.qr]
            let layer = AVCaptureVideoPreviewLayer(session: session)
            layer.videoGravity = .resizeAspectFill
            layer.frame = view.bounds
            view.layer.addSublayer(layer)
            DispatchQueue.global(qos: .userInitiated).async { [session] in session.startRunning() }
        }

        override func viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            view.layer.sublayers?.forEach { $0.frame = view.bounds }
        }

        override func viewWillDisappear(_ animated: Bool) {
            super.viewWillDisappear(animated)
            DispatchQueue.global().async { [session] in session.stopRunning() }
        }

        func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objects: [AVMetadataObject], from connection: AVCaptureConnection) {
            guard let s = (objects.first as? AVMetadataMachineReadableCodeObject)?.stringValue, s != last else { return }
            last = s
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            found?(s)
        }
    }
}

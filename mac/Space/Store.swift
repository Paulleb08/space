import Foundation
import ImageIO
import UniformTypeIdentifiers
import WidgetKit

@MainActor
final class Store: ObservableObject {
    @Published var items: [Item] = []
    @Published var statut = ""
    @Published var occupe = false
    @Published var cours: [Claude.Cours] = []

    private let demo = ProcessInfo.processInfo.arguments.contains("-demo")

    var notion: Notion? {
        let token = Keychain.lire("notionToken"), base = Keychain.lire("notionBase")
        return token.isEmpty || base.isEmpty ? nil : Notion(token: token, databaseID: base)
    }

    var claude: Claude? {
        let cle = Keychain.lire("claudeKey")
        return cle.isEmpty ? nil : Claude(apiKey: cle)
    }

    /// Shown in the menu bar: overdue, today and tomorrow.
    var urgents: Int { items.filter { ($0.joursRestants() ?? 99) <= 1 }.count }

    init() {
        if demo { items = Item.exemples; cours = Item.coursExemples; return } // CI screenshot, no Notion
        cours = (UserDefaults.standard.data(forKey: "edt")).flatMap { try? JSONDecoder().decode([Claude.Cours].self, from: $0) } ?? []
        Task { [weak self] in
            while let self {
                await self.rafraichir()
                try? await Task.sleep(nanoseconds: 15 * 60 * 1_000_000_000)
            }
        }
    }

    func rafraichir() async {
        guard !occupe else { return } // one refresh at a time: a second one would re-sort the same notes
        guard let notion else { // local mode: notes stay on this Mac
            items = Store.notesLocales
            enregistrer()
            return
        }
        statut = ""
        occupe = true
        defer { occupe = false }
        do {
            var liste = try await notion.lister()
            // Notes typed in Notion (e.g. on the phone) have no category: Claude sorts a few per refresh,
            // one at a time to stay under Notion's ~3 requests/second.
            if let claude {
                let aTrier = liste.indices.filter { liste[$0].categorie == nil && !liste[$0].titre.trimmingCharacters(in: .whitespaces).isEmpty }
                for i in aTrier.prefix(5) {
                    do {
                        guard let c = try await claude.classer(liste[i].titre), let cat = c.categorie else { continue }
                        var props = Notion.categorie(cat)
                        if liste[i].echeance == nil, let d = c.echeance { props = props + Notion.echeance(d) }
                        liste[i] = try await notion.modifier(liste[i].id, props)
                    } catch {
                        statut = error.localizedDescription
                    }
                }
            }
            items = liste
            SharedCache.save(liste)
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            statut = error.localizedDescription
        }
    }

    func ajouter(_ texte: String, categorie: Categorie?, echeance: Date?) async -> Bool {
        guard !demo else { return false }
        occupe = true
        defer { occupe = false }
        var cat = categorie
        var date = echeance.map { Item.jour.string(from: $0) }
        if cat == nil, let claude {
            statut = "Claude range ta note…"
            if let c = try? await claude.classer(texte) {
                cat = c.categorie
                date = date ?? c.echeance
            }
        }
        guard let notion else {
            let item = Item(id: UUID().uuidString, titre: texte, categorie: cat, echeance: date)
            items.append(item)
            statut = "Rangé dans \(item.categorie?.label ?? "📥 À trier")"
            enregistrer()
            return true
        }
        do {
            let item = try await notion.creer(Notion.titre(texte) + Notion.categorie(cat) + Notion.echeance(date))
            items.append(item)
            statut = "Rangé dans \(item.categorie?.label ?? "📥 À trier")"
            SharedCache.save(items)
            WidgetCenter.shared.reloadAllTimelines()
            return true
        } catch {
            statut = error.localizedDescription
            return false
        }
    }

    func deplacer(_ item: Item, vers categorie: Categorie?) async {
        guard notion != nil else {
            if let i = items.firstIndex(where: { $0.id == item.id }) { items[i].categorie = categorie }
            return enregistrer()
        }
        await modifier(item, Notion.categorie(categorie))
    }

    func terminer(_ item: Item) async {
        guard notion != nil else {
            items.removeAll { $0.id == item.id }
            return enregistrer()
        }
        await modifier(item, Notion.fait)
    }

    // Local notes have their own key so configuring Notion later never overwrites them.
    private static var notesLocales: [Item] {
        UserDefaults.standard.data(forKey: "notesLocales").flatMap { try? JSONDecoder().decode([Item].self, from: $0) } ?? []
    }

    private func enregistrer() {
        if notion == nil, !demo { UserDefaults.standard.set(try? JSONEncoder().encode(items), forKey: "notesLocales") }
        SharedCache.save(items)
        WidgetCenter.shared.reloadAllTimelines()
    }

    /// Rebuilds the weekly timetable from a screenshot.
    func importerEdt(_ url: URL) async {
        guard let claude else { statut = "Ajoute ta clé Claude dans Réglages (⌘,) pour lire une capture."; return }
        occupe = true
        defer { occupe = false }
        statut = "Claude lit ton emploi du temps…"
        do {
            let acces = url.startAccessingSecurityScopedResource()
            defer { if acces { url.stopAccessingSecurityScopedResource() } }
            guard let jpeg = Store.jpeg(url) else { throw AppError(message: "Image illisible") }
            guard let liste = try await claude.emploiDuTemps(jpeg: jpeg), !liste.isEmpty else { throw AppError(message: "Aucun cours reconnu sur la capture") }
            cours = liste
            UserDefaults.standard.set(try? JSONEncoder().encode(liste), forKey: "edt")
            statut = "\(liste.count) cours importés"
        } catch {
            statut = error.localizedDescription
        }
    }

    /// Image → JPEG under 2048 px: keeps the upload small and readable for the model.
    static func jpeg(_ url: URL) -> Data? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
                  kCGImageSourceCreateThumbnailFromImageAlways: true,
                  kCGImageSourceThumbnailMaxPixelSize: 2048,
                  kCGImageSourceCreateThumbnailWithTransform: true,
              ] as CFDictionary) else { return nil }
        let data = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(dest, image, [kCGImageDestinationLossyCompressionQuality: 0.9] as CFDictionary)
        return CGImageDestinationFinalize(dest) ? data as Data : nil
    }

    private func modifier(_ item: Item, _ props: [String: Any]) async {
        guard let notion else { return }
        do {
            let maj = try await notion.modifier(item.id, props)
            if props["Fait"] != nil {
                items.removeAll { $0.id == item.id }
            } else if let i = items.firstIndex(where: { $0.id == item.id }) {
                items[i] = maj
            }
            SharedCache.save(items)
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            statut = error.localizedDescription
        }
    }
}

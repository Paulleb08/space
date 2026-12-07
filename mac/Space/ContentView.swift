import AppKit
import SwiftUI

/// Poster calendar: huge month title, crossword month grid, notes listed like crossword clues.
struct ContentView: View {
    @EnvironmentObject var store: Store
    @State private var onglet: Onglet = .avenir
    @State private var projet: Categorie = .projetPro
    @State private var mois = Date()
    @State private var jourChoisi: String?
    @State private var jourVu = Date()
    @State private var importer = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                entete
                AjoutView().padding(.top, 22)
                onglets.padding(.top, 22)
                if onglet == .projets {
                    HStack(spacing: 0) {
                        bouton("💼 Pro", actif: projet == .projetPro) { projet = .projetPro }
                        bouton("🏡 Perso", actif: projet == .projetPerso) { projet = .projetPerso }
                    }
                    .fixedSize()
                    .overlay(Rectangle().stroke(Theme.encre, lineWidth: 2))
                    .padding(.top, 10)
                }
                if onglet == .jour { journee.padding(.top, 18) }
                if !store.statut.isEmpty {
                    Text(store.statut.uppercased())
                        .font(.system(size: 11, weight: .semibold, design: .monospaced))
                        .opacity(0.6).padding(.top, 12)
                }
                if onglet == .avenir {
                    GrilleMois(mois: mois, items: store.items, selection: $jourChoisi).padding(.top, 18)
                }

                let liste = listeAffichee
                Text(titreListe).font(.system(size: 13, weight: .black)).tracking(2).padding(.top, 26)
                Rectangle().fill(Theme.encre).frame(height: 2).padding(.top, 6)
                if liste.isEmpty && !store.occupe {
                    Text("RIEN DE PRÉVU").font(.system(size: 12, weight: .bold, design: .monospaced)).opacity(0.5).padding(.top, 12)
                }
                LazyVStack(spacing: 0) {
                    ForEach(liste) { LigneView(item: $0) }
                }
            }
            .padding(.horizontal, 44).padding(.vertical, 36)
            .frame(maxWidth: 760, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .foregroundStyle(Theme.encre)
        .background(Theme.papier)
        .fileImporter(isPresented: $importer, allowedContentTypes: [.image]) { resultat in
            if case .success(let url) = resultat { Task { await store.importerEdt(url) } }
        }
        .onAppear { if CommandLine.arguments.contains("-jour") { onglet = .jour } } // CI screenshot of the day view
    }

    /// Day view: courses hour by hour (from the imported timetable); the day's tasks are listed below.
    private var journee: some View {
        let semaine = Calendar(identifier: .iso8601).component(.weekday, from: jourVu) // 1 = Sunday
        let jourISO = semaine == 1 ? 7 : semaine - 1
        let duJour = store.cours.filter { $0.jour == jourISO }
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Button { jourVu = Calendar.current.date(byAdding: .day, value: -1, to: jourVu) ?? jourVu } label: { Image(systemName: "arrow.left") }
                Text(jourVu.formatted(.dateTime.weekday(.wide).day().month(.wide)).uppercased())
                    .font(.system(size: 22, weight: .black)).frame(maxWidth: .infinity)
                Button { jourVu = Calendar.current.date(byAdding: .day, value: 1, to: jourVu) ?? jourVu } label: { Image(systemName: "arrow.right") }
            }
            .buttonStyle(.plain).font(.system(size: 18, weight: .black))
            VStack(spacing: 0) {
                if duJour.isEmpty {
                    Text("PAS DE COURS").font(.system(size: 12, weight: .bold, design: .monospaced)).opacity(0.5)
                        .padding(12).frame(maxWidth: .infinity, alignment: .leading)
                }
                ForEach(Array(duJour.enumerated()), id: \.offset) { i, k in
                    HStack(spacing: 0) {
                        VStack(alignment: .leading) {
                            Text(k.debut).font(.system(size: 14, weight: .black, design: .monospaced))
                            Text(k.fin).font(.system(size: 11, design: .monospaced)).opacity(0.7)
                        }
                        .foregroundStyle(Theme.papier).padding(8).frame(width: 76, alignment: .leading).frame(maxHeight: .infinity)
                        .background(Theme.encre)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(k.matiere).font(.system(size: 15, weight: .bold))
                            if !k.salle.isEmpty { Text(k.salle).font(.system(size: 11, weight: .semibold, design: .monospaced)).opacity(0.6) }
                        }
                        .padding(10)
                        Spacer()
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .overlay(alignment: .top) { if i > 0 { Rectangle().fill(Theme.encre).frame(height: 1) } }
                }
            }
            .overlay(Rectangle().stroke(Theme.encre, lineWidth: 2))
            Button { importer = true } label: {
                Text("📷 IMPORTER UNE CAPTURE DE MON EMPLOI DU TEMPS").font(.system(size: 11, weight: .heavy))
                    .padding(.horizontal, 10).padding(.vertical, 6).overlay(Rectangle().stroke(Theme.encre, lineWidth: 2))
            }
            .buttonStyle(.plain).disabled(store.occupe)
            Text("ou glisse l'image ici").font(.system(size: 10, design: .monospaced)).opacity(0.5)
        }
        .dropDestination(for: URL.self) { urls, _ in
            guard let url = urls.first else { return false }
            Task { await store.importerEdt(url) }
            return true
        }
    }

    private var entete: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text("🪐 SPACE").font(.system(size: 13, weight: .black)).tracking(3)
                Spacer()
                if store.occupe { ProgressView().controlSize(.small) }
                Button { Task { await store.rafraichir() } } label: { Image(systemName: "arrow.clockwise").fontWeight(.bold) }
                    .buttonStyle(.plain).help("Rafraîchir").keyboardShortcut("r")
            }
            Rectangle().fill(Theme.encre).frame(height: 4).padding(.top, 8)
            HStack(alignment: .firstTextBaseline, spacing: 14) {
                Text(mois.formatted(.dateTime.month(.wide)).uppercased())
                    .font(.system(size: 68, weight: .black)).lineLimit(1).minimumScaleFactor(0.4)
                Text(mois.formatted(.dateTime.year()))
                    .font(.system(size: 68, weight: .black)).foregroundStyle(couleur(.devoir))
                Spacer(minLength: 8)
                Button { changerMois(-1) } label: { Image(systemName: "arrow.left") }.help("Mois précédent")
                Button { changerMois(1) } label: { Image(systemName: "arrow.right") }.help("Mois suivant")
            }
            .buttonStyle(.plain)
            .font(.system(size: 20, weight: .black))
            HStack {
                Text("DEVOIRS · COURSES · PROJETS")
                Spacer()
                Text("\(store.items.count) NOTES — \(store.urgents) URGENT\(store.urgents > 1 ? "S" : "")")
            }
            .font(.system(size: 11, weight: .bold, design: .monospaced))
            Rectangle().fill(Theme.encre).frame(height: 1).padding(.top, 8)
        }
    }

    private var onglets: some View {
        let aTrier = Onglet.trier.filtre(store.items).count
        return HStack(spacing: 0) {
            ForEach(Onglet.allCases) { o in
                if o != .trier || aTrier > 0 {
                    bouton(o == .trier ? "\(o.rawValue) \(aTrier)" : o.rawValue, actif: onglet == o) {
                        onglet = o
                        jourChoisi = nil
                    }
                }
            }
        }
        .overlay(Rectangle().stroke(Theme.encre, lineWidth: 2))
    }

    private func bouton(_ titre: String, actif: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(titre.uppercased())
                .font(.system(size: 12, weight: .heavy))
                .lineLimit(1)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .frame(maxWidth: .infinity)
                .foregroundStyle(actif ? Theme.papier : Theme.encre)
                .background(actif ? Theme.encre : Color.clear)
                .border(Theme.encre, width: 1)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func changerMois(_ n: Int) {
        mois = Calendar.current.date(byAdding: .month, value: n, to: mois) ?? mois
        jourChoisi = nil
    }

    private var listeAffichee: [Item] {
        let base = onglet.filtre(store.items, projet: projet, jour: jourVu)
        guard onglet == .avenir, let jourChoisi else { return base }
        return base.filter { $0.echeance?.hasPrefix(jourChoisi) == true }
    }

    private var titreListe: String {
        if onglet == .jour { return "À FAIRE CE JOUR" }
        if onglet == .avenir, let j = jourChoisi, let d = Item.jour.date(from: j) {
            return "LE " + d.formatted(.dateTime.weekday(.wide).day().month(.wide)).uppercased()
        }
        return onglet == .avenir ? "DÉFINITIONS — À VENIR" : "DÉFINITIONS — " + onglet.rawValue.uppercased()
    }
}

struct AjoutView: View {
    @EnvironmentObject var store: Store
    @State private var texte = ""
    @State private var categorie: Categorie?
    @State private var avecDate = false
    @State private var date = Date()

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 0) {
                TextField("+ Nouvelle note… « rendre DM de physique vendredi »", text: $texte)
                    .textFieldStyle(.plain).font(.system(size: 15, weight: .medium))
                    .padding(10)
                    .onSubmit(ajouter)
                Button(action: ajouter) {
                    Text("AJOUTER").font(.system(size: 12, weight: .black)).tracking(1)
                        .foregroundStyle(Theme.papier)
                        .padding(.horizontal, 16).frame(maxHeight: .infinity)
                        .background(Theme.encre)
                }
                .buttonStyle(.plain)
                .disabled(texte.trimmingCharacters(in: .whitespaces).isEmpty || store.occupe)
            }
            .fixedSize(horizontal: false, vertical: true)
            .overlay(Rectangle().stroke(Theme.encre, lineWidth: 2))
            HStack(spacing: 12) {
                Picker("", selection: $categorie) {
                    Text("✨ Auto").tag(Categorie?.none)
                    ForEach(Categorie.allCases) { Text($0.label).tag(Categorie?.some($0)) }
                }
                .labelsHidden().fixedSize()
                Toggle("Échéance", isOn: $avecDate).toggleStyle(.checkbox)
                if avecDate { DatePicker("", selection: $date, displayedComponents: .date).labelsHidden().fixedSize() }
            }
            .controlSize(.small)
        }
    }

    private func ajouter() {
        let t = texte.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, !store.occupe else { return }
        Task {
            if await store.ajouter(String(t.prefix(2000)), categorie: categorie, echeance: avecDate ? date : nil) {
                texte = ""
                avecDate = false
                categorie = nil
            }
        }
    }
}

struct LigneView: View {
    @EnvironmentObject var store: Store
    let item: Item
    @State private var survol = false

    var body: some View {
        HStack(spacing: 12) {
            Button { Task { await store.terminer(item) } } label: {
                Rectangle().strokeBorder(Theme.encre, lineWidth: 2)
                    .frame(width: 16, height: 16)
                    .overlay { if survol { Image(systemName: "checkmark").font(.system(size: 10, weight: .black)) } }
            }
            .buttonStyle(.plain).help("Marquer comme fait")

            CaseJour(item: item)

            VStack(alignment: .leading, spacing: 2) {
                Text(item.titre).font(.system(size: 14, weight: .semibold)).textSelection(.enabled)
                if let j = item.joursRestants(), let d = item.date {
                    Text(Item.libelle(jours: j, date: d).uppercased())
                        .font(.system(size: 10, weight: .bold, design: .monospaced))
                        .foregroundStyle(j < 0 ? couleur(.devoir) : Theme.encre.opacity(j <= 1 ? 1 : 0.55))
                }
            }
            Spacer(minLength: 12)
            Menu {
                ForEach(Categorie.allCases) { c in
                    Button(c.label) { Task { await store.deplacer(item, vers: c) } }
                }
            } label: {
                Text((item.categorie?.label ?? "📥 À trier").uppercased()).font(.system(size: 10, weight: .heavy))
            }
            .menuStyle(.borderlessButton).menuIndicator(.hidden).fixedSize()
            .padding(.horizontal, 6).padding(.vertical, 3)
            .overlay(Rectangle().stroke(Theme.encre, lineWidth: 1.5))
        }
        .disabled(store.occupe) // a refresh in progress would overwrite the change
        .padding(.vertical, 8).padding(.horizontal, 4)
        .background(survol ? Theme.encre.opacity(0.05) : Color.clear)
        .overlay(alignment: .bottom) { Rectangle().fill(Theme.encre).frame(height: 1) }
        .onHover { survol = $0 }
    }
}

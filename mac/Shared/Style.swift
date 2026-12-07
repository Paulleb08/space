import AppKit
import SwiftUI

/// Poster-calendar look: cream paper, black ink, flat bright colours, crossword grid.
enum Theme {
    static let papier = Color.dynamique(0xF3EEE3, 0x15140F)
    static let encre = Color.dynamique(0x15140F, 0xF3EEE3)
    static let noir = Color(red: 0.08, green: 0.08, blue: 0.06) // text on colour blocks, both modes
}

extension Color {
    static func dynamique(_ clair: UInt32, _ sombre: UInt32) -> Color {
        Color(nsColor: NSColor(name: nil) { apparence in
            let hex = apparence.bestMatch(from: [.aqua, .darkAqua]) == .darkAqua ? sombre : clair
            return NSColor(srgbRed: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                           blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
        })
    }
}

func couleur(_ c: Categorie?) -> Color {
    switch c {
    case .devoir: return Color(red: 0.91, green: 0.29, blue: 0.18)
    case .courses: return Color(red: 0.17, green: 0.66, blue: 0.33)
    case .projetPro: return Color(red: 0.20, green: 0.40, blue: 1.0)
    case .projetPerso: return Color(red: 0.97, green: 0.73, blue: 0.0)
    case nil: return Color(red: 0.62, green: 0.60, blue: 0.55)
    }
}

enum Calendrier {
    /// Cells of a month grid, Monday first; nil = empty cell before the 1st / after the last day.
    static func jours(_ mois: Date, calendrier: Calendar = .current) -> [Date?] {
        var cal = calendrier
        cal.firstWeekday = 2
        guard let debut = cal.dateInterval(of: .month, for: mois)?.start,
              let n = cal.range(of: .day, in: .month, for: mois)?.count else { return [] }
        let decalage = (cal.component(.weekday, from: debut) - cal.firstWeekday + 7) % 7
        var cases: [Date?] = Array(repeating: nil, count: decalage)
        for d in 0..<n { cases.append(cal.date(byAdding: .day, value: d, to: debut)) }
        while cases.count % 7 != 0 { cases.append(nil) }
        return cases
    }
}

/// Month as a crossword: black blocks for empty cells, small day numbers, cells filled with the category colour.
struct GrilleMois: View {
    let mois: Date
    let items: [Item]
    var selection: Binding<String?>? = nil
    var police: CGFloat = 12

    var body: some View {
        let cases = Calendrier.jours(mois)
        let parJour = Dictionary(grouping: items) { String(($0.echeance ?? "").prefix(10)) }
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(Array(["L", "M", "M", "J", "V", "S", "D"].enumerated()), id: \.offset) { _, lettre in
                    Text(lettre).font(.system(size: police, weight: .black)).frame(maxWidth: .infinity)
                }
            }
            .padding(.bottom, police / 3)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 0), count: 7), spacing: 0) {
                ForEach(cases.indices, id: \.self) { i in
                    if let jour = cases[i] {
                        let cle = Item.jour.string(from: jour)
                        caseJour(jour, cle: cle, items: parJour[cle] ?? [])
                    } else {
                        Rectangle().fill(Theme.encre).aspectRatio(1, contentMode: .fit)
                    }
                }
            }
            .overlay(Rectangle().stroke(Theme.encre, lineWidth: police / 6))
        }
    }

    private func caseJour(_ jour: Date, cle: String, items: [Item]) -> some View {
        let choisi = selection?.wrappedValue == cle
        let fond = choisi ? Theme.encre : items.first.map { couleur($0.categorie) } ?? Theme.papier
        let texte = choisi ? Theme.papier : items.isEmpty ? Theme.encre : Theme.noir
        return ZStack(alignment: .topLeading) {
            Rectangle().fill(fond)
            Text("\(Calendar.current.component(.day, from: jour))")
                .font(.system(size: police, weight: .bold, design: .monospaced))
                .padding(police / 4)
            if items.count > 1 {
                Text("×\(items.count)")
                    .font(.system(size: police * 0.8, weight: .black, design: .monospaced))
                    .padding(police / 4)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
            }
        }
        .foregroundStyle(texte)
        .aspectRatio(1, contentMode: .fit)
        .border(Theme.encre, width: 0.75)
        .overlay {
            if Calendar.current.isDateInToday(jour) { Rectangle().strokeBorder(Theme.encre, lineWidth: police / 4) }
        }
        .contentShape(Rectangle())
        .onTapGesture { selection?.wrappedValue = choisi ? nil : cle }
    }
}

/// Square block with the day number, filled with the category colour (like a single crossword cell).
struct CaseJour: View {
    let item: Item
    var taille: CGFloat = 34

    var body: some View {
        Text(item.date.map { "\(Calendar.current.component(.day, from: $0))" } ?? "—")
            .font(.system(size: taille * 0.42, weight: .heavy, design: .monospaced))
            .foregroundStyle(Theme.noir)
            .frame(width: taille, height: taille)
            .background(couleur(item.categorie))
            .border(Theme.encre, width: max(1, taille / 22))
    }
}

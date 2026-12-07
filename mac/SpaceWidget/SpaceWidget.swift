import SwiftUI
import WidgetKit

struct Entree: TimelineEntry {
    let date: Date
    let items: [Item]
}

/// Reads the list the app last saved in the App Group; the app reloads the widget after every change.
struct Fournisseur: TimelineProvider {
    func placeholder(in context: Context) -> Entree {
        Entree(date: Date(), items: Onglet.avenir.filtre(Item.exemples))
    }

    func getSnapshot(in context: Context, completion: @escaping (Entree) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : entree())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<Entree>) -> Void) {
        // Recompute "demain"/"en retard" at least every 30 min, even if the app is closed.
        completion(Timeline(entries: [entree()], policy: .after(Date().addingTimeInterval(1_800))))
    }

    private func entree() -> Entree {
        let items = Onglet.avenir.filtre(SharedCache.load()).sorted { ($0.echeance ?? "") < ($1.echeance ?? "") }
        return Entree(date: Date(), items: items)
    }
}

struct SpaceWidgetView: View {
    @Environment(\.widgetFamily) private var famille
    let entree: Entree

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            switch famille {
            case .systemSmall:
                titre(24)
                liste(3)
            case .systemMedium:
                titre(26)
                liste(4)
            default:
                titre(34)
                GrilleMois(mois: entree.date, items: entree.items, police: 9)
                liste(3)
            }
            Spacer(minLength: 0)
        }
        .foregroundStyle(Theme.encre)
        .containerBackground(Theme.papier, for: .widget)
    }

    private func titre(_ taille: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(entree.date.formatted(.dateTime.month(.abbreviated)).uppercased())
                    .font(.system(size: taille, weight: .black)).lineLimit(1).minimumScaleFactor(0.6)
                Text(entree.date.formatted(.dateTime.day()))
                    .font(.system(size: taille, weight: .black)).foregroundStyle(couleur(.devoir))
                Spacer(minLength: 0)
                Text("🪐").font(.system(size: taille * 0.45))
            }
            Rectangle().fill(Theme.encre).frame(height: 3)
        }
    }

    private func liste(_ n: Int) -> some View {
        let items = entree.items.filter { ($0.joursRestants(depuis: entree.date) ?? -1) >= -7 }.prefix(n)
        return VStack(alignment: .leading, spacing: 4) {
            if items.isEmpty {
                Text("RIEN DE PRÉVU").font(.system(size: 10, weight: .bold, design: .monospaced)).opacity(0.5)
            }
            ForEach(items) { item in
                HStack(spacing: 6) {
                    CaseJour(item: item, taille: 18)
                    Text(item.titre).font(.system(size: 11, weight: .semibold)).lineLimit(1)
                    Spacer(minLength: 2)
                    if let j = item.joursRestants(depuis: entree.date) {
                        Text(j < 0 ? "RETARD" : j == 0 ? "AUJ." : j == 1 ? "DEMAIN" : "J-\(j)")
                            .font(.system(size: 9, weight: .heavy, design: .monospaced))
                            .foregroundStyle(j < 0 ? couleur(.devoir) : Theme.encre)
                    }
                }
            }
        }
    }
}

@main
struct SpaceWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "SpaceWidget", provider: Fournisseur()) { SpaceWidgetView(entree: $0) }
            .configurationDisplayName("Space — À venir")
            .description("Tes prochains devoirs, courses et projets.")
            .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}

import Foundation

/// Sorts a note into a category and finds its due date. Raw HTTP: there is no official Swift SDK.
struct Claude {
    let apiKey: String
    var session: URLSession = .shared

    struct Classement: Equatable {
        var categorie: Categorie?
        var echeance: String?
    }

    static func consigne(aujourdhui: String) -> String {
        """
        Tu ranges les notes personnelles d'un étudiant. Nous sommes le \(aujourdhui).
        Catégories :
        - "Devoir" : devoir à rendre, exercice, évaluation / examen / contrôle à réviser, tout ce qui est scolaire.
        - "Courses" : liste de courses, achat, pense-bête du quotidien non professionnel (RDV médecin, appeler mamie...).
        - "Projet pro" : projet ou tâche liée au travail, stage, entreprise, client, carrière.
        - "Projet perso" : projet personnel (loisir, voyage, création, sport...).
        Donne aussi l'échéance au format AAAA-MM-JJ si la note en mentionne une (ex. "demain", "vendredi", "le 12"), sinon "".
        """
    }

    static let schema: [String: Any] = [
        "type": "object",
        "properties": [
            "categorie": ["type": "string", "enum": Categorie.allCases.map(\.rawValue)],
            "echeance": ["type": "string"],
        ],
        "required": ["categorie", "echeance"],
        "additionalProperties": false,
    ]

    func classer(_ texte: String) async throws -> Classement? {
        Claude.lire(try await envoyer(system: Claude.consigne(aujourdhui: Item.jour.string(from: Date())), contenu: texte, schema: Claude.schema, max: 2048))
    }

    /// Weekly course read from a timetable screenshot.
    struct Cours: Codable, Hashable {
        var jour: Int // 1 = Monday … 7 = Sunday
        var debut: String // "HH:MM"
        var fin: String
        var matiere: String
        var salle: String
    }

    static let consigneEdt = "Voici une capture de mon emploi du temps hebdomadaire. Liste chaque cours : jour (1 = lundi … 7 = dimanche), debut et fin au format HH:MM, matiere, salle (\"\" si absente)."

    static let schemaEdt: [String: Any] = {
        let chaine = ["type": "string"]
        let cours: [String: Any] = [
            "type": "object",
            "properties": ["jour": ["type": "integer"], "debut": chaine, "fin": chaine, "matiere": chaine, "salle": chaine],
            "required": ["jour", "debut", "fin", "matiere", "salle"],
            "additionalProperties": false,
        ]
        return ["type": "object", "properties": ["cours": ["type": "array", "items": cours]], "required": ["cours"], "additionalProperties": false]
    }()

    func emploiDuTemps(jpeg: Data) async throws -> [Cours]? {
        let contenu: [[String: Any]] = [
            ["type": "image", "source": ["type": "base64", "media_type": "image/jpeg", "data": jpeg.base64EncodedString()]],
            ["type": "text", "text": Claude.consigneEdt],
        ]
        return Claude.lireCours(try await envoyer(system: nil, contenu: contenu, schema: Claude.schemaEdt, max: 8192))
    }

    private func envoyer(system: String?, contenu: Any, schema: [String: Any], max: Int) async throws -> Data {
        var corps: [String: Any] = [
            "model": "claude-opus-5-5",
            "max_tokens": max,
            "fallbacks": "default",
            "output_config": ["effort": "low", "format": ["type": "json_schema", "schema": schema]],
            "messages": [["role": "user", "content": contenu]],
        ]
        if let system { corps["system"] = system }
        var req = URLRequest(url: URL(string: "https://api.anthropic.com/v1/messages")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 120
        req.setValue(apiKey, forHTTPHeaderField: "x-api-key")
        req.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        req.setValue("server-side-fallback-2026-07-01", forHTTPHeaderField: "anthropic-beta")
        req.setValue("application/json", forHTTPHeaderField: "content-type")
        req.httpBody = try JSONSerialization.data(withJSONObject: corps)
        let (data, rep) = try await session.data(for: req)
        let code = (rep as? HTTPURLResponse)?.statusCode ?? 0
        guard code == 200 else { throw AppError(message: "Claude \(code) : \(String(decoding: data, as: UTF8.self).prefix(200))") }
        return data
    }

    /// JSON answer of the model, nil on refusal / truncation.
    private static func json(_ reponse: Data) -> [String: Any]? {
        guard
            let obj = try? JSONSerialization.jsonObject(with: reponse) as? [String: Any],
            obj["stop_reason"] as? String == "end_turn",
            let blocs = obj["content"] as? [[String: Any]],
            let texte = blocs.first(where: { $0["type"] as? String == "text" })?["text"] as? String
        else { return nil }
        return try? JSONSerialization.jsonObject(with: Data(texte.utf8)) as? [String: Any]
    }

    /// Keeps only courses with a valid weekday and times, sorted by day then start.
    static func lireCours(_ reponse: Data) -> [Cours]? {
        guard let liste = json(reponse)?["cours"] as? [[String: Any]] else { return nil }
        return liste.compactMap { o -> Cours? in
            guard let jour = o["jour"] as? Int, (1...7).contains(jour),
                  let debut = heure(o["debut"] as? String), let fin = heure(o["fin"] as? String) else { return nil }
            return Cours(jour: jour, debut: debut, fin: fin,
                         matiere: String((o["matiere"] as? String ?? "").prefix(80)), salle: String((o["salle"] as? String ?? "").prefix(40)))
        }
        .sorted { ($0.jour, $0.debut) < ($1.jour, $1.debut) }
    }

    /// "8:30", "08h30" → "08:30"; nil if not a time.
    static func heure(_ s: String?) -> String? {
        guard let s = s?.trimmingCharacters(in: .whitespaces),
              let m = s.wholeMatch(of: #/(\d{1,2})[:h]([0-5]\d)/#), let h = Int(m.1), h < 24 else { return nil }
        return String(format: "%02d:%@", h, String(m.2))
    }

    /// Model output is untrusted: keep only known categories and well-formed dates. nil on refusal / truncation.
    static func lire(_ reponse: Data) -> Classement? {
        guard let json = json(reponse) else { return nil }
        return Classement(
            categorie: (json["categorie"] as? String).flatMap(Categorie.init(rawValue:)),
            echeance: dateValide(json["echeance"] as? String)
        )
    }

    static func dateValide(_ s: String?) -> String? {
        guard let s, s.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression) != nil else { return nil }
        return s
    }
}

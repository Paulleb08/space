package com.space.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Base64

/** Sorts a note into a category and finds its due date. Raw HTTP, same request as the Mac app. */
class Claude(private val cle: String) {
    data class Classement(val categorie: Categorie?, val echeance: String?)

    data class Cours(val jour: Int, val debut: String, val fin: String, val matiere: String, val salle: String)

    fun classer(texte: String): Classement? {
        val schema = objet(
            "categorie" to JSONObject().put("type", "string").put("enum", JSONArray(Categorie.entries.map { it.nom })),
            "echeance" to JSONObject().put("type", "string"),
        )
        return lire(envoyer(consigne(LocalDate.now().toString()), texte, schema, 2048))
    }

    /** Reads a timetable screenshot (JPEG) into weekly courses. */
    fun emploiDuTemps(jpeg: ByteArray): List<Cours>? {
        val chaine = JSONObject().put("type", "string")
        val cours = objet("jour" to JSONObject().put("type", "integer"), "debut" to chaine, "fin" to chaine, "matiere" to chaine, "salle" to chaine)
        val schema = objet("cours" to JSONObject().put("type", "array").put("items", cours))
        val contenu = JSONArray()
            .put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64")
                .put("media_type", "image/jpeg").put("data", Base64.getEncoder().encodeToString(jpeg))))
            .put(JSONObject().put("type", "text").put("text", CONSIGNE_EDT))
        return lireCours(envoyer(null, contenu, schema, 8192))
    }

    private fun envoyer(system: String?, contenu: Any, schema: JSONObject, max: Int): JSONObject {
        val corps = JSONObject()
            .put("model", "claude-opus-5-5")
            .put("max_tokens", max)
            .put("fallbacks", "default")
            .put("output_config", JSONObject().put("effort", "low")
                .put("format", JSONObject().put("type", "json_schema").put("schema", schema)))
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contenu)))
        system?.let { corps.put("system", it) }
        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", cle)
            .header("anthropic-version", "2023-06-01")
            .header("anthropic-beta", "server-side-fallback-2026-07-01")
            .post(corps.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return appel(req, "Claude")
    }

    companion object {
        fun consigne(aujourdhui: String) = """
            Tu ranges les notes personnelles d'un étudiant. Nous sommes le $aujourdhui.
            Catégories :
            - "Devoir" : devoir à rendre, exercice, évaluation / examen / contrôle à réviser, tout ce qui est scolaire.
            - "Courses" : liste de courses, achat, pense-bête du quotidien non professionnel (RDV médecin, appeler mamie...).
            - "Projet pro" : projet ou tâche liée au travail, stage, entreprise, client, carrière.
            - "Projet perso" : projet personnel (loisir, voyage, création, sport...).
            Donne aussi l'échéance au format AAAA-MM-JJ si la note en mentionne une (ex. "demain", "vendredi", "le 12"), sinon "".
        """.trimIndent()

        const val CONSIGNE_EDT = "Voici une capture de mon emploi du temps hebdomadaire. Liste chaque cours : jour (1 = lundi … 7 = dimanche), " +
            "debut et fin au format HH:MM, matiere, salle (\"\" si absente)."

        private fun objet(vararg p: Pair<String, JSONObject>) = JSONObject().put("type", "object")
            .put("properties", JSONObject().also { o -> p.forEach { o.put(it.first, it.second) } })
            .put("required", JSONArray(p.map { it.first }))
            .put("additionalProperties", false)

        /** JSON answer of the model, or null on refusal / truncation. */
        private fun json(rep: JSONObject): JSONObject? {
            if (rep.optString("stop_reason") != "end_turn") return null
            val blocs = rep.optJSONArray("content") ?: return null
            val texte = (0 until blocs.length()).map { blocs.getJSONObject(it) }
                .firstOrNull { it.optString("type") == "text" }?.optString("text") ?: return null
            return runCatching { JSONObject(texte) }.getOrNull()
        }

        /** Model output is untrusted: keep only known categories and well-formed dates. */
        fun lire(rep: JSONObject): Classement? = json(rep)?.let {
            Classement(Categorie.de(it.optString("categorie")), dateValide(it.optString("echeance")))
        }

        /** Keeps only courses with a valid weekday and times; sorted by day then start. */
        fun lireCours(rep: JSONObject): List<Cours>? {
            val a = json(rep)?.optJSONArray("cours") ?: return null
            return (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val debut = heure(o.optString("debut")) ?: return@mapNotNull null
                val fin = heure(o.optString("fin")) ?: return@mapNotNull null
                Cours(o.optInt("jour").takeIf { it in 1..7 } ?: return@mapNotNull null, debut, fin, o.optString("matiere").take(80), o.optString("salle").take(40))
            }.sortedWith(compareBy({ it.jour }, { it.debut }))
        }

        fun heure(s: String) = Regex("""^(\d{1,2})[:h]([0-5]\d)$""").find(s.trim())
            ?.let { "%02d:%s".format(it.groupValues[1].toInt(), it.groupValues[2]) }?.takeIf { it < "24:00" }

        fun dateValide(s: String?) = s?.takeIf { Regex("""^\d{4}-\d{2}-\d{2}$""").matches(it) }
    }
}

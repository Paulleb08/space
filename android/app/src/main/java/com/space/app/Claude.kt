package com.space.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Sorts a note into a category and finds its due date. Raw HTTP, same request as the Mac app. */
class Claude(private val cle: String) {
    data class Classement(val categorie: Categorie?, val echeance: String?)

    fun classer(texte: String): Classement? {
        val schema = JSONObject().put("type", "object")
            .put("properties", JSONObject()
                .put("categorie", JSONObject().put("type", "string").put("enum", JSONArray(Categorie.entries.map { it.nom })))
                .put("echeance", JSONObject().put("type", "string")))
            .put("required", JSONArray(listOf("categorie", "echeance")))
            .put("additionalProperties", false)
        val corps = JSONObject()
            .put("model", "claude-opus-5-5")
            .put("max_tokens", 2048)
            .put("fallbacks", "default")
            .put("output_config", JSONObject().put("effort", "low")
                .put("format", JSONObject().put("type", "json_schema").put("schema", schema)))
            .put("system", consigne(LocalDate.now().toString()))
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", texte)))
        val req = Request.Builder().url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", cle)
            .header("anthropic-version", "2023-06-01")
            .header("anthropic-beta", "server-side-fallback-2026-07-01")
            .post(corps.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return lire(appel(req, "Claude"))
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

        /** Model output is untrusted: keep only known categories and well-formed dates. null on refusal / truncation. */
        fun lire(rep: JSONObject): Classement? {
            if (rep.optString("stop_reason") != "end_turn") return null
            val blocs = rep.optJSONArray("content") ?: return null
            val texte = (0 until blocs.length()).map { blocs.getJSONObject(it) }
                .firstOrNull { it.optString("type") == "text" }?.optString("text") ?: return null
            val json = runCatching { JSONObject(texte) }.getOrNull() ?: return null
            return Classement(Categorie.de(json.optString("categorie")), dateValide(json.optString("echeance")))
        }

        fun dateValide(s: String?) = s?.takeIf { Regex("""^\d{4}-\d{2}-\d{2}$""").matches(it) }
    }
}

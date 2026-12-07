package com.space.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

val http = OkHttpClient()
private val JSON = "application/json".toMediaType()

/** Blocking HTTP call: run it off the main thread. */
fun appel(req: Request, nom: String): JSONObject = http.newCall(req).execute().use { rep ->
    val texte = rep.body?.string().orEmpty()
    if (!rep.isSuccessful) throw IOException("$nom ${rep.code} : ${texte.take(200)}")
    JSONObject(texte)
}

class Notion(private val token: String, private val base: String) {
    private fun req(chemin: String) = Request.Builder().url("https://api.notion.com/v1/$chemin")
        .header("Authorization", "Bearer $token").header("Notion-Version", "2022-06-28")

    fun lister(): List<Item> {
        val items = mutableListOf<Item>()
        var curseur: String? = null
        do {
            val corps = JSONObject()
                .put("filter", JSONObject().put("property", "Fait").put("checkbox", JSONObject().put("equals", false)))
                .put("sorts", JSONArray().put(JSONObject().put("property", "Echeance").put("direction", "ascending")))
            curseur?.let { corps.put("start_cursor", it) }
            val rep = appel(req("databases/$base/query").post(corps.toString().toRequestBody(JSON)).build(), "Notion")
            val pages = rep.getJSONArray("results")
            for (i in 0 until pages.length()) items += item(pages.getJSONObject(i))
            curseur = if (rep.optBoolean("has_more")) rep.optString("next_cursor") else null
        } while (curseur != null)
        return items
    }

    fun creer(props: JSONObject) {
        val corps = JSONObject().put("parent", JSONObject().put("database_id", base)).put("properties", props)
        appel(req("pages").post(corps.toString().toRequestBody(JSON)).build(), "Notion")
    }

    fun modifier(id: String, props: JSONObject) {
        val corps = JSONObject().put("properties", props)
        appel(req("pages/$id").patch(corps.toString().toRequestBody(JSON)).build(), "Notion")
    }

    companion object {
        fun item(page: JSONObject): Item {
            val p = page.getJSONObject("properties")
            val titre = p.optJSONObject("Nom")?.optJSONArray("title")
                ?.let { t -> (0 until t.length()).joinToString("") { t.getJSONObject(it).optString("plain_text") } }.orEmpty()
            val cat = p.optJSONObject("Categorie")?.optJSONObject("select")?.optString("name")
            val date = p.optJSONObject("Echeance")?.optJSONObject("date")?.optString("start")
            return Item(page.getString("id"), titre, Categorie.de(cat), date?.takeIf { it.isNotEmpty() })
        }

        /** Accepts a raw ID or a full Notion URL. */
        fun extraireID(s: String): String =
            s.trim().substringBefore('?').trimEnd('/').substringAfterLast('/').replace("-", "").takeLast(32)

        fun titre(t: String) = JSONObject().put("Nom", JSONObject()
            .put("title", JSONArray().put(JSONObject().put("text", JSONObject().put("content", t)))))

        fun categorie(c: Categorie?) = JSONObject().put("Categorie", JSONObject()
            .put("select", c?.let { JSONObject().put("name", it.nom) } ?: JSONObject.NULL))

        fun echeance(d: String?) = JSONObject().put("Echeance", JSONObject()
            .put("date", d?.let { JSONObject().put("start", it) } ?: JSONObject.NULL))

        fun fait() = JSONObject().put("Fait", JSONObject().put("checkbox", true))

        fun fusion(vararg o: JSONObject) = JSONObject().also { r -> o.forEach { x -> x.keys().forEach { r.put(it, x.get(it)) } } }
    }
}

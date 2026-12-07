package com.space.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Settings + offline cache. Private prefs (allowBackup=false keeps the keys on the phone). */
class Depot(context: Context) {
    private val prefs = context.getSharedPreferences("space", Context.MODE_PRIVATE)

    var notionToken: String
        get() = prefs.getString("notionToken", "").orEmpty()
        set(v) = prefs.edit().putString("notionToken", v.trim()).apply()
    var notionBase: String
        get() = prefs.getString("notionBase", "").orEmpty()
        set(v) = prefs.edit().putString("notionBase", Notion.extraireID(v)).apply()
    var claudeCle: String
        get() = prefs.getString("claudeCle", "").orEmpty()
        set(v) = prefs.edit().putString("claudeCle", v.trim()).apply()

    val configure get() = notionToken.isNotEmpty() && notionBase.isNotEmpty()
    private val notion get() = Notion(notionToken, notionBase)
    private val claude get() = claudeCle.takeIf { it.isNotEmpty() }?.let { Claude(it) }

    /** Blocking. Returns a warning (Claude failure) or null; Notion errors are thrown. */
    fun rafraichir(): String? {
        var items = notion.lister()
        var avertissement: String? = null
        val ia = claude
        // At most 5 notes per refresh: bounds the cost and the wait.
        if (ia != null) for (it in items.filter { it.categorie == null }.take(5)) {
            try {
                val c = ia.classer(it.titre) ?: continue
                val props = Notion.fusion(Notion.categorie(c.categorie), if (it.echeance == null && c.echeance != null) Notion.echeance(c.echeance) else JSONObject())
                notion.modifier(it.id, props)
            } catch (e: IOException) {
                avertissement = "Tri auto indisponible : ${e.message}"
                break
            }
        }
        if (ia != null) items = notion.lister()
        sauver(items)
        return avertissement
    }

    /** Blocking. Without a category, Claude sorts it (or it lands in "À trier"). */
    fun ajouter(texte: String, categorie: Categorie?, date: String?) {
        var cat = categorie
        var ech = date
        if (cat == null) claude?.runCatching { classer(texte) }?.getOrNull()?.let { cat = it.categorie; ech = ech ?: it.echeance }
        notion.creer(Notion.fusion(Notion.titre(texte), Notion.categorie(cat), Notion.echeance(ech)))
    }

    fun deplacer(item: Item, c: Categorie) = notion.modifier(item.id, Notion.categorie(c))
    fun terminer(item: Item) = notion.modifier(item.id, Notion.fait())

    fun cache(): List<Item> = runCatching {
        val a = JSONArray(prefs.getString("cache", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Item(it.getString("id"), it.getString("titre"), Categorie.de(it.optString("categorie")), it.optString("echeance").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    fun sauver(items: List<Item>) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("titre", it.titre).put("categorie", it.categorie?.nom ?: "").put("echeance", it.echeance ?: "")) }
        prefs.edit().putString("cache", a.toString()).apply()
    }
}

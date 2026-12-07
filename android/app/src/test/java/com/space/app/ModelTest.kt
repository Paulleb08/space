package com.space.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ModelTest {
    @Test fun pageNotion() {
        val page = JSONObject("""{"id":"abc","properties":{
            "Nom":{"title":[{"plain_text":"Rendre "},{"plain_text":"DM"}]},
            "Categorie":{"select":{"name":"Devoir"}},
            "Echeance":{"date":{"start":"2026-12-10T09:00:00.000+01:00"}}}}""")
        val i = Notion.item(page)
        assertEquals("Rendre DM", i.titre)
        assertEquals(Categorie.DEVOIR, i.categorie)
        assertEquals(LocalDate.of(2026, 12, 10), i.date)
        val inconnue = Notion.item(JSONObject("""{"id":"x","properties":{"Categorie":{"select":{"name":"Autre"}},"Echeance":{"date":null}}}"""))
        assertNull(inconnue.categorie)
        assertNull(inconnue.date)
    }

    @Test fun extraireID() {
        val id = "0123456789abcdef0123456789abcdef"
        assertEquals(id, Notion.extraireID("https://www.notion.so/moi/Space-$id?v=42"))
        assertEquals(id, Notion.extraireID("01234567-89ab-cdef-0123-456789abcdef"))
    }

    @Test fun reponseClaude() {
        fun rep(stop: String, texte: String) = JSONObject().put("stop_reason", stop)
            .put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", texte)))
        assertEquals(Claude.Classement(Categorie.COURSES, "2026-12-08"), Claude.lire(rep("end_turn", """{"categorie":"Courses","echeance":"2026-12-08"}""")))
        assertEquals(Claude.Classement(Categorie.PERSO, null), Claude.lire(rep("end_turn", """{"categorie":"Projet perso","echeance":"vendredi"}""")))
        assertNull(Claude.lire(rep("max_tokens", """{"categorie":"Courses""")))
    }

    @Test fun calendrierEtOnglets() {
        val dec = Calendrier.jours(YearMonth.of(2026, 12))
        assertEquals(35, dec.size)
        assertNull(dec[0]) // 1 Dec 2026 is a Tuesday
        assertEquals(28, Calendrier.jours(YearMonth.of(2027, 2)).size)
        val ex = Item.exemples()
        assertEquals(listOf("idée cadeau"), Onglet.TRIER.filtre(ex).map { it.titre })
        assertEquals(6, Onglet.AVENIR.filtre(ex).size)
        assertEquals("demain", Item.libelle(1, LocalDate.now()))
    }
}

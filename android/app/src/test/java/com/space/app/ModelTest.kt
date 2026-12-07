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

    @Test fun emploiDuTemps() {
        val texte = """{"cours":[{"jour":2,"debut":"14h00","fin":"16:00","matiere":"Maths","salle":""},
            {"jour":1,"debut":"8:30","fin":"10:30","matiere":"Anglais","salle":"A1"},
            {"jour":9,"debut":"08:00","fin":"09:00","matiere":"X","salle":""},
            {"jour":3,"debut":"midi","fin":"13:00","matiere":"Y","salle":""}]}"""
        val rep = JSONObject().put("stop_reason", "end_turn")
            .put("content", org.json.JSONArray().put(JSONObject().put("type", "text").put("text", texte)))
        val cours = Claude.lireCours(rep)!!
        assertEquals(listOf("Anglais", "Maths"), cours.map { it.matiere })
        assertEquals("08:30", cours[0].debut)
        assertEquals("14:00", cours[1].debut)
        assertNull(Claude.heure("25:00"))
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
        assertEquals(listOf("Lait, œufs, pâtes"), Onglet.JOUR.filtre(ex).map { it.titre })
    }
}

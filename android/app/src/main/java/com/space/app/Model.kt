package com.space.app

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class Categorie(val nom: String, val label: String) {
    DEVOIR("Devoir", "📚 Devoir"),
    COURSES("Courses", "🛒 Courses"),
    PRO("Projet pro", "💼 Pro"),
    PERSO("Projet perso", "🏡 Perso");

    companion object {
        fun de(nom: String?) = entries.firstOrNull { it.nom == nom }
    }
}

data class Item(val id: String, val titre: String, val categorie: Categorie?, val echeance: String?) {
    // Notion may add a time: only the day is used.
    val date: LocalDate? get() = echeance?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun joursRestants(aujourdhui: LocalDate = LocalDate.now()) = date?.let { ChronoUnit.DAYS.between(aujourdhui, it).toInt() }

    companion object {
        private val fr = Locale.FRENCH

        fun libelle(jours: Int, date: LocalDate) = when {
            jours < 0 -> "en retard (${-jours} j)"
            jours == 0 -> "aujourd'hui"
            jours == 1 -> "demain"
            jours <= 6 -> date.dayOfWeek.getDisplayName(TextStyle.FULL, fr)
            else -> date.format(DateTimeFormatter.ofPattern("d MMM", fr))
        }

        /** Sample notes for the demo launch (screenshots). */
        fun exemples(): List<Item> {
            fun j(n: Long) = LocalDate.now().plusDays(n).toString()
            return listOf(
                Item("1", "Maquette site client", Categorie.PRO, j(-1)),
                Item("2", "Lait, œufs, pâtes", Categorie.COURSES, j(0)),
                Item("3", "Rendre DM de physique", Categorie.DEVOIR, j(1)),
                Item("4", "Réviser partiel de maths", Categorie.DEVOIR, j(4)),
                Item("5", "Préparer voyage à Lisbonne", Categorie.PERSO, j(9)),
                Item("6", "Cadeau anniversaire Léa", Categorie.COURSES, j(12)),
                Item("7", "idée cadeau", null, null),
            )
        }

        fun coursExemples(): List<Claude.Cours> = (1..5).flatMap { j ->
            listOf(Claude.Cours(j, "08:30", "10:30", "Mathématiques", "B204"), Claude.Cours(j, "13:30", "15:30", if (j % 2 == 0) "Physique" else "Anglais", "A12"))
        }
    }
}

enum class Onglet(val titre: String) {
    JOUR("📅 Jour"), AVENIR("⏰ À venir"), DEVOIRS("📚 Devoirs"), COURSES("🛒 Courses"), PROJETS("🚀 Projets"), TRIER("📥 À trier");

    fun filtre(items: List<Item>, projet: Categorie = Categorie.PRO, jour: LocalDate = LocalDate.now()): List<Item> = when (this) {
        JOUR -> items.filter { it.date == jour }
        AVENIR -> items.filter { it.date != null }.sortedBy { it.date }
        DEVOIRS -> items.filter { it.categorie == Categorie.DEVOIR }
        COURSES -> items.filter { it.categorie == Categorie.COURSES }
        PROJETS -> items.filter { it.categorie == projet }
        TRIER -> items.filter { it.categorie == null }
    }
}

object Calendrier {
    /** Month cells, Monday first; null = padding, total is a multiple of 7. */
    fun jours(mois: YearMonth): List<LocalDate?> {
        val debut = mois.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value
        val cases = List<LocalDate?>(debut) { null } + (1..mois.lengthOfMonth()).map { mois.atDay(it) }
        return cases + List((7 - cases.size % 7) % 7) { null }
    }
}

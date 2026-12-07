package com.space.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.io.ByteArrayOutputStream
import java.io.IOException
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

// Poster-calendar palette (same as the Mac app).
data class Couleurs(val papier: Color, val encre: Color)
val Papier = Color(0xFFF3EEE3)
val Noir = Color(0xFF15140F)
val Rouge = Color(0xFFE84A2E)
val LocalCouleurs = staticCompositionLocalOf { Couleurs(Papier, Noir) }

fun couleur(c: Categorie?) = when (c) {
    Categorie.DEVOIR -> Rouge
    Categorie.COURSES -> Color(0xFF2E9E5B)
    Categorie.PRO -> Color(0xFF2F5BD3)
    Categorie.PERSO -> Color(0xFFF2C230)
    null -> Color(0xFFB5AFA3)
}

/** Background refresh every 30 min so the widget stays current with the app closed. */
fun planifier(context: Context) {
    val req = PeriodicWorkRequestBuilder<Rafraichissement>(30, TimeUnit.MINUTES)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("rafraichir", ExistingPeriodicWorkPolicy.KEEP, req)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val demo = intent.getBooleanExtra("demo", false) // adb: am start ... --ez demo true (screenshots)
        if (!demo) planifier(this)
        val depot = Depot(this)
        val depart = Onglet.entries.firstOrNull { it.name == intent.getStringExtra("onglet") } ?: Onglet.AVENIR
        setContent {
            val sombre = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (sombre) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalCouleurs provides if (sombre) Couleurs(Noir, Papier) else Couleurs(Papier, Noir)) {
                    Ecran(depot, demo, depart)
                }
            }
        }
    }
}

@Composable
fun T(s: String, taille: Int = 15, poids: FontWeight = FontWeight.Normal, couleur: Color = LocalCouleurs.current.encre, modifier: Modifier = Modifier, lignes: Int = Int.MAX_VALUE) =
    Text(s, modifier, color = couleur, fontSize = taille.sp, fontWeight = poids, maxLines = lignes, overflow = TextOverflow.Ellipsis)

/** Boxed button, inverted when active. */
@Composable
fun Case(texte: String, actif: Boolean = false, onClick: () -> Unit) {
    val c = LocalCouleurs.current
    Box(Modifier.border(2.dp, c.encre).background(if (actif) c.encre else c.papier).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp)) {
        T(texte, 13, FontWeight.Bold, if (actif) c.papier else c.encre)
    }
}

@Composable
fun Ecran(depot: Depot, demo: Boolean, depart: Onglet) {
    val ctx = LocalContext.current
    val c = LocalCouleurs.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(if (demo) Item.exemples() else depot.cache()) }
    var statut by remember { mutableStateOf("") }
    var occupe by remember { mutableStateOf(false) }
    var cours by remember { mutableStateOf(if (demo) Item.coursExemples() else depot.edt()) }
    var onglet by remember { mutableStateOf(depart) }
    var jourVu by remember { mutableStateOf(LocalDate.now()) }
    var projet by remember { mutableStateOf(Categorie.PRO) }
    var mois by remember { mutableStateOf(YearMonth.now()) }
    var jour by remember { mutableStateOf<LocalDate?>(null) }
    var reglages by remember { mutableStateOf(!demo && !depot.configure && depot.cache().isEmpty()) }

    // One network action at a time, then a refresh of the list, the cache and the widget.
    fun lancer(action: () -> Unit = {}, ok: () -> Unit = {}) {
        if (occupe || demo) return
        occupe = true
        statut = "Synchronisation…"
        scope.launch {
            try {
                val avert = withContext(Dispatchers.IO) { action(); depot.rafraichir() }
                items = depot.cache()
                cours = depot.edt()
                statut = avert ?: ""
                ok()
                SpaceWidget().updateAll(ctx)
            } catch (e: Exception) {
                statut = "Erreur : ${e.message}"
            } finally {
                occupe = false
            }
        }
    }
    LaunchedEffect(Unit) { lancer() }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) lancer({ depot.importerEdt(jpeg(ctx, uri)) }) { onglet = Onglet.JOUR }
    }

    val urgents = items.count { (it.joursRestants() ?: 99) <= 1 }
    val liste = when {
        onglet == Onglet.AVENIR && jour != null -> items.filter { it.date == jour }
        else -> onglet.filtre(items, projet, jourVu)
    }

    LazyColumn(Modifier.fillMaxSize().background(c.papier).systemBarsPadding().imePadding().padding(horizontal = 16.dp)) {
        item {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T("🪐 S P A C E", 14, FontWeight.Black)
                Spacer(Modifier.weight(1f))
                Case("↻") { lancer() }
                Spacer(Modifier.width(6.dp))
                Case("⚙") { reglages = true }
            }
            Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(4.dp).background(c.encre))
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(mois.month.getDisplayName(JTextStyle.FULL_STANDALONE, Locale.FRENCH).uppercase(), 40, FontWeight.Black, modifier = Modifier.weight(1f), lignes = 1)
                Case("←") { mois = mois.minusMonths(1) }
                Spacer(Modifier.width(6.dp))
                Case("→") { mois = mois.plusMonths(1) }
            }
            T("${mois.year}", 22, FontWeight.Black, Rouge)
            T("${items.size} notes · $urgents urgentes" + if (depot.configure || demo) "" else " · sur ce téléphone", 12, modifier = Modifier.padding(top = 4.dp))
            if (statut.isNotEmpty()) T(statut, 12, couleur = Rouge)
            Spacer(Modifier.height(12.dp))
            Ajout(occupe) { texte, cat, date, ok -> lancer({ depot.ajouter(texte, cat, date) }, ok) }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Onglet.entries.forEach { o -> Case(o.titre, o == onglet) { onglet = o; jour = null } }
            }
            if (onglet == Onglet.PROJETS) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Categorie.PRO, Categorie.PERSO).forEach { p -> Case(p.label, p == projet) { projet = p } }
            }
            if (onglet == Onglet.AVENIR) {
                Spacer(Modifier.height(12.dp))
                Grille(mois, items, jour) { jour = it }
            }
            if (onglet == Onglet.JOUR) {
                Spacer(Modifier.height(12.dp))
                Journee(jourVu, cours.filter { it.jour == jourVu.dayOfWeek.value }, { jourVu = jourVu.plusDays(it) }) {
                    photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            T(if (onglet == Onglet.JOUR) "À FAIRE CE JOUR" else jour?.let { "DÉFINITIONS — ${it.format(DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH))}" } ?: "DÉFINITIONS",
                16, FontWeight.Black, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            if (liste.isEmpty()) T("Rien ici ✨", 14, couleur = c.encre.copy(alpha = .5f))
        }
        items(liste, key = { it.id }) { item ->
            Ligne(item, occupe, { lancer({ depot.terminer(item) }) }) { cat -> lancer({ depot.deplacer(item, cat) }) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (reglages) Reglages(depot, { reglages = false }) { reglages = false; lancer() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Ajout(occupe: Boolean, envoyer: (String, Categorie?, String?, () -> Unit) -> Unit) {
    val c = LocalCouleurs.current
    var texte by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<Categorie?>(null) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var menu by remember { mutableStateOf(false) }
    var calendrier by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            texte, { texte = it }, singleLine = true,
            textStyle = TextStyle(color = c.encre, fontSize = 16.sp),
            cursorBrush = SolidColor(c.encre),
            modifier = Modifier.weight(1f).border(2.dp, c.encre).padding(10.dp),
            decorationBox = { champ -> Box { if (texte.isEmpty()) T("Nouvelle note…", 16, couleur = c.encre.copy(alpha = .4f)); champ() } },
        )
        // Text is cleared only once Notion accepted it.
        Box(Modifier.background(c.encre).clickable(enabled = texte.isNotBlank() && !occupe) {
            envoyer(texte.trim(), cat, date?.toString()) { texte = ""; cat = null; date = null }
        }.padding(12.dp)) { T("AJOUTER", 13, FontWeight.Black, c.papier) }
    }
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            Case(cat?.label ?: "✨ Auto") { menu = true }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("✨ Auto") }, { cat = null; menu = false })
                Categorie.entries.forEach { k -> DropdownMenuItem({ Text(k.label) }, { cat = k; menu = false }) }
            }
        }
        Case(date?.let { "📅 " + it.format(DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)) } ?: "📅 Échéance") { calendrier = true }
        if (date != null) Case("✕") { date = null }
    }
    if (calendrier) {
        val etat = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { calendrier = false },
            confirmButton = {
                TextButton({
                    date = etat.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    calendrier = false
                }) { Text("OK") }
            },
        ) { DatePicker(etat) }
    }
}

/** Crossword-style month: black empty cells, colored days with notes, ×N when several. */
@Composable
fun Grille(mois: YearMonth, items: List<Item>, choisi: LocalDate?, choisir: (LocalDate?) -> Unit) {
    val c = LocalCouleurs.current
    val parJour = items.filter { it.date != null }.groupBy { it.date!! }
    val auj = LocalDate.now()
    Column(Modifier.fillMaxWidth().border(2.dp, c.encre)) {
        Row {
            listOf("L", "M", "M", "J", "V", "S", "D").forEach {
                Box(Modifier.weight(1f).background(c.encre).padding(vertical = 4.dp), contentAlignment = Alignment.Center) { T(it, 11, FontWeight.Black, c.papier) }
            }
        }
        Calendrier.jours(mois).chunked(7).forEach { semaine ->
            Row {
                semaine.forEach { d ->
                    val notes = d?.let { parJour[it] }.orEmpty()
                    val fond = when { d == null -> Noir; notes.isNotEmpty() -> couleur(notes.first().categorie); else -> c.papier }
                    val bord = when { d == choisi && d != null -> 3.dp; d == auj -> 3.dp; else -> 0.5.dp }
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).background(fond)
                            .border(bord, if (d == choisi && d != null) Rouge else c.encre)
                            .clickable(enabled = d != null) { choisir(if (d == choisi) null else d) }
                            .padding(3.dp),
                    ) {
                        if (d != null) {
                            T("${d.dayOfMonth}", 11, FontWeight.Bold, if (notes.isEmpty()) c.encre else Noir)
                            if (notes.size > 1) T("×${notes.size}", 10, FontWeight.Black, Noir, Modifier.align(Alignment.BottomEnd))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CaseJour(item: Item, taille: Int = 34) {
    val c = LocalCouleurs.current
    Box(Modifier.size(taille.dp).background(couleur(item.categorie)).border(2.dp, c.encre), contentAlignment = Alignment.Center) {
        T(item.date?.dayOfMonth?.toString() ?: "—", 13, FontWeight.Black, Noir)
    }
}

@Composable
fun Ligne(item: Item, occupe: Boolean, terminer: () -> Unit, deplacer: (Categorie) -> Unit) {
    val c = LocalCouleurs.current
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).border(2.dp, c.encre).clickable(enabled = !occupe, onClick = terminer))
            Spacer(Modifier.width(10.dp))
            CaseJour(item)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T(item.titre, 15, FontWeight.Medium, lignes = 2)
                val j = item.joursRestants()
                if (j != null && item.date != null) T(Item.libelle(j, item.date!!), 12, couleur = if (j <= 1) Rouge else c.encre.copy(alpha = .6f))
            }
            Box {
                Case(item.categorie?.label ?: "📥 À trier") { if (!occupe) menu = true }
                DropdownMenu(menu, { menu = false }) {
                    Categorie.entries.forEach { k -> DropdownMenuItem({ Text(k.label) }, { menu = false; deplacer(k) }) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.encre.copy(alpha = .2f)))
    }
}

@Composable
fun Reglages(depot: Depot, fermer: () -> Unit, enregistre: () -> Unit) {
    var token by remember { mutableStateOf(depot.notionToken) }
    var base by remember { mutableStateOf(depot.notionBase) }
    var cle by remember { mutableStateOf(depot.claudeCle) }
    AlertDialog(
        onDismissRequest = fermer,
        title = { Text("Réglages") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(token, { token = it }, label = { Text("Token Notion (ntn_…)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(base, { base = it }, label = { Text("Base Notion (lien ou ID)") }, singleLine = true)
                OutlinedTextField(cle, { cle = it }, label = { Text("Clé Claude (facultatif)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Text("Sans Notion, les notes restent sur cet appareil. Avec le même Notion sur le Mac et le téléphone, elles sont partagées.", fontSize = 12.sp)
                Text("Sans clé Claude, choisis toi-même la catégorie (la clé sert aussi à lire ton emploi du temps).", fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton({ depot.notionToken = token; depot.notionBase = base; depot.claudeCle = cle; enregistre() }) { Text("Enregistrer") } },
        dismissButton = { TextButton(fermer) { Text("Annuler") } },
    )
}

/** Day view: courses hour by hour, then the import button. */
@Composable
fun Journee(jour: LocalDate, cours: List<Claude.Cours>, decaler: (Long) -> Unit, importer: () -> Unit) {
    val c = LocalCouleurs.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Case("←") { decaler(-1) }
        T(jour.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)).uppercase(), 16, FontWeight.Black,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp), lignes = 1)
        Case("→") { decaler(1) }
    }
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().border(2.dp, c.encre)) {
        if (cours.isEmpty()) T("PAS DE COURS", 13, FontWeight.Bold, c.encre.copy(alpha = .5f), Modifier.padding(10.dp))
        cours.forEachIndexed { i, k ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.encre))
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column(Modifier.width(64.dp).fillMaxHeight().background(c.encre).padding(6.dp)) {
                    T(k.debut, 13, FontWeight.Black, c.papier)
                    T(k.fin, 11, couleur = c.papier.copy(alpha = .7f))
                }
                Column(Modifier.padding(8.dp)) {
                    T(k.matiere, 15, FontWeight.Bold)
                    if (k.salle.isNotEmpty()) T(k.salle, 12, couleur = c.encre.copy(alpha = .6f))
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Case("📷 Importer une capture de mon emploi du temps", onClick = importer)
}

/** Screenshot → JPEG under 2048 px: keeps the upload small and readable for the model. */
fun jpeg(ctx: Context, uri: Uri): ByteArray {
    val image = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: throw IOException("Image illisible")
    val r = minOf(1f, 2048f / maxOf(image.width, image.height))
    val petite = Bitmap.createScaledBitmap(image, (image.width * r).toInt().coerceAtLeast(1), (image.height * r).toInt().coerceAtLeast(1), true)
    return ByteArrayOutputStream().also { petite.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

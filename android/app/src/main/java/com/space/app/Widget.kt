package com.space.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import androidx.glance.color.ColorProvider as JourNuit

class SpaceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val items = Onglet.AVENIR.filtre(Depot(context).cache())
        provideContent { Contenu(items) }
    }
}

@Composable
private fun Contenu(items: List<Item>) {
    val papier = JourNuit(day = Papier, night = Noir)
    val encre = JourNuit(day = Noir, night = Papier)
    val auj = LocalDate.now()
    val n = maxOf(1, ((LocalSize.current.height.value - 44) / 26).toInt())
    Column(GlanceModifier.fillMaxSize().background(papier).padding(12.dp).clickable(actionStartActivity<MainActivity>())) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(auj.month.getDisplayName(JTextStyle.SHORT_STANDALONE, Locale.FRENCH).uppercase(), style = TextStyle(color = encre, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Text(" ${auj.dayOfMonth}", style = TextStyle(color = ColorProvider(Rouge), fontSize = 15.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.defaultWeight())
            Text("🪐")
        }
        if (items.isEmpty()) Text("Rien à venir ✨", style = TextStyle(color = encre, fontSize = 13.sp))
        items.take(n).forEach { item ->
            val j = item.joursRestants() ?: 0
            Row(GlanceModifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(20.dp).background(couleur(item.categorie)), contentAlignment = Alignment.Center) {
                    Text("${item.date?.dayOfMonth ?: ""}", style = TextStyle(color = ColorProvider(Noir), fontSize = 10.sp, fontWeight = FontWeight.Bold))
                }
                Spacer(GlanceModifier.width(8.dp))
                Text(item.titre, GlanceModifier.defaultWeight(), style = TextStyle(color = encre, fontSize = 13.sp), maxLines = 1)
                Text(if (j < 0) "J+${-j}" else "J-$j", style = TextStyle(color = if (j <= 1) ColorProvider(Rouge) else encre, fontSize = 12.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

class SpaceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpaceWidget()
}

class Rafraichissement(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val depot = Depot(applicationContext)
        if (!depot.configure) return Result.success()
        return try {
            withContext(Dispatchers.IO) { depot.rafraichir() }
            SpaceWidget().updateAll(applicationContext)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

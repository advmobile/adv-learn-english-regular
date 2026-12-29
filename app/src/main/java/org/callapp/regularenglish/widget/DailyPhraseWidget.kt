package org.callapp.regularenglish.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
// Intent overload lives in glance-appwidget, not glance core: the core
// androidx.glance.action.actionStartActivity only takes ComponentName/Class.
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import org.callapp.regularenglish.MainActivity
import org.callapp.regularenglish.config.AppConfig
import org.callapp.regularenglish.data.local.AppDatabase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Home-screen widget: today's English phrase + streak/mission.
 *
 * Data comes only from the already-synced local Room database (no network,
 * no runtime permission). The phrase is a review-due phrase when the queue
 * has one, otherwise a deterministic date-seeded pick from synced phrases,
 * so it changes daily and stays stable within the day. Tapping opens the
 * app on the relevant screen via MainActivity extras.
 */
class DailyPhraseWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { loadData(context) }
        provideContent { WidgetContent(context, data) }
    }

    private data class WidgetData(
        val phraseId: Long = 0L,
        val phrase: String = "",
        val translation: String = "",
        val streak: Int = 0,
        val gamesToday: Int = 0,
        val reviewsToday: Int = 0
    )

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun database(): AppDatabase
    }

    private fun loadData(context: Context): WidgetData {
        return try {
            val db = EntryPointAccessors.fromApplication(
                context.applicationContext, WidgetEntryPoint::class.java
            ).database()
            val language = db.languageSettingsDao().get()?.language
                ?: "vi"
            val phrases = db.vocabularyDao().getAll(language).filter { it.word.isNotBlank() }
            val dueIds = db.phraseProgressDao().getAll()
                .filter { it.grade == "REVIEW" }
                .map { it.phraseId }
                .toSet()
            // Prefer phrases short enough to read at a glance.
            val short = phrases.filter { it.word.length <= 90 }
            val pool = (short.ifEmpty { phrases })
                .let { all ->
                    val due = all.filter { it.id in dueIds }
                    due.ifEmpty { all }
                }
                .sortedBy { it.id }
            val today = LocalDate.now()
            val picked = if (pool.isEmpty()) null else {
                val seed = today.toEpochDay()
                pool[((seed % pool.size) + pool.size).toInt() % pool.size]
            }
            val days = db.studyDayDao().getAll()
            val daySet = days.map { it.day }.toSet()
            var cursor = today
            if (!daySet.contains(cursor.toString())) cursor = cursor.minusDays(1)
            var streak = 0
            while (daySet.contains(cursor.toString())) {
                streak++
                cursor = cursor.minusDays(1)
            }
            val todayRow = days.firstOrNull { it.day == today.toString() }
            WidgetData(
                phraseId = picked?.id ?: 0L,
                phrase = picked?.word.orEmpty(),
                translation = picked?.meaning.orEmpty(),
                streak = streak,
                gamesToday = 0,
                reviewsToday = 0
            )
        } catch (e: Exception) {
            // Never crash the launcher host: fall back to the empty state.
            WidgetData()
        }
    }

    @Composable
    private fun WidgetContent(context: Context, data: WidgetData) {
        val ink = ColorProvider(Color(0xFF1F2430))
        val primary = ColorProvider(Color(0xFF6D28D9))
        val muted = ColorProvider(Color(0xFF6B7280))
        Box(
            GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(Color(0xFFEDE9FE)))
                .cornerRadius(24.dp)
                .padding(16.dp)
        ) {
            Column(GlanceModifier.fillMaxSize()) {
                Row(
                    GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "🎓 Listen English",
                        style = TextStyle(
                            color = primary, fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = GlanceModifier.defaultWeight()
                            .clickable(actionStartActivity(homeIntent(context)))
                    )
                    Box(
                        GlanceModifier
                            .background(ColorProvider(Color.White))
                            .cornerRadius(50.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .clickable(actionStartActivity(homeIntent(context)))
                    ) {
                        Text(
                            "🔥 ${data.streak}",
                            style = TextStyle(
                                color = ink, fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
                if (data.phrase.isBlank()) {
                    Text(
                        "Open the app to download lessons",
                        style = TextStyle(
                            color = ink, fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 2,
                        modifier = GlanceModifier.fillMaxWidth()
                            .clickable(actionStartActivity(homeIntent(context)))
                    )
                    Spacer(GlanceModifier.height(4.dp))
                    Text(
                        "Your daily English phrase will appear here.",
                        style = TextStyle(color = muted, fontSize = 13.sp),
                        maxLines = 2
                    )
                } else {
                    Text(
                        data.phrase,
                        style = TextStyle(
                            color = ink, fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 3,
                        modifier = GlanceModifier.fillMaxWidth()
                            .clickable(
                                actionStartActivity(
                                    speakingIntent(context, data.phraseId, speak = false)
                                )
                            )
                    )
                    if (data.translation.isNotBlank()) {
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            data.translation,
                            style = TextStyle(color = muted, fontSize = 13.sp),
                            maxLines = 2,
                            modifier = GlanceModifier.fillMaxWidth()
                                .clickable(
                                    actionStartActivity(
                                        speakingIntent(context, data.phraseId, speak = false)
                                    )
                                )
                        )
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(
                    GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        missionLine(data),
                        style = TextStyle(color = muted, fontSize = 12.sp),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                            .clickable(actionStartActivity(homeIntent(context)))
                    )
                    Spacer(GlanceModifier.width(8.dp))
                    Box(
                        GlanceModifier
                            .background(primary)
                            .cornerRadius(50.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .clickable(
                                actionStartActivity(
                                    speakingIntent(context, data.phraseId, speak = true)
                                )
                            )
                    ) {
                        Text(
                            "🔊 Listen",
                            style = TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }

    private fun missionLine(data: WidgetData): String =
        if (data.streak > 0) "🔥 ${data.streak}-day streak — keep it going" else "🎯 Start today's practice"

    private fun homeIntent(context: Context): Intent =
        baseIntent(context, "home", 0L, speak = false)

    private fun speakingIntent(context: Context, phraseId: Long, speak: Boolean): Intent =
        baseIntent(context, "speaking", phraseId, speak)

    private fun baseIntent(
        context: Context,
        target: String,
        phraseId: Long,
        speak: Boolean
    ): Intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        // Unique data URI: PendingIntent equality ignores extras, so each
        // tap zone needs its own identity.
        data = Uri.parse("listenenglish://widget/$target/$phraseId/$speak")
        putExtra(MainActivity.EXTRA_WIDGET_TARGET, target)
        putExtra(MainActivity.EXTRA_WIDGET_PHRASE_ID, phraseId)
        putExtra(MainActivity.EXTRA_WIDGET_SPEAK, speak)
    }
}

class DailyPhraseWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DailyPhraseWidget()
}

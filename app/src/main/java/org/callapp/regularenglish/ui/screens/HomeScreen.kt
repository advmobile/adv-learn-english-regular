package org.callapp.regularenglish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.callapp.regularenglish.data.repository.LearningProgressRepository
import org.callapp.regularenglish.domain.repository.ContentRepository
import org.callapp.regularenglish.data.repository.LearningAnalyticsRepository
import androidx.compose.ui.res.stringResource
import org.callapp.regularenglish.R
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.glance.appwidget.GlanceAppWidgetManager
import org.callapp.regularenglish.widget.DailyPhraseWidget
import org.callapp.regularenglish.widget.DailyPhraseWidgetReceiver
import java.util.Calendar

/**
 * Stitch Home for ADV / English Skills Collection (2026-12-28), mirroring
 * the FPMI Home: greeting + avatar, slim stats pill strip (real streak /
 * XP / mastered), today's-goal lavender→rose gradient card (real study
 * minutes), Continue card with real lesson progress, Quick practice 2x2
 * pastel tiles (Sentence Builder / Sentence Quest / Practice / Review),
 * Regular path pastel topic cards. Routes and callbacks unchanged.
 */
@Composable
fun HomeScreen(repository: ContentRepository, progressRepository: LearningProgressRepository, analyticsRepository: LearningAnalyticsRepository, onOpenLesson: (String) -> Unit, onOpenProfile: () -> Unit, onOpenTopics: (String) -> Unit, onPractice: () -> Unit, onReview: () -> Unit, onBackToCatalog: (() -> Unit)? = null, onOpenSentenceGame: (() -> Unit)? = null, onOpenSentenceQuest: (() -> Unit)? = null, onOpenDecks: (() -> Unit)? = null, onOpenSpeaking: (() -> Unit)? = null) {
    val progress by progressRepository.observeAll().collectAsState(initial = emptyList())
    val topics by repository.observeTopics().collectAsState(initial = emptyList())
    val lessons by repository.observeAllLessons().collectAsState(initial = emptyList())
    val completed = progress.count { it.isCompleted }
    val current = progress.filter { !it.isCompleted }.maxByOrNull { it.lastStudiedAt }?.let { row -> lessons.firstOrNull { it.id == row.lessonId } } ?: lessons.firstOrNull()
    val analytics by analyticsRepository.observe().collectAsState(initial = org.callapp.regularenglish.data.repository.LearningAnalytics(0, 0, 0, 0, 10))
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    AppPage(showBanner = false) { padding ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(greeting, color = MutedInk, fontSize = 13.sp)
                            Text("Regular English", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                        }
                        onBackToCatalog?.let { back ->
                            StitchBackButton("Apps", Modifier.padding(end = 8.dp)) { back() }
                        }
                        Surface(onClick = onOpenProfile, shape = androidx.compose.foundation.shape.CircleShape, color = PastelLavender, modifier = Modifier.size(46.dp)) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ProfileGlyph(Primary) }
                        }
                    }
                }
                item { StatsStrip(analytics.streak, analytics.totalXp, analytics.masteredWords) }
                item {
                    // Today's goal: real study minutes against the daily goal.
                    val goal = analytics.dailyGoalMinutes.coerceAtLeast(1)
                    val goalFraction = analytics.todayMinutes.toFloat() / goal
                    Box(
                        Modifier.fillMaxWidth()
                            .background(Brush.linearGradient(listOf(PastelLavender, PastelRose)), AppCardShape)
                            .padding(18.dp)
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.daily_goal), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                                StitchPill("${analytics.todayMinutes}/$goal min", content = Primary)
                            }
                            Text(
                                if (analytics.todayMinutes >= goal) "You have completed today's goal!"
                                else "${goal - analytics.todayMinutes} minutes left to reach your goal",
                                color = MutedInk, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp)
                            )
                            StitchProgress(goalFraction)
                        }
                    }
                }
                current?.let { lesson ->
                    item {
                        val fraction = if (lessons.isEmpty()) 0f else completed.toFloat() / lessons.size
                        WhiteCard(Modifier.fillMaxWidth().roundClick { onOpenLesson(lesson.id) }) {
                            Column(Modifier.padding(18.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(Modifier.size(48.dp), shape = ControlShape, color = PastelSky) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("🎧", fontSize = 22.sp) }
                                    }
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            StitchPill(stringResource(R.string.continue_learning), PastelSky, Primary)
                                            if (lessons.isNotEmpty()) Text("  ${lessons.size - completed} lessons left", color = MutedInk, fontSize = 11.sp)
                                        }
                                        Text(lesson.title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 2)
                                        if (lesson.description.isNotBlank()) Text(lesson.description, color = MutedInk, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp), maxLines = 2)
                                    }
                                }
                                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        StitchProgress(fraction, track = PastelLavender)
                                        Text("${(fraction * 100).toInt()}% completed", color = MutedInk, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                                    }
                                    Button(onClick = { onOpenLesson(lesson.id) }, shape = PillShape, colors = ButtonDefaults.buttonColors(containerColor = Primary), modifier = Modifier.padding(start = 14.dp)) {
                                        Text(stringResource(R.string.continue_learning), fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }
                    }
                }
                if (analytics.totalXp > 0) item { WidgetSuggestionCard() }
                item { Text("Quick practice", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp) }
                item {
                    // Builder/Quest are optional per clone; Practice/Review
                    // always fill the 2x2, Topics/Profile backfill if a
                    // game callback is absent.
                    val tiles = buildList {
                        onOpenSentenceGame?.let { add(Tile("🧩", "Sentence Builder", "Arrange the words", PastelLavender, it)) }
                        onOpenSpeaking?.let { add(Tile("🎤", "Speaking", "Say it out loud", PastelMint, it)) }
                        onOpenDecks?.let { add(Tile("🗂️", "My Decks", "Your own cards", PastelPeach, it)) }
                        onOpenSentenceQuest?.let { add(Tile("🏃", "Sentence Quest", "Run, jump and build", PastelRose, it)) }
                        add(Tile("◉", stringResource(R.string.practice), "Daily mixed practice", PastelMint, onPractice))
                        add(Tile("↻", stringResource(R.string.review), "Flashcards due", PastelPeach, onReview))
                        add(Tile("📚", stringResource(R.string.basic_path), stringResource(R.string.choose_listening_topic), PastelSky) { onOpenTopics("all") })
                        add(Tile("★", stringResource(R.string.profile), stringResource(R.string.profile_achievements), PastelButter, onOpenProfile))
                    }.take(4)
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        tiles.chunked(2).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                row.forEach { tile -> QuickTile(Modifier.weight(1f), tile.icon, tile.title, tile.subtitle, tile.tint, tile.onClick) }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                item { InlineAdBanner() }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.basic_path), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                            Text(stringResource(R.string.choose_listening_topic), color = MutedInk, fontSize = 13.sp)
                        }
                        Text("${stringResource(R.string.all)} ›", color = Primary, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { onOpenTopics("all") })
                    }
                }
                items(topics.chunked(2)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { topic ->
                            val tint = Pastels[(topics.indexOf(topic).coerceAtLeast(0)) % Pastels.size]
                            Surface(onClick = { onOpenTopics(topic.id) }, modifier = Modifier.weight(1f).heightIn(min = 132.dp), shape = AppCardShape, color = tint) {
                                Column(Modifier.padding(16.dp)) {
                                    Surface(shape = ControlShape, color = SurfaceWhite, modifier = Modifier.size(38.dp)) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(topic.icon.ifBlank { "🎧" }, fontSize = 18.sp) }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(topic.title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp, maxLines = 2)
                                    topic.description.takeIf { it.isNotBlank() && it != topic.title }?.let {
                                        Text(it, color = MutedInk, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2)
                                    }
                                    Text(stringResource(R.string.view_lessons), color = Primary, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter)) { FloatingBottomDock("home", onHome = {}, onLearn = { onOpenTopics("all") }, onPractice = onPractice, onReview = onReview, onProfile = onOpenProfile) }
        }
    }
}

private data class Tile(val icon: String, val title: String, val subtitle: String, val tint: Color, val onClick: () -> Unit)

@Composable
private fun StatsStrip(streak: Int, totalXp: Int, masteredWords: Int) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = PillShape, color = SurfaceWhite, shadowElevation = 3.dp) {
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            StatCell(Modifier.weight(1f), "🔥", "$streak ${stringResource(R.string.days)}", Color(0xFFEA580C))
            StatDivider()
            StatCell(Modifier.weight(1f), "⚡", "$totalXp XP", Primary)
            StatDivider()
            StatCell(Modifier.weight(1f), "✓", "$masteredWords ${stringResource(R.string.mastered_words)}", Success)
        }
    }
}

@Composable
private fun StatCell(modifier: Modifier, icon: String, text: String, color: Color) {
    Row(modifier, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 14.sp, color = color, fontWeight = FontWeight.ExtraBold)
        Text(" $text", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun StatDivider() {
    Box(Modifier.width(1.dp).height(20.dp).background(PastelLavender))
}

/**
 * One-time gentle suggestion to pin the daily-phrase widget (flagship
 * PR #23, adapted for ADV Regular). Shows only after the user has studied
 * (totalXp > 0, checked by caller), until dismissed (SharedPreferences
 * flag) or a widget is already placed, and only where pin requests are
 * supported. Dismiss hides it forever; the Profile "Add widget" card
 * remains available either way.
 */
@Composable
private fun WidgetSuggestionCard() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("widget_suggestion", Context.MODE_PRIVATE)
    }
    var dismissed by remember { mutableStateOf(prefs.getBoolean("dismissed", false)) }
    var widgetPlaced by remember { mutableStateOf(true) }
    val pinSupported = remember {
        runCatching { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }
            .getOrDefault(false)
    }
    LaunchedEffect(Unit) {
        widgetPlaced = runCatching {
            GlanceAppWidgetManager(context)
                .getGlanceIds(DailyPhraseWidget::class.java).isNotEmpty()
        }.getOrDefault(true)
    }
    if (dismissed || widgetPlaced || !pinSupported) return
    Surface(modifier = Modifier.fillMaxWidth(), shape = AppCardShape, color = PastelLavender) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 16.dp, end = 8.dp)) {
            Surface(shape = ControlShape, color = SurfaceWhite, modifier = Modifier.padding(top = 8.dp).size(44.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("📱", fontSize = 20.sp) }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 8.dp)) {
                Text(stringResource(R.string.widget_suggest_title), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(stringResource(R.string.widget_suggest_subtitle), color = MutedInk, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
                Button(
                    onClick = {
                        runCatching {
                            AppWidgetManager.getInstance(context).requestPinAppWidget(
                                ComponentName(context, DailyPhraseWidgetReceiver::class.java),
                                null, null
                            )
                        }
                    },
                    shape = PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Primary),
                    modifier = Modifier.padding(top = 10.dp).heightIn(min = 48.dp)
                ) {
                    Text(stringResource(R.string.widget_add_button), fontWeight = FontWeight.ExtraBold)
                }
            }
            Surface(
                onClick = {
                    prefs.edit().putBoolean("dismissed", true).apply()
                    dismissed = true
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                color = Color.Transparent,
                modifier = Modifier.size(48.dp)
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("✕", color = MutedInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

package org.callapp.regularenglish.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.callapp.regularenglish.config.AppConfig
import org.callapp.regularenglish.domain.model.Vocabulary
import org.callapp.regularenglish.domain.repository.ContentRepository
import org.callapp.regularenglish.game.GameSoundPlayer
import org.callapp.regularenglish.game.QuestControls
import org.callapp.regularenglish.game.QuestDifficulty
import org.callapp.regularenglish.game.QuestSentence
import org.callapp.regularenglish.game.QuestSession
import org.callapp.regularenglish.game.SentenceQuestGame

private enum class QuestPhase { MENU, PLAYING, LEVEL_DONE, SUMMARY }

private data class QuestBand(val difficulty: QuestDifficulty, val label: String, val emoji: String, val blurb: String, val range: IntRange)

private val QUEST_BANDS = listOf(
    QuestBand(QuestDifficulty.EASY, "Easy", "🌱", "Short sentences · trick words · a mushroom & a turtle", 3..5),
    QuestBand(QuestDifficulty.NORMAL, "Normal", "🚀", "Words float · trick words · slimes, mushrooms & turtles", 6..8),
    QuestBand(QuestDifficulty.HARD, "Hard", "🔥", "Long sentences · words drift · trick words & monsters everywhere", 9..14)
)

private fun List<Vocabulary>.toQuestSentences(): List<QuestSentence> =
    map { QuestSentence(it.word.trim(), it.meaning.trim()) }
        .filter { row ->
            val n = row.text.split(Regex("\\s+")).count { w -> w.isNotBlank() }
            n in 3..14 && row.translation.isNotBlank() && !row.text.equals(row.translation, ignoreCase = true)
        }
        .distinctBy { it.text.lowercase() }

@Composable
fun SentenceQuestScreen(repository: ContentRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val soundPlayer = remember { GameSoundPlayer(context.applicationContext) }
    val session = remember { QuestSession() }
    val controls = remember { QuestControls() }

    var pool by remember { mutableStateOf<List<QuestSentence>?>(null) }
    var phase by remember { mutableStateOf(QuestPhase.MENU) }
    var difficulty by remember { mutableStateOf(QuestDifficulty.EASY) }
    var runSentences by remember { mutableStateOf<List<QuestSentence>>(emptyList()) }
    var levelIndex by remember { mutableStateOf(0) }
    var levelKey by remember { mutableStateOf(0) }
    var totalScore by remember { mutableStateOf(0) }
    var totalMistakes by remember { mutableStateOf(0) }
    var firstTryLevels by remember { mutableStateOf(0) }
    var retries by remember { mutableStateOf(0) }
    var lastLevelScore by remember { mutableStateOf(0) }
    var lastLevelMistakes by remember { mutableStateOf(0) }
    var userPaused by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }

    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        pool = try {
            repository.observeAllVocabulary().first().toQuestSentences()
        } catch (e: Exception) {
            loadError = "${e.javaClass.simpleName}: ${e.message}"
            emptyList()
        }
    }
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        onDispose {
            activity?.requestedOrientation = previous ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            soundPlayer.stopMusic()
            soundPlayer.release()
        }
    }
    LaunchedEffect(muted) { soundPlayer.muted = muted }
    LaunchedEffect(phase, userPaused) {
        session.paused = phase != QuestPhase.PLAYING || userPaused
    }
    LaunchedEffect(levelIndex, phase) {
        session.onLevelComplete = { levelScore, mistakes ->
            lastLevelScore = levelScore
            lastLevelMistakes = mistakes
            totalScore += levelScore
            totalMistakes += mistakes
            if (mistakes == 0) firstTryLevels++
            scope.launch {
                delay(950)
                phase = QuestPhase.LEVEL_DONE
            }
        }
        session.onRestart = { retries++ }
    }

    fun startRun(band: QuestBand) {
        val all = pool.orEmpty()
        val inBand = all.filter { it.text.split(Regex("\\s+")).size in band.range }
        val source = if (inBand.size >= 1) inBand else all
        runSentences = source.shuffled().take(5)
        difficulty = band.difficulty
        levelIndex = 0
        levelKey++
        totalScore = 0
        totalMistakes = 0
        firstTryLevels = 0
        retries = 0
        userPaused = false
        phase = QuestPhase.PLAYING
        soundPlayer.startMusic()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B3D2E), Color(0xFF065F46))))
            .safeDrawingPadding()
    ) {
        when (phase) {
            QuestPhase.MENU -> QuestMenu(
                pool = pool,
                loadError = loadError,
                onStart = { startRun(it) },
                onBack = onBack
            )
            QuestPhase.PLAYING, QuestPhase.LEVEL_DONE -> {
                val sentence = runSentences.getOrNull(levelIndex)
                if (sentence != null) {
                    SentenceQuestGame(
                        sentence = sentence,
                        distractorPool = remember(pool) { pool.orEmpty().flatMap { it.text.split(Regex("\\s+")) }.distinct() },
                        difficulty = difficulty,
                        session = session,
                        controls = controls,
                        soundPlayer = soundPlayer,
                        levelKey = levelKey * 100 + levelIndex
                    )
                    // prompt chip: the meaning to build
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 78.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.92f)
                    ) {
                        Text(
                            "💡 ${sentence.translation}",
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF064E3B),
                            maxLines = 1
                        )
                    }
                    // top-right controls
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuestControlButton(if (userPaused) "▶" else "⏸") { userPaused = !userPaused }
                        QuestControlButton(if (muted) "🔇" else "🔊") { muted = !muted }
                        QuestControlButton("✕") {
                            soundPlayer.stopMusic()
                            phase = QuestPhase.MENU
                        }
                    }
                    if (userPaused && phase == QuestPhase.PLAYING) {
                        Surface(
                            modifier = Modifier.align(Alignment.Center),
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF064E3B).copy(alpha = 0.92f)
                        ) {
                            Text("⏸ Paused", Modifier.padding(horizontal = 26.dp, vertical = 16.dp), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    // movement controls: joystick bottom-left, jump bottom-right
                    if (phase == QuestPhase.PLAYING) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(18.dp)
                        ) {
                            QuestJoystick(controls)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(18.dp)
                        ) {
                            JumpButton(controls)
                        }
                    }
                    // level header (level n of N)
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF064E3B).copy(alpha = 0.85f)
                    ) {
                        Text(
                            "Level ${levelIndex + 1}/${runSentences.size}",
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (phase == QuestPhase.LEVEL_DONE && sentence != null) {
                    LevelDonePanel(
                        sentence = sentence,
                        levelScore = lastLevelScore,
                        mistakes = lastLevelMistakes,
                        isLast = levelIndex >= runSentences.size - 1,
                        onNext = {
                            if (levelIndex >= runSentences.size - 1) {
                                soundPlayer.stopMusic()
                                phase = QuestPhase.SUMMARY
                            } else {
                                levelIndex++
                                userPaused = false
                                phase = QuestPhase.PLAYING
                            }
                        }
                    )
                }
            }
            QuestPhase.SUMMARY -> QuestSummary(
                score = totalScore,
                levels = runSentences.size,
                firstTry = firstTryLevels,
                mistakes = totalMistakes,
                retries = retries,
                onPlayAgain = {
                    val band = QUEST_BANDS.first { it.difficulty == difficulty }
                    startRun(band)
                },
                onMenu = { phase = QuestPhase.MENU },
                onDone = onBack
            )
        }
    }
}

@Composable
private fun QuestControlButton(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(999.dp))
            .pointerInput(label) { detectTapGestures { onClick() } },
        shape = RoundedCornerShape(999.dp),
        color = Color.White.copy(alpha = 0.92f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontSize = 18.sp, color = Color(0xFF064E3B), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun JumpButton(controls: QuestControls) {
    var held by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(if (held) 0.9f else 1f, label = "jumpScale")
    Box(
        modifier = Modifier
            .size(96.dp)
            .scale(pressScale)
            .shadow(12.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(
                Brush.radialGradient(
                    listOf(
                        if (held) Color(0xFF34D399) else Color(0xFF6EE7B7),
                        if (held) Color(0xFF047857) else Color(0xFF059669)
                    )
                )
            )
            .border(2.5.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(999.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        held = true
                        controls.queueJump()
                        tryAwaitRelease()
                        held = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(width = 40.dp, height = 26.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.08f, size.height * 0.86f)
                    lineTo(size.width * 0.5f, size.height * 0.14f)
                    lineTo(size.width * 0.92f, size.height * 0.86f)
                }
                drawPath(path, color = Color.White, style = Stroke(width = size.height * 0.36f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Text("JUMP", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun QuestJoystick(controls: QuestControls) {
    var knob by remember { mutableStateOf(0f) } // -1 (full left) .. 1 (full right)
    Box(
        modifier = Modifier
            .size(136.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.13f))))
            .border(2.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .pointerInput(Unit) {
                val center = size.width / 2f
                val travel = center * 0.55f
                var pos = Offset(center, center)
                fun applyKnob() {
                    val dx = (pos.x - center).coerceIn(-travel, travel)
                    knob = dx / travel
                    controls.left = dx < -travel * 0.3f
                    controls.right = dx > travel * 0.3f
                }
                fun release() {
                    knob = 0f
                    controls.left = false
                    controls.right = false
                }
                detectDragGestures(
                    onDragStart = { offset -> pos = offset; applyKnob() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        pos += dragAmount
                        applyKnob()
                    },
                    onDragEnd = { release() },
                    onDragCancel = { release() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            "◀",
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 13.dp),
            fontSize = 16.sp, color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.ExtraBold
        )
        Text(
            "▶",
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 13.dp),
            fontSize = 16.sp, color = Color.White.copy(alpha = 0.65f), fontWeight = FontWeight.ExtraBold
        )
        Box(
            modifier = Modifier
                .offset(x = (knob * 37f).dp)
                .size(62.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Brush.radialGradient(listOf(Color(0xFF6EE7B7), Color(0xFF059669))))
                .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(999.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("◀ ▶", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun QuestMenu(pool: List<QuestSentence>?, loadError: String?, onStart: (QuestBand) -> Unit, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.weight(1f))
            Text("ADV • GAME 07", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = Color.White.copy(alpha = 0.14f)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("🏃 Sentence Quest", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Run and jump through each level, collecting the words of one sentence from ${AppConfig.APP_NAME} in the right order. Wrong words cost points and reset your combo — and the castle gate only opens once the sentence is complete!",
                    color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (loadError != null) {
            Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFFFEE2E2)) {
                Column(Modifier.padding(18.dp)) {
                    Text("⚠️ Could not load sentences", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Color(0xFF991B1B))
                    Spacer(Modifier.height(4.dp))
                    Text(loadError, color = Color(0xFF7F1D1D), fontSize = 13.sp)
                }
            }
        } else if (pool == null) {
            Text("Loading sentences…", color = Color.White, fontSize = 15.sp)
        } else if (pool.isEmpty()) {
            Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
                Column(Modifier.padding(18.dp)) {
                    Text("No sentences yet", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = Ink)
                    Spacer(Modifier.height(4.dp))
                    Text("Lessons have not synced yet. Open a lesson first, then come back to play.", color = MutedInk, fontSize = 13.sp)
                }
            }
        } else {
            for (band in QUEST_BANDS) {
                val count = pool.count { it.text.split(Regex("\\s+")).size in band.range }
                val usable = count > 0
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .pointerInput(band.label) { detectTapGestures { if (usable) onStart(band) } },
                    shape = RoundedCornerShape(20.dp),
                    color = if (usable) Color.White else Color.White.copy(alpha = 0.55f)
                ) {
                    Row(
                        Modifier.padding(horizontal = 18.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(band.emoji, fontSize = 26.sp)
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f)) {
                            Text(band.label, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                            Text(band.blurb, fontSize = 12.sp, color = MutedInk)
                        }
                        Text(
                            if (usable) "$count sentences" else "none yet",
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Primary
                        )
                    }
                }
            }
            Text(
                "A run is up to 5 levels. Stomp a slime to bounce (+5), avoid its sides, and mind the pits!",
                color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LevelDonePanel(sentence: QuestSentence, levelScore: Int, mistakes: Int, isLast: Boolean, onNext: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .clip(RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            color = Color.White
        ) {
            Column(
                Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("🏰 Sentence complete!", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Primary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(sentence.text, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Ink, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(sentence.translation, fontSize = 14.sp, color = MutedInk, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(
                    "⭐ +$levelScore" + if (mistakes == 0) " · 🌟 Perfect — no mistakes!" else " · $mistakes mistake${if (mistakes > 1) "s" else ""}",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF92400E)
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onNext,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary),
                    contentPadding = PaddingValues(horizontal = 26.dp, vertical = 10.dp)
                ) { Text(if (isLast) "Finish 🏁" else "Next level ▶", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun QuestSummary(score: Int, levels: Int, firstTry: Int, mistakes: Int, retries: Int, onPlayAgain: () -> Unit, onMenu: () -> Unit, onDone: () -> Unit) {
    val ratio = if (levels > 0) firstTry.toFloat() / levels else 0f
    val stars = when {
        ratio >= 0.8f -> "⭐⭐⭐"
        ratio >= 0.5f -> "⭐⭐"
        else -> "⭐"
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Text("🏁 Quest complete!", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(6.dp))
        Text(stars, fontSize = 30.sp)
        Spacer(Modifier.height(14.dp))
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.fillMaxWidth(0.7f)) {
            Column(Modifier.padding(18.dp)) {
                SummaryRow("⭐ Score", "$score")
                SummaryRow("🏰 Sentences built", "$levels")
                SummaryRow("🌟 Perfect levels", "$firstTry")
                SummaryRow("❌ Mistakes", "$mistakes")
                SummaryRow("🔁 Level restarts", "$retries")
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onPlayAgain, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = Primary)) { Text("Play again") }
            Button(onClick = onMenu, shape = RoundedCornerShape(999.dp), colors = ButtonDefaults.buttonColors(containerColor = Emerald)) { Text("Difficulty") }
            TextButton(onClick = onDone) { Text("Done", color = Color.White, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 14.sp, color = MutedInk, modifier = Modifier.weight(1f))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
    }
}

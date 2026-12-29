package org.callapp.regularenglish.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.callapp.regularenglish.config.AppConfig
import org.callapp.regularenglish.domain.model.Vocabulary
import org.callapp.regularenglish.domain.repository.ContentRepository
import org.callapp.regularenglish.game.GameSoundPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

private enum class BuilderPhase { MENU, PLAYING, SUMMARY }

private enum class StripState { BUILDING, WRONG, CORRECT, TIMEOUT }

private enum class BuilderDifficulty(val label: String, val range: IntRange, val subtitle: String, val icon: String) {
    EASY("Easy", 3..5, "Short sentences", "🌱"),
    NORMAL("Normal", 6..8, "Everyday sentences", "🚀"),
    HARD("Hard", 9..14, "Long sentences", "🔥")
}

private data class SentencePuzzle(val sentence: String, val meaning: String, val tokens: List<String>)

private data class WordToken(val id: Int, val text: String)

private fun List<Vocabulary>.toPuzzles(): List<SentencePuzzle> =
    mapNotNull { row ->
        val sentence = row.word.trim()
        val tokens = sentence.split(Regex("\\s+")).filter { it.isNotBlank() }
        val meaning = row.meaning.trim()
        if (tokens.size in 3..14 && meaning.isNotBlank() && !sentence.equals(meaning, ignoreCase = true)) {
            SentencePuzzle(sentence, meaning, tokens)
        } else {
            null
        }
    }.distinctBy { it.sentence.lowercase() }

private val StageGradient = Brush.verticalGradient(
    listOf(Color(0xFF065F46), Color(0xFF059669), Color(0xFF34D399))
)
private val HeroGradient = Brush.horizontalGradient(
    listOf(Color(0xFF065F46), Color(0xFF059669))
)
private const val SENTENCE_BUDGET_MS = 10_000f

private val BurstColors = listOf(
    Color(0xFFFFD54F), Color(0xFF4ADE80), Color(0xFF7DD3FC),
    Color(0xFFF9A8D4), Color(0xFFFFFFFF), Color(0xFFFBBF24)
)

/**
 * Sentence Builder (game 06, ADV): the lesson sentences of the current
 * ADV app — stored as vocabulary rows by the sync — are scrambled into
 * glossy word tiles on a game stage; the player taps the tiles in order
 * to rebuild each sentence, guided by its translation and an owl mascot.
 * Correct positions are confirmed in place, wrong ones flagged red with
 * a shake. Sounds: pop per tap, chime arpeggio per solved sentence,
 * jingle at the end. Scoring: 10 points per word, -15 per failed check
 * (floor 20), +20 first-try bonus per sentence.
 */
@Composable
fun SentenceBuilderScreen(repository: ContentRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val soundPlayer = remember { GameSoundPlayer(context.applicationContext) }

    var phase by remember { mutableStateOf(BuilderPhase.MENU) }
    var pool by remember { mutableStateOf<List<SentencePuzzle>?>(null) }
    var difficulty by remember { mutableStateOf(BuilderDifficulty.EASY) }
    var muted by remember { mutableStateOf(false) }

    // Play state.
    var session by remember { mutableStateOf<List<SentencePuzzle>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var bank by remember { mutableStateOf<List<WordToken>>(emptyList()) }
    var placed by remember { mutableStateOf<List<WordToken>>(emptyList()) }
    var stripState by remember { mutableStateOf(StripState.BUILDING) }
    var sentenceErrors by remember { mutableIntStateOf(0) }
    var totalErrors by remember { mutableIntStateOf(0) }
    var firstTryCount by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var lastGain by remember { mutableIntStateOf(0) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var timeouts by remember { mutableIntStateOf(0) }
    val timeLeftState = remember { mutableFloatStateOf(SENTENCE_BUDGET_MS) }
    var burstTrigger by remember { mutableIntStateOf(0) }
    var gainTrigger by remember { mutableIntStateOf(0) }
    val shakeX = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        pool = try {
            repository.observeAllVocabulary().first().toPuzzles()
        } catch (e: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(phase) {
        if (phase == BuilderPhase.PLAYING) {
            while (true) {
                delay(1000)
                elapsedSec++
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { soundPlayer.release() }
    }

    val puzzle = session.getOrNull(index)

    fun setupSentence(i: Int) {
        val p = session[i]
        val tokens = p.tokens.mapIndexed { idx, text -> WordToken(idx, text) }
        var shuffled = tokens.shuffled(Random(p.sentence.hashCode() * 31 + i * 131))
        if (shuffled.size > 1 && shuffled.map { it.id } == tokens.map { it.id }) {
            shuffled = shuffled.drop(1) + shuffled.first()
        }
        bank = shuffled
        placed = emptyList()
        timeLeftState.value = SENTENCE_BUDGET_MS
        stripState = StripState.BUILDING
        sentenceErrors = 0
        lastGain = 0
    }

    fun startSession(diff: BuilderDifficulty) {
        val all = pool ?: return
        val band = all.filter { it.tokens.size in diff.range }
        val source = if (band.size >= 3) band else all
        if (source.isEmpty()) return
        difficulty = diff
        session = source.shuffled().take(10)
        index = 0
        score = 0
        totalErrors = 0
        timeouts = 0
        firstTryCount = 0
        elapsedSec = 0
        setupSentence(0)
        phase = BuilderPhase.PLAYING
        soundPlayer.startMusic()
    }

    fun check() {
        val p = puzzle ?: return
        if (placed.map { it.text } == p.tokens) {
            val base = p.tokens.size * 10
            var gained = maxOf(20, base - sentenceErrors * 15)
            if (sentenceErrors == 0) {
                gained += 20
                firstTryCount++
            }
            lastGain = gained
            score += gained
            stripState = StripState.CORRECT
            burstTrigger++
            gainTrigger++
            soundPlayer.playChime()
        } else {
            sentenceErrors++
            totalErrors++
            stripState = StripState.WRONG
            soundPlayer.playWrong()
            scope.launch {
                shakeX.snapTo(0f)
                shakeX.animateTo(-11f, tween(45))
                shakeX.animateTo(11f, tween(70))
                shakeX.animateTo(-7f, tween(60))
                shakeX.animateTo(7f, tween(60))
                shakeX.animateTo(0f, tween(50))
            }
        }
    }

    fun place(token: WordToken) {
        if (stripState == StripState.CORRECT || stripState == StripState.TIMEOUT) return
        if (placed.any { it.id == token.id }) return
        placed = placed + token
        if (stripState == StripState.WRONG) stripState = StripState.BUILDING
        soundPlayer.playPop()
        val p = puzzle ?: return
        if (placed.size == p.tokens.size) check()
    }

    fun unplace(token: WordToken) {
        if (stripState == StripState.CORRECT || stripState == StripState.TIMEOUT) return
        placed = placed.filterNot { it.id == token.id }
        if (stripState == StripState.WRONG) stripState = StripState.BUILDING
        soundPlayer.playPop()
    }

    fun onTimeout() {
        val p = puzzle ?: return
        if (stripState == StripState.CORRECT || stripState == StripState.TIMEOUT) return
        placed = p.tokens.mapIndexed { idx, text -> WordToken(idx, text) }
        stripState = StripState.TIMEOUT
        totalErrors++
        timeouts++
        soundPlayer.playWrong()
    }

    LaunchedEffect(index, stripState, phase) {
        if (phase != BuilderPhase.PLAYING) return@LaunchedEffect
        if (stripState == StripState.CORRECT || stripState == StripState.TIMEOUT) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (timeLeftState.value > 0f) {
            val now = withFrameNanos { it }
            timeLeftState.value -= (now - last) / 1_000_000f
            last = now
        }
        onTimeout()
    }

    fun advance() {
        if (index >= session.lastIndex) {
            soundPlayer.stopMusic()
            soundPlayer.playComplete()
            phase = BuilderPhase.SUMMARY
        } else {
            index++
            setupSentence(index)
        }
    }

    fun quit() {
        soundPlayer.stopMusic()
        onBack()
    }

    AppPage(showBanner = false) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (phase) {
                BuilderPhase.MENU -> {
                    val all = pool
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(onClick = { quit() }, shape = ControlShape, color = SurfaceContainer) {
                                Text("←  Back", Modifier.padding(horizontal = 14.dp, vertical = 12.dp), color = Primary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                muted = !muted
                                soundPlayer.muted = muted
                            }) { Text(if (muted) "🔇" else "🔊", fontSize = 17.sp) }
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .shadow(6.dp, AppCardShape)
                                .background(HeroGradient, AppCardShape)
                                .padding(22.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .background(Color.White.copy(alpha = .16f), RoundedCornerShape(20.dp))
                                        .padding(10.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text("🧩", fontSize = 42.sp) }
                                Column(Modifier.padding(start = 16.dp)) {
                                    Text("Sentence Builder", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "Sentences from ${AppConfig.APP_NAME}, shuffled into word tiles — tap them in the right order to rebuild each one.",
                                        color = Color.White.copy(alpha = 0.9f), fontSize = 13.5.sp, lineHeight = 19.sp
                                    )
                                    if (all != null && all.isNotEmpty()) {
                                        Text(
                                            "${all.size} sentences ready to play",
                                            color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold, fontSize = 12.5.sp,
                                            modifier = Modifier.padding(top = 7.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (all == null) {
                            Text("Loading sentences…", color = MutedInk, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                        } else if (all.isEmpty()) {
                            WhiteCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("📚", fontSize = 30.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "No sentences yet — this app's lessons have not downloaded. Open a lesson first, then come back.",
                                        color = MutedInk, fontSize = 14.sp, lineHeight = 19.sp
                                    )
                                }
                            }
                        } else {
                            Text("Choose difficulty", color = Forest, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            BuilderDifficulty.entries.forEach { diff ->
                                val count = all.count { it.tokens.size in diff.range }
                                val available = count > 0
                                Surface(
                                    onClick = { if (available) difficulty = diff },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = ControlShape,
                                    color = if (difficulty == diff) Emerald.copy(alpha = .16f) else SurfaceWhite,
                                    shadowElevation = if (difficulty == diff) 0.dp else 1.dp,
                                    border = if (difficulty == diff) androidx.compose.foundation.BorderStroke(2.dp, Emerald) else null
                                ) {
                                    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(diff.icon, fontSize = 24.sp)
                                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                            Text(diff.label, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                            Text(
                                                "${diff.subtitle} • ${diff.range.first}–${diff.range.last} words",
                                                color = MutedInk, fontSize = 12.5.sp
                                            )
                                        }
                                        Text(
                                            if (available) "$count sentences" else "None yet",
                                            color = if (available) TealDark else MutedInk,
                                            fontWeight = FontWeight.Bold, fontSize = 12.5.sp
                                        )
                                        if (difficulty == diff) {
                                            Text("  ✓", color = Primary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                        }
                                    }
                                }
                            }
                            Button(
                                onClick = { startSession(difficulty) },
                                shape = AppCardShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Primary),
                                modifier = Modifier.fillMaxWidth().height(56.dp).shadow(4.dp, AppCardShape)
                            ) { Text("Start ▶", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }

                BuilderPhase.PLAYING -> {
                    if (puzzle != null) {
                        val wrongPositions = if (stripState == StripState.WRONG) {
                            placed.indices.filter { i -> placed[i].text != puzzle.tokens[i] }.toSet()
                        } else {
                            emptySet()
                        }
                        val stripScale by animateFloatAsState(
                            targetValue = if (stripState == StripState.CORRECT) 1.03f else 1f,
                            animationSpec = tween(160), label = "stripScale"
                        )
                        val shownScore by animateIntAsState(
                            targetValue = score, animationSpec = tween(450), label = "score"
                        )
                        Box(Modifier.fillMaxSize().background(StageGradient)) {
                            Column(Modifier.fillMaxSize()) {
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    Modifier.padding(horizontal = 18.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(onClick = { quit() }, shape = ControlShape, color = Color.White.copy(alpha = .2f)) {
                                        Text("✕", Modifier.padding(horizontal = 13.dp, vertical = 10.dp), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Text(
                                        "${index + 1} / ${session.size}",
                                        color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
                                        modifier = Modifier.padding(start = 12.dp).weight(1f)
                                    )
                                    Surface(shape = ControlShape, color = Color(0xFFFFD54F)) {
                                        Text(
                                            "⭐ $shownScore",
                                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            color = Color(0xFF5D4037), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp
                                        )
                                    }
                                    TextButton(onClick = {
                                        muted = !muted
                                        soundPlayer.muted = muted
                                    }) { Text(if (muted) "🔇" else "🔊", fontSize = 16.sp) }
                                }
                                Spacer(Modifier.height(10.dp))
                                Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(7.dp).background(Color.White.copy(alpha = .25f), ControlShape)) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(fraction = (index + if (stripState == StripState.CORRECT || stripState == StripState.TIMEOUT) 1 else 0).toFloat() / session.size.coerceAtLeast(1))
                                            .height(7.dp)
                                            .background(Color(0xFFFFD54F), ControlShape)
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Surface(
                                    shape = AppCardShape, color = Color.White, shadowElevation = 4.dp,
                                    modifier = Modifier.padding(horizontal = 18.dp).fillMaxWidth()
                                ) {
                                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("💡", fontSize = 20.sp)
                                        Column(Modifier.padding(start = 10.dp)) {
                                            Text("BUILD THE SENTENCE THAT MEANS", color = Primary, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                                            Text(puzzle.meaning, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 2.dp))
                                        }
                                    }
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Mascot(stripState = if (stripState == StripState.TIMEOUT) StripState.WRONG else stripState, fontSize = 24)
                                    Text(
                                        when (stripState) {
                                            StripState.CORRECT -> "✓ ${puzzle.sentence}  (+$lastGain)"
                                            StripState.TIMEOUT -> "⏰ Time's up! That was the sentence."
                                            StripState.WRONG -> "Oops! The red words are in the wrong place."
                                            StripState.BUILDING -> if (placed.isEmpty()) "Tap the words below to start" else "${puzzle.tokens.size - placed.size} words to go…"
                                        },
                                        color = if (stripState == StripState.CORRECT) Color(0xFFFFD54F) else Color.White,
                                        fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                        modifier = Modifier.padding(start = 7.dp)
                                    )
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .padding(horizontal = 18.dp)
                                        .offset { IntOffset(shakeX.value.roundToInt(), 0) }
                                        .scale(stripScale),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (placed.isEmpty()) {
                                        Text(
                                            "Your sentence appears here…",
                                            color = Color.White.copy(alpha = .8f), fontSize = 15.5.sp
                                        )
                                    } else {
                                        ChipFlow(spacing = 9.dp, lineSpacing = 9.dp, centerRows = true) {
                                            placed.forEachIndexed { pos, token ->
                                                val isWrong = pos in wrongPositions
                                                val top: Color
                                                val bottom: Color
                                                when {
                                                    stripState == StripState.CORRECT -> {
                                                        top = Color(0xFF4ADE80); bottom = Color(0xFF16A34A)
                                                    }
                                                    stripState == StripState.TIMEOUT -> {
                                                        top = Color(0xFF94A3B8); bottom = Color(0xFF64748B)
                                                    }
                                                    isWrong -> {
                                                        top = Color(0xFFF87171); bottom = Color(0xFFDC2626)
                                                    }
                                                    else -> {
                                                        top = Color(0xFF34D399); bottom = Color(0xFF059669)
                                                    }
                                                }
                                                PlacedChip(token = token, top = top, bottom = bottom) { unplace(token) }
                                            }
                                        }
                                    }
                                }
                                TimerDivider(
                                    timeLeft = timeLeftState,
                                    budgetMs = SENTENCE_BUDGET_MS,
                                    finished = stripState == StripState.CORRECT
                                )
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .padding(horizontal = 18.dp, vertical = 12.dp)
                                ) {
                                    ChipFlow(spacing = 9.dp, lineSpacing = 9.dp) {
                                        bank.filter { token -> placed.none { it.id == token.id } }.forEach { token ->
                                            GlossyTile(
                                                text = token.text,
                                                top = Color.White,
                                                bottom = Color(0xFFD9F2E6),
                                                textColor = Ink,
                                                fontSize = 17
                                            ) { place(token) }
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (placed.isNotEmpty() && stripState != StripState.CORRECT && stripState != StripState.TIMEOUT) {
                                            TextButton(onClick = {
                                                placed = emptyList()
                                                stripState = StripState.BUILDING
                                            }) { Text("Clear", color = Color.White.copy(alpha = .85f), fontSize = 14.sp) }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        if (stripState == StripState.CORRECT || stripState == StripState.TIMEOUT) {
                                            Button(
                                                onClick = { advance() },
                                                shape = AppCardShape,
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD54F), contentColor = Color(0xFF5D4037)),
                                                modifier = Modifier.height(52.dp).shadow(4.dp, AppCardShape)
                                            ) {
                                                Text(if (index >= session.lastIndex) "Finish ✓" else "Next sentence ▶", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                    }
                                }
                            }
                            BurstOverlay(trigger = burstTrigger)
                            FloatingGain(trigger = gainTrigger, gain = lastGain)
                        }
                    }
                }

                BuilderPhase.SUMMARY -> {
                    val total = session.size
                    val stars = when {
                        total == 0 -> 0
                        firstTryCount * 10 >= total * 9 -> 3
                        firstTryCount * 10 >= total * 6 -> 2
                        else -> 1
                    }
                    val shownScore by animateIntAsState(
                        targetValue = score, animationSpec = tween(700), label = "summaryScore"
                    )
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        Spacer(Modifier.height(14.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .shadow(6.dp, AppCardShape)
                                .background(HeroGradient, AppCardShape)
                                .padding(22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("🧩", fontSize = 50.sp)
                                Text("Session complete!", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, modifier = Modifier.padding(top = 6.dp))
                                Text(
                                    "★".repeat(stars) + "☆".repeat(3 - stars),
                                    color = Color(0xFFFFD54F), fontSize = 32.sp, letterSpacing = 5.sp,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                Text("$shownScore points", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                                Text(
                                    "Time: %d:%02d".format(elapsedSec / 60, elapsedSec % 60),
                                    color = Color.White.copy(alpha = .85f), fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                        WhiteCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("Sentences built: $total", color = Ink, fontSize = 15.sp)
                                Text("First-try perfect: $firstTryCount / $total", color = Ink, fontSize = 15.sp)
                                Text("Wrong arrangements: $totalErrors", color = Ink, fontSize = 15.sp)
                                Text("Ran out of time: $timeouts", color = Ink, fontSize = 15.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { startSession(difficulty) },
                                shape = AppCardShape,
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceContainer, contentColor = Ink)
                            ) { Text("↻ Play again") }
                            Button(
                                onClick = { phase = BuilderPhase.MENU },
                                shape = AppCardShape,
                                colors = ButtonDefaults.buttonColors(containerColor = SurfaceContainer, contentColor = Ink)
                            ) { Text("Difficulty") }
                            Button(
                                onClick = { quit() },
                                shape = AppCardShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Primary)
                            ) { Text("Done") }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Mascot(stripState: StripState, fontSize: Int = 46) {
    val bobY = remember { Animatable(0f) }
    val reactY = remember { Animatable(0f) }
    val reactX = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            bobY.animateTo(-6f, tween(850))
            bobY.animateTo(0f, tween(850))
        }
    }
    LaunchedEffect(stripState) {
        when (stripState) {
            StripState.CORRECT -> {
                reactY.snapTo(0f)
                reactY.animateTo(-17f, tween(120))
                reactY.animateTo(0f, tween(240))
            }
            StripState.WRONG -> {
                reactX.snapTo(0f)
                reactX.animateTo(-5f, tween(50))
                reactX.animateTo(5f, tween(60))
                reactX.animateTo(0f, tween(50))
            }
            StripState.BUILDING -> Unit
            StripState.TIMEOUT -> Unit
        }
    }
    Text(
        "🦉",
        fontSize = fontSize.sp,
        modifier = Modifier.offset {
            IntOffset(reactX.value.roundToInt(), (bobY.value + reactY.value).roundToInt())
        }
    )
}

@Composable
private fun GlossyTile(
    text: String,
    top: Color,
    bottom: Color,
    textColor: Color,
    fontSize: Int = 16,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .shadow(3.dp, ControlShape)
            .clip(ControlShape)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .clickable { onClick() }
            .padding(horizontal = 15.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = textColor, fontWeight = FontWeight.Bold, fontSize = fontSize.sp)
    }
}

@Composable
private fun PlacedChip(token: WordToken, top: Color, bottom: Color, onClick: () -> Unit) {
    val scaleAnim = remember(token.id) { Animatable(0.5f) }
    LaunchedEffect(token.id) {
        scaleAnim.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
    }
    GlossyTile(
        text = token.text,
        top = top,
        bottom = bottom,
        textColor = Color.White,
        modifier = Modifier.scale(scaleAnim.value),
        onClick = onClick
    )
}

private class BurstParticle(
    val ox: Float, val oy: Float,
    val vx: Float, val vy: Float,
    val size: Float, val color: Color,
    val spin: Float, val circle: Boolean
)

/** Star/confetti burst fired each time a sentence is solved. */
@Composable
private fun BurstOverlay(trigger: Int) {
    var t by remember(trigger) { mutableFloatStateOf(-1f) }
    val particles = remember(trigger) {
        if (trigger == 0) {
            emptyList()
        } else {
            val rng = Random(trigger * 977 + 13)
            List(26) {
                BurstParticle(
                    ox = 0.5f + (rng.nextFloat() - 0.5f) * 0.15f,
                    oy = 0.40f,
                    vx = (rng.nextFloat() - 0.5f) * 0.85f,
                    vy = -(0.25f + rng.nextFloat() * 0.55f),
                    size = 4f + rng.nextFloat() * 6f,
                    color = BurstColors[rng.nextInt(BurstColors.size)],
                    spin = (rng.nextFloat() - 0.5f) * 2f,
                    circle = rng.nextBoolean()
                )
            }
        }
    }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        val t0 = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            t = (now - t0) / 1_000_000_000f
            if (t >= 0.95f) break
        }
        t = -1f
    }
    if (t >= 0f && particles.isNotEmpty()) {
        Canvas(Modifier.fillMaxSize()) {
            val alpha = (1f - t / 0.95f).coerceIn(0f, 1f)
            for (p in particles) {
                val x = p.ox * size.width + p.vx * size.width * t
                val y = p.oy * size.height + p.vy * size.height * t + 0.5f * size.height * t * t
                if (p.circle) {
                    drawCircle(p.color.copy(alpha = alpha), radius = p.size, center = Offset(x, y))
                } else {
                    withTransform({ rotate(p.spin * t * 300f, Offset(x, y)) }) {
                        drawRect(
                            p.color.copy(alpha = alpha),
                            topLeft = Offset(x - p.size, y - p.size * 0.6f),
                            size = Size(p.size * 2f, p.size * 1.2f)
                        )
                    }
                }
            }
        }
    }
}

/** Floating "+N" that rises and fades near the score pill on a solve. */
@Composable
private fun FloatingGain(trigger: Int, gain: Int) {
    val rise = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        rise.snapTo(0f)
        fade.snapTo(1f)
        launch { rise.animateTo(-52f, tween(850)) }
        fade.animateTo(0f, tween(850))
    }
    if (fade.value > 0.01f && gain > 0) {
        Box(Modifier.fillMaxSize()) {
            Text(
                "+$gain",
                color = Color(0xFFFFD54F),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 58.dp, end = 30.dp)
                    .offset { IntOffset(0, rise.value.roundToInt()) }
                    .alpha(fade.value)
            )
        }
    }
}

/**
 * Minimal wrapping row for word chips, hand-rolled on the stable Layout
 * API: the foundation FlowRow overload this module compiles against is
 * missing from some runtime builds (NoSuchMethodError), so the game
 * does not depend on it.
 */
@Composable
private fun ChipFlow(
    spacing: Dp,
    lineSpacing: Dp,
    centerRows: Boolean = false,
    content: @Composable () -> Unit
) {
    Layout(content = content) { measurables, constraints ->
        val spacingPx = spacing.roundToPx()
        val lineSpacingPx = lineSpacing.roundToPx()
        val childConstraints = Constraints(maxWidth = constraints.maxWidth)
        val placeables = measurables.map { it.measure(childConstraints) }
        val rows = mutableListOf<MutableList<Placeable>>()
        var current = mutableListOf<Placeable>()
        var rowWidth = 0
        var rowHeight = 0
        var totalHeight = 0
        fun closeRow() {
            if (current.isNotEmpty()) {
                rows.add(current)
                totalHeight += rowHeight
                current = mutableListOf()
                rowWidth = 0
                rowHeight = 0
            }
        }
        for (p in placeables) {
            if (rowWidth > 0 && rowWidth + spacingPx + p.width > constraints.maxWidth) closeRow()
            rowWidth = if (rowWidth == 0) p.width else rowWidth + spacingPx + p.width
            rowHeight = maxOf(rowHeight, p.height)
            current.add(p)
        }
        closeRow()
        if (rows.size > 1) totalHeight += lineSpacingPx * (rows.size - 1)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else rowWidth
        layout(width, totalHeight) {
            var y = 0
            for (row in rows) {
                val rowWidthPx = row.sumOf { it.width } + spacingPx * (row.size - 1).coerceAtLeast(0)
                var x = if (centerRows) ((width - rowWidthPx) / 2).coerceAtLeast(0) else 0
                val h = row.maxOf { it.height }
                for (p in row) {
                    p.placeRelative(x, y)
                    x += p.width + spacingPx
                }
                y += h + lineSpacingPx
            }
        }
    }
}

@Composable
private fun TimerDivider(timeLeft: MutableFloatState, budgetMs: Float, finished: Boolean) {
    val fraction = (timeLeft.value / budgetMs).coerceIn(0f, 1f)
    val seconds = ((timeLeft.value + 999f) / 1000f).toInt().coerceAtLeast(0)
    val barColor = when {
        finished -> Color(0xFF4ADE80)
        fraction > 0.5f -> Color(0xFFFFD54F)
        fraction > 0.25f -> Color(0xFFFB923C)
        else -> Color(0xFFEF4444)
    }
    Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(5.dp).background(Color.White.copy(alpha = .22f)))
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(fraction)
                .height(5.dp)
                .background(barColor)
        )
        Surface(shape = ControlShape, color = Color(0xFF064E3B)) {
            Text(
                if (finished) "✓" else "⏱ ${seconds}s",
                color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

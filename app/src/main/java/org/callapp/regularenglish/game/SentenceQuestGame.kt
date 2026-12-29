package org.callapp.regularenglish.game

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** One playable sentence for Sentence Quest: the English sentence + its translation prompt. */
data class QuestSentence(val text: String, val translation: String)

enum class QuestDifficulty(val bobAmplitude: Float, val driftAmplitude: Float, val distractorRatio: Float, val enemySpeed: Float) {
    EASY(0f, 0f, 0.25f, 0f),
    NORMAL(7f, 0f, 0.7f, 46f),
    HARD(8f, 26f, 1.0f, 66f)
}

/** On-screen controls bridge: the shell's hold buttons write, the engine reads. */
class QuestControls {
    @Volatile var left: Boolean = false
    @Volatile var right: Boolean = false
    @Volatile var jumpQueuedAt: Long = 0L
    fun queueJump() { jumpQueuedAt = System.currentTimeMillis() }
}

/** Engine -> shell events for one level. */
class QuestSession {
    @Volatile var paused: Boolean = false
    var onLevelComplete: ((levelScore: Int, mistakes: Int) -> Unit)? = null
    var onRestart: (() -> Unit)? = null
}

private const val STAGE_W = 960f
private const val STAGE_H = 540f
private const val GROUND_Y = 452f
private const val GRAVITY = 2400f
private const val JUMP_VEL = 1100f
private const val MOVE_SPEED = 305f

private class WordTileState(
    val word: String,
    val orderIndex: Int, // -1 = distractor
    val baseCx: Float,
    val baseCy: Float,
    val width: Float,
    val phase: Float
) {
    var state: Int = 0 // 0 idle, 1 shaking, 2 hidden, 3 flying, 4 collected
    var timer: Float = 0f
    var flyT: Float = 0f
    var flyFromX: Float = 0f
    var flyFromY: Float = 0f
}

private class PlatformState(val x: Float, val top: Float, val w: Float)
private class EnemyState(var x: Float, val y: Float, val minX: Float, val maxX: Float, var dir: Float, val speed: Float, val phase: Float, val kind: Int = 0) {
    var stunT: Float = 0f
    var shellT: Float = 0f // turtles only: hiding in the shell (harmless) after a stomp
}
private class ParticleState(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val maxLife: Float, val color: Color, val radius: Float)
private class GainState(var x: Float, var y: Float, var life: Float, val text: String)

private class LevelState(
    val tokens: List<String>,
    val platforms: List<PlatformState>,
    val groundSegs: List<ClosedFloatingPointRange<Float>>,
    val tiles: List<WordTileState>,
    val enemies: List<EnemyState>,
    val flagX: Float,
    val levelWidth: Float
) {
    var playerX: Float = 120f
    var playerY: Float = GROUND_Y // feet
    var vx: Float = 0f
    var vy: Float = 0f
    var facing: Float = 1f
    var grounded: Boolean = true
    var camX: Float = 0f
    var viewW: Float = STAGE_W // visible world width; widened on wide screens so the scene fills the display
    var nextIndex: Int = 0
    var combo: Int = 0
    var score: Int = 0
    var mistakes: Int = 0
    var hearts: Int = 3
    var invuln: Float = 0f
    var checkpointX: Float = 120f
    var checkpointY: Float = GROUND_Y
    var time: Float = 0f
    var finished: Boolean = false
    var finishFired: Boolean = false
    var runPhase: Float = 0f
    val particles = mutableListOf<ParticleState>()
    val gains = mutableListOf<GainState>()
}

private fun buildLevel(sentence: QuestSentence, pool: List<String>, difficulty: QuestDifficulty): LevelState {
    val tokens = sentence.text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val rnd = Random(sentence.text.hashCode() * 31 + difficulty.ordinal)
    val spacing = 380f
    fun wordX(i: Int) = 560f + i * spacing
    val platforms = mutableListOf<PlatformState>()
    val tiles = mutableListOf<WordTileState>()
    for (i in tokens.indices) {
        val cx = wordX(i)
        val pattern = i % 4
        val top: Float = when (pattern) {
            0 -> GROUND_Y
            2 -> 238f
            else -> 348f
        }
        if (pattern != 0) platforms.add(PlatformState(cx - 88f, top, 176f))
        tiles.add(
            WordTileState(
                word = tokens[i],
                orderIndex = i,
                baseCx = cx,
                baseCy = top - 46f,
                width = maxOf(64f, tokens[i].length * 13.5f + 30f),
                phase = rnd.nextFloat() * 6.28f
            )
        )
    }
    // Distractor ("trick") words spread along the whole level, mixed onto
    // the ground and low platforms so the player must read, not just run.
    val sentenceWords = tokens.map { it.lowercase() }.toSet()
    val candidates = pool.filter { it.lowercase() !in sentenceWords }.distinct()
    val distractorCount = (tokens.size * difficulty.distractorRatio + 0.5f).toInt()
    val wordXs = tiles.map { it.baseCx }
    for (k in 0 until distractorCount) {
        if (candidates.isEmpty()) break
        val frac = (k + 0.5f) / distractorCount
        var cx = 400f + frac * (wordX(tokens.size - 1) - 400f)
        var guard = 0
        while (guard < 10 && wordXs.any { abs(it - cx) < 85f }) { cx += 53f; guard++ }
        val top = when (k % 3) { 0 -> GROUND_Y; 1 -> 348f; else -> 300f }
        if (top != GROUND_Y) platforms.add(PlatformState(cx - 80f, top, 160f))
        val word = candidates[(sentence.text.hashCode() + k * 7).mod(candidates.size)]
        tiles.add(
            WordTileState(word, -1, cx, top - 46f, maxOf(64f, word.length * 13.5f + 30f), rnd.nextFloat() * 6.28f)
        )
    }
    // Ground segments with pits in some gaps (never on EASY).
    val levelWidth = wordX(tokens.size - 1) + 430f + 380f
    val groundSegs = mutableListOf<ClosedFloatingPointRange<Float>>()
    if (difficulty == QuestDifficulty.EASY) {
        groundSegs.add(0f..levelWidth)
    } else {
        var segStart = 0f
        for (i in 0 until tokens.size - 1) {
            val every = if (difficulty == QuestDifficulty.NORMAL) 3 else 2
            if ((i + 1) % every == 0) {
                val pitCx = wordX(i) + spacing / 2f
                groundSegs.add(segStart..(pitCx - 62f))
                segStart = pitCx + 62f
            }
        }
        groundSegs.add(segStart..levelWidth)
    }
    // Enemies patrol open ground stretches (never on EASY): slimes bounce in
    // place, mushrooms pace wider and faster, turtles plod slowly but block
    // the path - stomp one and it hides in its shell for a few seconds.
    val enemies = mutableListOf<EnemyState>()
    fun addEnemy(kind: Int, gapIndex: Int, range: Float, speedMul: Float) {
        // Find solid ground near the intended gap; if that spot is a pit,
        // shift along the level until ground is found.
        var cx = wordX(gapIndex % tokens.size) + spacing / 2f
        var seg = groundSegs.firstOrNull { cx in it }
        var tries = 0
        while (seg == null && tries < 8) {
            cx += if (tries % 2 == 0) 140f else -280f
            seg = groundSegs.firstOrNull { cx in it }
            tries++
        }
        val s = seg ?: return
        val baseSpeed = if (difficulty.enemySpeed > 0f) difficulty.enemySpeed else 34f
        enemies.add(
            EnemyState(
                cx, GROUND_Y,
                maxOf(s.start + 26f, cx - range), minOf(s.endInclusive - 26f, cx + range),
                if (enemies.size % 2 == 0) 1f else -1f,
                baseSpeed * speedMul, rnd.nextFloat() * 6.28f, kind
            )
        )
    }
    if (difficulty == QuestDifficulty.EASY) {
        // A gentle taste of the monsters: one slow mushroom, one slow turtle.
        addEnemy(1, 1, 90f, 0.8f)
        addEnemy(2, 2, 70f, 0.45f)
    } else {
        val slimeCount = if (difficulty == QuestDifficulty.NORMAL) 1 + tokens.size / 6 else 2 + tokens.size / 5
        for (k in 0 until slimeCount) addEnemy(0, k * 3 + 1, 74f, 1f)
        val mushroomCount = if (difficulty == QuestDifficulty.NORMAL) 1 + tokens.size / 8 else 2 + tokens.size / 6
        for (k in 0 until mushroomCount) addEnemy(1, k * 4 + 2, 125f, 1.3f)
        val turtleCount = if (difficulty == QuestDifficulty.NORMAL) 1 else 2
        for (k in 0 until turtleCount) addEnemy(2, k * 5 + 3, 95f, 0.55f)
    }
    return LevelState(tokens, platforms, groundSegs, tiles, enemies, wordX(tokens.size - 1) + 430f, levelWidth)
}

private fun tileCenterX(tile: WordTileState, level: LevelState, difficulty: QuestDifficulty): Float =
    tile.baseCx + if (difficulty.driftAmplitude > 0f) sin(level.time * 0.9f + tile.phase) * difficulty.driftAmplitude else 0f

private fun tileCenterY(tile: WordTileState, level: LevelState, difficulty: QuestDifficulty): Float =
    tile.baseCy + if (difficulty.bobAmplitude > 0f) sin(level.time * 2f + tile.phase) * difficulty.bobAmplitude else 0f

@Composable
fun SentenceQuestGame(
    sentence: QuestSentence,
    distractorPool: List<String>,
    difficulty: QuestDifficulty,
    session: QuestSession,
    controls: QuestControls,
    soundPlayer: GameSoundPlayer,
    levelKey: Int
) {
    val context = LocalContext.current
    val heroBitmap: ImageBitmap? = remember { loadQuestBitmap(context, "quest_hero.b64") }
    val heroRunBitmaps: List<ImageBitmap?> = remember { (1..10).map { loadQuestBitmap(context, "quest_hero_run_$it.b64") } }
    val slimeBitmap: ImageBitmap? = remember { loadQuestBitmap(context, "quest_slime.b64") }
    val mushroomBitmap: ImageBitmap? = remember { loadQuestBitmap(context, "quest_mushroom.b64") }
    val turtleBitmap: ImageBitmap? = remember { loadQuestBitmap(context, "quest_turtle.b64") }
    val level = remember(sentence.text, difficulty, levelKey) { buildLevel(sentence, distractorPool, difficulty) }
    var frameTick by remember { mutableStateOf(0) }
    val textPaint = remember {
        Paint().apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
    }

    LaunchedEffect(sentence.text, difficulty, levelKey) {
        var last = 0L
        while (true) {
            withFrameNanosCompat { nanos ->
                if (last == 0L) last = nanos
                val dt = ((nanos - last) / 1_000_000_000f).coerceIn(0f, 0.033f)
                last = nanos
                if (!session.paused && dt > 0f) {
                    tickLevel(level, difficulty, controls, soundPlayer, session, dt)
                    frameTick++
                }
            }
        }
    }

    // Fullscreen: the Canvas draw space is in PIXELS, so scale from the canvas
    // size itself — height fills the screen, wide screens see more of the world.
    Canvas(Modifier.fillMaxSize()) {
        @Suppress("UNUSED_EXPRESSION")
        frameTick // subscribe to frame updates
        val scale = size.height / STAGE_H
        level.viewW = (size.width / scale).coerceAtLeast(360f)
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            drawQuestScene(level, difficulty, heroBitmap, heroRunBitmaps, slimeBitmap, mushroomBitmap, turtleBitmap, textPaint)
        }
    }
}

// Small indirection so the frame loop reads clearly.
private suspend fun withFrameNanosCompat(block: (Long) -> Unit) {
    androidx.compose.runtime.withFrameNanos { nanos -> block(nanos) }
}

private fun tickLevel(
    level: LevelState,
    difficulty: QuestDifficulty,
    controls: QuestControls,
    soundPlayer: GameSoundPlayer,
    session: QuestSession,
    dt: Float
) {
    level.time += dt
    if (level.invuln > 0f) level.invuln -= dt
    // --- input & movement ---
    val dir = (if (controls.right) 1f else 0f) - (if (controls.left) 1f else 0f)
    val targetVx = dir * MOVE_SPEED
    val accel = if (level.grounded) 14f else 8f
    level.vx += (targetVx - level.vx) * min(1f, accel * dt)
    if (abs(level.vx) > 12f) level.facing = if (level.vx > 0) 1f else -1f
    if (abs(level.vx) > 20f && level.grounded) level.runPhase += dt * 8.5f
    val now = System.currentTimeMillis()
    if (now - controls.jumpQueuedAt < 140 && level.grounded) {
        level.vy = -JUMP_VEL
        level.grounded = false
        controls.jumpQueuedAt = 0L
        soundPlayer.playPop()
    }
    level.vy += GRAVITY * dt
    val prevFeet = level.playerY
    level.playerX += level.vx * dt
    level.playerY += level.vy * dt
    level.playerX = level.playerX.coerceIn(30f, level.levelWidth - 30f)
    // --- landing (one-way) ---
    level.grounded = false
    if (level.vy >= 0f) {
        var bestTop: Float? = null
        for (seg in level.groundSegs) {
            if (level.playerX in seg && prevFeet <= GROUND_Y + 0.5f && level.playerY >= GROUND_Y) {
                bestTop = GROUND_Y
            }
        }
        for (p in level.platforms) {
            if (level.playerX >= p.x - 6f && level.playerX <= p.x + p.w + 6f &&
                prevFeet <= p.top + 0.5f && level.playerY >= p.top
            ) {
                if (bestTop == null || p.top < bestTop) bestTop = p.top
            }
        }
        if (bestTop != null) {
            level.playerY = bestTop
            level.vy = 0f
            level.grounded = true
        }
    }
    // --- pit fall ---
    if (level.playerY > STAGE_H + 90f) {
        level.hearts--
        soundPlayer.playWrong()
        if (level.hearts <= 0) {
            restartLevel(level, session)
            return
        }
        level.playerX = level.checkpointX
        level.playerY = level.checkpointY
        level.vx = 0f
        level.vy = 0f
        level.invuln = 1.6f
    }
    // --- enemies ---
    for (e in level.enemies) {
        if (e.kind == 2 && e.shellT > 0f) { e.shellT -= dt; continue } // shelled turtle: harmless
        if (e.stunT > 0f) { e.stunT -= dt; continue }
        e.x += e.dir * e.speed * dt
        if (e.x < e.minX) { e.x = e.minX; e.dir = 1f }
        if (e.x > e.maxX) { e.x = e.maxX; e.dir = -1f }
        if (level.invuln <= 0f && !level.finished) {
            val hitHalf = if (e.kind == 2) 50f else 40f
            val dx = abs(level.playerX - e.x)
            val feetDy = level.playerY - e.y
            // Landing on top of an enemy is safe: bounce off it (no damage).
            if (dx < hitHalf && level.vy > 120f && feetDy > -70f && feetDy < -16f) {
                if (e.kind == 2) {
                    e.shellT = 3f
                    level.score += 2
                    level.gains.add(GainState(e.x, e.y - 84f, 0.8f, "+2"))
                } else {
                    e.stunT = 1.1f
                    level.score += 5
                    level.gains.add(GainState(e.x, e.y - 84f, 0.8f, "+5"))
                }
                level.vy = -640f
                level.grounded = false
                soundPlayer.playPop()
                continue
            }
            if (dx < hitHalf && feetDy > -64f && feetDy < 26f) {
                level.hearts--
                level.mistakes++
                soundPlayer.playWrong()
                if (level.hearts <= 0) {
                    restartLevel(level, session)
                    return
                }
                level.invuln = 1.6f
                level.vy = -520f
                level.vx = if (level.playerX < e.x) -260f else 260f
                level.grounded = false
            }
        }
    }
    // --- word tiles ---
    for (tile in level.tiles) {
        when (tile.state) {
            1 -> { tile.timer -= dt; if (tile.timer <= 0f) { tile.state = 2; tile.timer = 1.6f } }
            2 -> { tile.timer -= dt; if (tile.timer <= 0f) tile.state = 0 }
            3 -> {
                tile.flyT += dt / 0.45f
                if (tile.flyT >= 1f) tile.state = 4
            }
        }
        if (tile.state != 0 || level.finished) continue
        val cx = tileCenterX(tile, level, difficulty)
        val cy = tileCenterY(tile, level, difficulty)
        val halfW = tile.width / 2f
        val playerTop = level.playerY - 84f
        val overlap = level.playerX + 20f > cx - halfW && level.playerX - 20f < cx + halfW &&
            level.playerY > cy - 30f && playerTop < cy + 30f
        if (!overlap) continue
        if (tile.orderIndex == level.nextIndex) {
            tile.state = 3
            tile.flyT = 0f
            tile.flyFromX = cx
            tile.flyFromY = cy
            level.combo++
            val gain = 10 + min(level.combo - 1, 5) * 2
            level.score += gain
            level.nextIndex++
            level.checkpointX = cx
            level.checkpointY = tile.baseCy + 46f // the surface the tile floats above
            level.gains.add(GainState(cx, cy - 44f, 0.9f, "+$gain"))
            burst(level, cx, cy, Color(0xFF34D399))
            soundPlayer.playCollect()
        } else {
            tile.state = 1
            tile.timer = 0.4f
            burst(level, cx, cy, Color(0xFFEF4444))
            level.combo = 0
            level.mistakes++
            level.score = maxOf(0, level.score - 5)
            level.vy = min(level.vy, -360f)
            level.grounded = false
            soundPlayer.playWrong()
        }
    }
    // --- flag ---
    if (!level.finished && level.nextIndex >= level.tokens.size && level.playerX >= level.flagX - 14f) {
        level.finished = true
        burst(level, level.flagX, GROUND_Y - 150f, Color(0xFFF59E0B))
        burst(level, level.flagX, GROUND_Y - 210f, Color(0xFF34D399))
        soundPlayer.playComplete()
    }
    if (level.finished && !level.finishFired) {
        level.finishFired = true
        session.onLevelComplete?.invoke(level.score, level.mistakes)
    }
    // --- particles & gains ---
    val pit = level.particles.iterator()
    while (pit.hasNext()) {
        val p = pit.next()
        p.life -= dt
        if (p.life <= 0f) pit.remove() else {
            p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 620f * dt
        }
    }
    val git = level.gains.iterator()
    while (git.hasNext()) {
        val g = git.next()
        g.life -= dt
        g.y -= 44f * dt
        if (g.life <= 0f) git.remove()
    }
    // --- camera ---
    val targetCam = (level.playerX - 330f).coerceIn(0f, max(0f, level.levelWidth - level.viewW))
    level.camX += (targetCam - level.camX) * min(1f, 7f * dt)
}

private fun restartLevel(level: LevelState, session: QuestSession) {
    level.playerX = 120f; level.playerY = GROUND_Y
    level.vx = 0f; level.vy = 0f; level.camX = 0f
    level.nextIndex = 0; level.combo = 0; level.score = 0; level.mistakes = 0
    level.hearts = 3; level.invuln = 0f
    level.checkpointX = 120f; level.checkpointY = GROUND_Y
    level.finished = false; level.finishFired = false
    for (t in level.tiles) { t.state = 0; t.timer = 0f; t.flyT = 0f }
    level.particles.clear(); level.gains.clear()
    session.onRestart?.invoke()
}

private fun burst(level: LevelState, x: Float, y: Float, color: Color) {
    val rnd = Random(x.toInt() * 31 + level.time.toInt())
    repeat(12) {
        val angle = rnd.nextFloat() * 6.28f
        val speed = 90f + rnd.nextFloat() * 190f
        level.particles.add(
            ParticleState(
                x, y,
                kotlin.math.cos(angle) * speed,
                kotlin.math.sin(angle) * speed - 120f,
                0.55f + rnd.nextFloat() * 0.3f, 0.85f, color, 3.5f + rnd.nextFloat() * 3.5f
            )
        )
    }
}

private fun DrawScope.drawQuestScene(
    level: LevelState,
    difficulty: QuestDifficulty,
    heroBitmap: ImageBitmap?,
    heroRunBitmaps: List<ImageBitmap?>,
    slimeBitmap: ImageBitmap?,
    mushroomBitmap: ImageBitmap?,
    turtleBitmap: ImageBitmap?,
    textPaint: Paint
) {
    val camX = level.camX
    // sky
    drawRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF7DD3FC), Color(0xFFE0F2FE), Color(0xFFFEF3C7))),
        size = Size(level.viewW, STAGE_H)
    )
    // parallax hills
    drawHillLayer(camX * 0.3f, 392f, 46f, Color(0xFF86EFAC).copy(alpha = 0.55f), level.viewW)
    drawHillLayer(camX * 0.55f, 420f, 34f, Color(0xFF4ADE80).copy(alpha = 0.5f), level.viewW)
    // clouds
    for (i in 0..5) {
        val cx = ((i * 340f + 90f - camX * 0.22f) % (level.viewW + 260f) + level.viewW + 260f) % (level.viewW + 260f) - 130f
        val cy = 52f + (i % 3) * 37f
        drawOval(Color.White.copy(alpha = 0.85f), Offset(cx, cy), Size(96f, 30f))
        drawOval(Color.White.copy(alpha = 0.85f), Offset(cx + 26f, cy - 12f), Size(58f, 26f))
    }
    // ground segments
    for (seg in level.groundSegs) {
        val x0 = seg.start - camX
        val x1 = seg.endInclusive - camX
        if (x1 < 0f || x0 > level.viewW) continue
        drawRect(Color(0xFFB45309), Offset(x0, GROUND_Y + 18f), Size(x1 - x0, STAGE_H - GROUND_Y))
        drawRect(
            brush = Brush.verticalGradient(listOf(Color(0xFF22C55E), Color(0xFF16A34A))),
            topLeft = Offset(x0, GROUND_Y), size = Size(x1 - x0, 20f)
        )
    }
    // platforms
    for (p in level.platforms) {
        val x = p.x - camX
        if (x + p.w < 0f || x > level.viewW) continue
        drawRoundRect(Color(0xFF92400E), Offset(x, p.top + 8f), Size(p.w, 16f), CornerRadius(8f, 8f))
        drawRoundRect(Color(0xFF22C55E), Offset(x, p.top), Size(p.w, 12f), CornerRadius(6f, 6f))
    }
    // flag / castle at level end
    drawFlag(level, camX)
    // tiles
    for (tile in level.tiles) {
        if (tile.state == 2 || tile.state == 4) continue
        var cx = tileCenterX(tile, level, difficulty)
        var cy = tileCenterY(tile, level, difficulty)
        if (tile.state == 1) cx += sin(level.time * 70f) * 5f
        if (tile.state == 3) {
            val targetX = slotCenterX(level, tile.orderIndex)
            val targetY = 44f
            val t = tile.flyT.coerceIn(0f, 1f)
            cx = tile.flyFromX + (targetX + camX - tile.flyFromX) * t
            cy = tile.flyFromY + (targetY - tile.flyFromY) * t
        }
        drawWordTile(cx - camX, cy, tile, level, textPaint, alert = tile.state == 1)
    }
    // enemies
    for (e in level.enemies) {
        val x = e.x - camX
        if (x < -90f || x > level.viewW + 90f) continue
        when (e.kind) {
            1 -> { // mushroom: paces wider, bobs as it walks
                val h = if (e.stunT > 0f) 24f else 56f + sin(level.time * 10f + e.phase) * 2.5f
                if (mushroomBitmap != null) {
                    val w = h * mushroomBitmap.width.toFloat() / mushroomBitmap.height.toFloat()
                    drawImage(mushroomBitmap, dstOffset = IntOffset((x - w / 2f).toInt(), (e.y - h).toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
                } else {
                    drawOval(Color(0xFFEF4444), Offset(x - 28f, e.y - h), Size(56f, h))
                }
            }
            2 -> { // turtle: big and slow; squashes into its shell after a stomp
                val w = 92f
                val fullH = if (turtleBitmap != null) w * turtleBitmap.height.toFloat() / turtleBitmap.width.toFloat() else 64f
                val h = if (e.shellT > 0f) fullH * 0.55f else fullH
                if (turtleBitmap != null) {
                    withTransform({ scale(-e.dir, 1f, Offset(x, e.y)) }) {
                        drawImage(turtleBitmap, dstOffset = IntOffset((x - w / 2f).toInt(), (e.y - h).toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
                    }
                } else {
                    drawRoundRect(Color(0xFF22C55E), Offset(x - w / 2f, e.y - h), Size(w, h), CornerRadius(20f, 20f))
                }
            }
            else -> { // slime
                val squash = 1f + sin(level.time * 9f + e.phase) * 0.06f
                val h = if (e.stunT > 0f) 26f else 52f * squash
                if (slimeBitmap != null) {
                    drawImage(slimeBitmap, dstOffset = IntOffset((x - 31f).toInt(), (e.y - h).toInt()), dstSize = IntSize(62, h.toInt()))
                } else {
                    drawOval(Color(0xFF2DD4BF), Offset(x - 30f, e.y - h), Size(60f, h))
                }
            }
        }
    }
    // hero
    drawHero(level, camX, heroBitmap, heroRunBitmaps)
    // particles
    for (p in level.particles) {
        drawCircle(p.color.copy(alpha = (p.life / p.maxLife).coerceIn(0f, 1f)), p.radius, Offset(p.x - camX, p.y))
    }
    // floating gains
    for (g in level.gains) {
        drawCanvasText(g.text, g.x - camX, g.y, 21f, Color(0xFF047857), textPaint, center = true)
    }
    // HUD: sentence bar + pills
    drawSentenceBar(level, textPaint)
    drawHudPills(level, textPaint)
}

private fun DrawScope.drawHillLayer(offsetX: Float, baseY: Float, amp: Float, color: Color, viewW: Float) {
    val path = Path()
    path.moveTo(0f, STAGE_H)
    var x = -20f
    while (x <= viewW + 20f) {
        val wx = x + offsetX
        val y = baseY - (sin(wx * 0.011f) * 0.5f + 0.5f) * amp - (sin(wx * 0.0043f + 2f) * 0.5f + 0.5f) * amp * 0.6f
        path.lineTo(x, y)
        x += 26f
    }
    path.lineTo(viewW, STAGE_H)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawFlag(level: LevelState, camX: Float) {
    val fx = level.flagX - camX
    if (fx < -160f || fx > level.viewW + 160f) return
    val open = level.nextIndex >= level.tokens.size
    // castle
    drawRoundRect(Color(0xFF94A3B8), Offset(fx + 44f, GROUND_Y - 108f), Size(118f, 108f), CornerRadius(8f, 8f))
    drawRect(Color(0xFF94A3B8), Offset(fx + 44f, GROUND_Y - 128f), Size(26f, 22f))
    drawRect(Color(0xFF94A3B8), Offset(fx + 90f, GROUND_Y - 128f), Size(26f, 22f))
    drawRect(Color(0xFF94A3B8), Offset(fx + 136f, GROUND_Y - 128f), Size(26f, 22f))
    drawRoundRect(Color(0xFF475569), Offset(fx + 88f, GROUND_Y - 52f), Size(30f, 52f), CornerRadius(14f, 14f))
    if (open) {
        drawCircle(Color(0xFFFDE68A).copy(alpha = 0.35f + sin(level.time * 5f) * 0.1f), 92f, Offset(fx + 60f, GROUND_Y - 90f))
    }
    // pole + flag
    drawRect(Color(0xFF64748B), Offset(fx, GROUND_Y - 218f), Size(6f, 218f))
    val wave = if (open) sin(level.time * 6f) * 5f else 0f
    val flagPath = Path()
    flagPath.moveTo(fx + 6f, GROUND_Y - 218f)
    flagPath.lineTo(fx + 62f, GROUND_Y - 202f + wave)
    flagPath.lineTo(fx + 6f, GROUND_Y - 184f)
    flagPath.close()
    drawPath(flagPath, if (open) Color(0xFF059669) else Color(0xFFCBD5E1))
    drawCircle(Color(0xFFF59E0B), 8f, Offset(fx + 3f, GROUND_Y - 222f))
}

private fun DrawScope.slotCenterX(level: LevelState, index: Int): Float {
    val widths = level.tokens.map { maxOf(30f, it.length * 7.2f + 16f) }
    val gap = 5f
    val total = widths.sum() + gap * (level.tokens.size - 1)
    val maxW = 850f
    val shrink = if (total > maxW) maxW / total else 1f
    var x = (level.viewW - total * shrink) / 2f
    for (i in 0 until index) x += widths[i] * shrink + gap * shrink
    return x + widths[index] * shrink / 2f
}

private fun DrawScope.drawWordTile(cx: Float, cy: Float, tile: WordTileState, level: LevelState, textPaint: Paint, alert: Boolean) {
    val w = tile.width
    val h = 54f
    val x = cx - w / 2f
    val y = cy - h / 2f
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFECFDF5))),
        topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(14f, 14f)
    )
    drawRoundRect(
        color = if (alert) Color(0xFFEF4444) else Color(0xFF059669),
        topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(14f, 14f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4f)
    )
    drawCanvasText(tile.word, cx, cy + 2f, 21f, Color(0xFF064E3B), textPaint, center = true)
}

private fun DrawScope.drawHero(level: LevelState, camX: Float, heroBitmap: ImageBitmap?, heroRunBitmaps: List<ImageBitmap?>) {
    val x = level.playerX - camX
    val feet = level.playerY
    val blink = level.invuln > 0f && (level.time * 14f).toInt() % 2 == 0
    if (blink) return
    val running = level.grounded && abs(level.vx) > 20f
    val runFrame = if (running) heroRunBitmaps.getOrNull(((level.runPhase / 6.2832f) * 10f).toInt().mod(10)) else null
    val bmp = runFrame ?: heroBitmap
    val bob = if (runFrame == null && running) abs(sin(level.runPhase)) * 5f else 0f
    val h = if (runFrame != null) 100f else 92f
    if (bmp != null) {
        val aspect = bmp.width.toFloat() / bmp.height.toFloat()
        val w = h * aspect
        withTransform({ scale(level.facing, 1f, Offset(x, feet)) }) {
            drawImage(bmp, dstOffset = IntOffset((x - w / 2f).toInt(), (feet - h - bob).toInt()), dstSize = IntSize(w.toInt(), h.toInt()))
        }
    } else {
        drawCircle(Color(0xFF059669), 26f, Offset(x, feet - 58f - bob))
        drawRoundRect(Color(0xFF0F766E), Offset(x - 20f, feet - 40f - bob), Size(40f, 40f), CornerRadius(12f, 12f))
    }
}

private fun DrawScope.drawSentenceBar(level: LevelState, textPaint: Paint) {
    val widths = level.tokens.map { maxOf(30f, it.length * 7.2f + 16f) }
    val gap = 5f
    val total = widths.sum() + gap * (level.tokens.size - 1)
    val maxW = 850f
    val shrink = if (total > maxW) maxW / total else 1f
    val barW = total * shrink + 24f
    val barX = (level.viewW - barW) / 2f
    drawRoundRect(Color(0xFF064E3B).copy(alpha = 0.82f), Offset(barX, 12f), Size(barW, 58f), CornerRadius(16f, 16f))
    var x = barX + 12f
    for (i in level.tokens.indices) {
        val w = widths[i] * shrink
        val filled = i < level.nextIndex || level.tiles.any { it.orderIndex == i && it.state == 4 }
        val flying = level.tiles.any { it.orderIndex == i && it.state == 3 }
        if (filled && !flying) {
            drawRoundRect(Color(0xFF059669), Offset(x, 22f), Size(w, 38f), CornerRadius(9f, 9f))
            drawCanvasText(level.tokens[i], x + w / 2f, 41f, 15.5f, Color.White, textPaint, center = true)
        } else if (!flying) {
            drawRoundRect(Color.White.copy(alpha = 0.16f), Offset(x, 22f), Size(w, 38f), CornerRadius(9f, 9f))
            val dots = "•".repeat(min(level.tokens[i].length, 6))
            drawCanvasText(dots, x + w / 2f, 41f, 13f, Color.White.copy(alpha = 0.65f), textPaint, center = true)
        }
        x += w + gap * shrink
    }
}

private fun DrawScope.drawHudPills(level: LevelState, textPaint: Paint) {
    // score pill (left, below the bar's left edge area is free at x=14)
    drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(14f, 84f), Size(148f, 40f), CornerRadius(20f, 20f))
    drawCanvasText("⭐ ${level.score}", 88f, 104f, 19f, Color(0xFF92400E), textPaint, center = true)
    // hearts pill
    drawRoundRect(Color.White.copy(alpha = 0.92f), Offset(14f, 132f), Size(118f, 40f), CornerRadius(20f, 20f))
    val hearts = "❤".repeat(maxOf(0, level.hearts)) + "🖤".repeat(maxOf(0, 3 - level.hearts))
    drawCanvasText(hearts, 73f, 152f, 16f, Color(0xFFDC2626), textPaint, center = true)
    // combo pill when active
    if (level.combo >= 2) {
        drawRoundRect(Color(0xFFF59E0B).copy(alpha = 0.95f), Offset(140f, 132f), Size(118f, 40f), CornerRadius(20f, 20f))
        drawCanvasText("🔥 x${level.combo}", 199f, 152f, 17f, Color.White, textPaint, center = true)
    }
}

private fun DrawScope.drawCanvasText(text: String, x: Float, y: Float, sizePx: Float, color: Color, paint: Paint, center: Boolean) {
    paint.textSize = sizePx
    paint.color = android.graphics.Color.argb(
        (color.alpha * 255).toInt(), (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt()
    )
    paint.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
    val baseline = y - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f
    drawContext.canvas.nativeCanvas.drawText(text, x, baseline, paint)
}

/** Loads a base64-encoded PNG from assets (the connector cannot ship raw binaries). */
fun loadQuestBitmap(context: android.content.Context, asset: String): ImageBitmap? = try {
    val b64 = context.assets.open(asset).bufferedReader().readText().replace("\\s".toRegex(), "")
    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
} catch (e: Exception) {
    null
}

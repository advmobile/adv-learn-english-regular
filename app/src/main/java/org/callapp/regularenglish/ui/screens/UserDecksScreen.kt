package org.callapp.regularenglish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.callapp.regularenglish.R
import org.callapp.regularenglish.data.local.dao.DeckWithCount
import org.callapp.regularenglish.data.local.entity.UserCardEntity
import org.callapp.regularenglish.data.repository.LearningAnalyticsRepository
import org.callapp.regularenglish.data.repository.UserContentRepository
import kotlinx.coroutines.launch

/**
 * My Decks: learner-created content (flagship layer 1). Decks/cards are
 * local-first; every learning mode binds to the same card contract.
 * [sharedText] arrives from ACTION_SEND / ACTION_PROCESS_TEXT and opens
 * the quick-add flow prefilled.
 *
 * Stitch restyle (2026-12-28): off-white lavender page, violet primary,
 * rotating pastel deck tints, 24dp cards, white icon tiles, pill chips,
 * thin progress bars. UI only — data, callbacks and the four add methods
 * (quick add, paste import, saved-from-content, shared text) unchanged.
 * Tile heights are min-heights so text never clips on device.
 */

private val DeckPillShape = RoundedCornerShape(50)
private val DeckEmojis = listOf("🗂", "📚", "💬", "✈️", "💼", "🌿")

/** Stable pastel per deck, so list card and detail header match. */
private fun deckTint(id: Long): Color =
    Pastels[Math.floorMod(id, Pastels.size.toLong()).toInt()]

private fun deckEmoji(id: Long): String =
    DeckEmojis[Math.floorMod(id, DeckEmojis.size.toLong()).toInt()]

@Composable
private fun DeckBackButton(onBack: () -> Unit) {
    Surface(
        onClick = onBack, shape = CircleShape, color = SurfaceWhite,
        shadowElevation = 3.dp, modifier = Modifier.size(48.dp)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("←", color = Primary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
}

/** Prominent violet pill primary action. */
@Composable
private fun VioletButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 54.dp),
        shape = DeckPillShape,
        colors = ButtonDefaults.buttonColors(containerColor = Primary),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
    ) { Text(text, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp) }
}

@Composable
private fun DeckTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, singleLine = singleLine,
        label = { Text(label) },
        shape = ControlShape,
        modifier = modifier.fillMaxWidth()
    )
}

/** Dialog title: pastel icon tile + bold ink label. */
@Composable
private fun DeckDialogTitle(icon: String, text: String, tint: Color = PastelLavender) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(42.dp), shape = ControlShape, color = tint) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(icon, fontSize = 20.sp)
            }
        }
        Text(
            text, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}

/** Friendly empty state: pastel card, white circle glyph, centred copy. */
@Composable
private fun DeckEmptyState(icon: String, text: String, tint: Color, content: @Composable () -> Unit = {}) {
    Surface(Modifier.fillMaxWidth(), shape = AppCardShape, color = tint) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(shape = CircleShape, color = SurfaceWhite, modifier = Modifier.size(76.dp)) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(icon, fontSize = 36.sp)
                }
            }
            Text(
                text, color = Ink, fontSize = 15.sp, lineHeight = 21.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp)
            )
            content()
        }
    }
}

@Composable
fun UserDecksScreen(
    repository: UserContentRepository,
    onBack: () -> Unit,
    onOpenDeck: (Long, String) -> Unit,
    sharedText: String? = null,
    onSharedConsumed: () -> Unit = {}
) {
    val decks by repository.observeDecks().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    var sharedHandled by remember { mutableStateOf<String?>(null) }
    var pendingShared by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank() && sharedText != sharedHandled) {
            sharedHandled = sharedText
            pendingShared = sharedText
        }
    }

    AppPage(showBanner = false) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeckBackButton(onBack)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(stringResource(R.string.my_decks), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
                        Text(
                            stringResource(R.string.my_decks_subtitle), color = MutedInk, fontSize = 13.sp,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                    if (decks.isNotEmpty()) {
                        StitchPill("${decks.size}", PastelLavender, Primary)
                    }
                }
            }
            if (decks.isEmpty()) {
                item {
                    DeckEmptyState("📚", stringResource(R.string.decks_empty), PastelLavender) {
                        VioletButton(
                            "＋  ${stringResource(R.string.deck_create)}",
                            Modifier.fillMaxWidth().padding(top = 20.dp)
                        ) { showCreate = true }
                    }
                }
            } else {
                item {
                    VioletButton(
                        "＋  ${stringResource(R.string.deck_create)}",
                        Modifier.fillMaxWidth()
                    ) { showCreate = true }
                }
                item {
                    // Real totals across the learner's own decks.
                    val totalCards = decks.sumOf { it.cardCount }
                    val totalMastered = decks.sumOf { it.masteredCount }
                    Box(
                        Modifier.fillMaxWidth()
                            .background(Brush.linearGradient(listOf(PastelLavender, PastelRose)), AppCardShape)
                            .padding(18.dp)
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Your collection", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                                StitchPill("★ $totalMastered mastered")
                            }
                            Text(
                                stringResource(R.string.deck_counts, totalCards, totalMastered),
                                color = MutedInk, fontSize = 12.5.sp,
                                modifier = Modifier.padding(top = 3.dp, bottom = 10.dp)
                            )
                            StitchProgress(if (totalCards == 0) 0f else totalMastered.toFloat() / totalCards)
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Your decks", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, modifier = Modifier.weight(1f))
                        StitchPill("${decks.size}", SurfaceWhite, MutedInk)
                    }
                }
            }
            items(decks, key = { it.id }) { deck ->
                val fraction = if (deck.cardCount == 0) 0f else deck.masteredCount.toFloat() / deck.cardCount
                Surface(
                    onClick = { onOpenDeck(deck.id, deck.name) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 108.dp),
                    shape = AppCardShape, color = deckTint(deck.id), shadowElevation = 2.dp
                ) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(Modifier.size(52.dp), shape = ControlShape, color = SurfaceWhite) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(deckEmoji(deck.id), fontSize = 25.sp)
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(deck.name, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, lineHeight = 21.sp)
                                Text(
                                    stringResource(R.string.deck_counts, deck.cardCount, deck.masteredCount),
                                    color = MutedInk, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            Surface(shape = CircleShape, color = SurfaceWhite, modifier = Modifier.size(34.dp)) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("›", color = Primary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                        Row(
                            Modifier.padding(top = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f)) { StitchProgress(fraction) }
                            Text(
                                "  ${(fraction * 100).toInt()}%",
                                color = MutedInk, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            shape = AppCardShape, containerColor = SurfaceWhite,
            title = { DeckDialogTitle("🗂", stringResource(R.string.deck_create)) },
            text = {
                DeckTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = stringResource(R.string.deck_name_hint)
                )
            },
            confirmButton = {
                VioletButton(stringResource(R.string.save), enabled = name.isNotBlank()) {
                    scope.launch {
                        val id = repository.createDeck(name)
                        showCreate = false
                        onOpenDeck(id, name.trim())
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) {
                    Text(stringResource(R.string.cancel), color = MutedInk, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    pendingShared?.let { text ->
        SharedTextDialog(
            repository = repository,
            decks = decks,
            sharedText = text,
            onDismiss = { pendingShared = null; onSharedConsumed() },
            onSaved = { deckId, deckName ->
                pendingShared = null
                onSharedConsumed()
                onOpenDeck(deckId, deckName)
            }
        )
    }
}

/** Quick-add from text shared by another app: pick deck, edit, save. */
@Composable
private fun SharedTextDialog(
    repository: UserContentRepository,
    decks: List<DeckWithCount>,
    sharedText: String,
    onDismiss: () -> Unit,
    onSaved: (Long, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val parsed = remember(sharedText) { UserContentRepository.parsePaste(sharedText).cards.firstOrNull() }
    var english by remember { mutableStateOf(parsed?.english ?: sharedText.trim()) }
    var meaning by remember { mutableStateOf(parsed?.meaning ?: "") }
    var selectedDeckId by remember(decks) { mutableStateOf(decks.firstOrNull()?.id) }
    var newDeckName by remember { mutableStateOf("") }

    LaunchedEffect(english) {
        if (meaning.isBlank() && english.isNotBlank()) {
            repository.suggest(english)?.let { meaning = it.meaning }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppCardShape, containerColor = SurfaceWhite,
        title = { DeckDialogTitle("🔖", stringResource(R.string.deck_add_card), PastelMint) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DeckTextField(
                    value = english, onValueChange = { english = it },
                    label = stringResource(R.string.card_english_hint)
                )
                DeckTextField(
                    value = meaning, onValueChange = { meaning = it },
                    label = stringResource(R.string.card_meaning_hint)
                )
                decks.forEach { deck ->
                    val selected = selectedDeckId == deck.id
                    Surface(
                        onClick = { selectedDeckId = deck.id },
                        shape = ControlShape,
                        color = if (selected) Primary else deckTint(deck.id),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(deckEmoji(deck.id), fontSize = 17.sp)
                            Text(
                                deck.name,
                                color = if (selected) SurfaceWhite else Ink,
                                fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                modifier = Modifier.weight(1f).padding(start = 10.dp)
                            )
                            if (selected) {
                                Text("✓", color = SurfaceWhite, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                            } else {
                                StitchPill("${deck.cardCount}")
                            }
                        }
                    }
                }
                DeckTextField(
                    value = newDeckName, onValueChange = { newDeckName = it }, singleLine = true,
                    label = stringResource(R.string.deck_new_name_hint)
                )
            }
        },
        confirmButton = {
            VioletButton(
                stringResource(R.string.save),
                enabled = english.isNotBlank() && (selectedDeckId != null || newDeckName.isNotBlank())
            ) {
                scope.launch {
                    val deckId: Long
                    val deckName: String
                    if (newDeckName.isNotBlank()) {
                        deckName = newDeckName.trim()
                        deckId = repository.createDeck(deckName)
                    } else {
                        deckId = selectedDeckId!!
                        deckName = decks.firstOrNull { it.id == deckId }?.name ?: ""
                    }
                    repository.addCard(deckId, english, meaning, source = UserContentRepository.SOURCE_SHARED)
                    onSaved(deckId, deckName)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = MutedInk, fontWeight = FontWeight.Bold)
            }
        }
    )
}

/**
 * Deck picker used by save-from-content (lesson screens). Includes inline
 * new-deck creation so saving never dead-ends.
 */
@Composable
fun DeckPickerDialog(
    repository: UserContentRepository,
    onDismiss: () -> Unit,
    onPick: (Long, String) -> Unit
) {
    val decks by repository.observeDecks().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var newDeckName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppCardShape, containerColor = SurfaceWhite,
        title = { DeckDialogTitle("🔖", stringResource(R.string.deck_save_to), PastelRose) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                decks.forEach { deck ->
                    Surface(
                        onClick = { onPick(deck.id, deck.name) },
                        shape = ControlShape, color = deckTint(deck.id),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(Modifier.size(36.dp), shape = RoundedCornerShape(12.dp), color = SurfaceWhite) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(deckEmoji(deck.id), fontSize = 17.sp)
                                }
                            }
                            Text(
                                deck.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 14.5.sp,
                                modifier = Modifier.weight(1f).padding(start = 11.dp)
                            )
                            StitchPill("${deck.cardCount}")
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeckTextField(
                        value = newDeckName, onValueChange = { newDeckName = it }, singleLine = true,
                        label = stringResource(R.string.deck_new_name_hint),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        onClick = {
                            if (newDeckName.isNotBlank()) {
                                scope.launch {
                                    val name = newDeckName.trim()
                                    onPick(repository.createDeck(name), name)
                                }
                            }
                        },
                        shape = CircleShape,
                        color = if (newDeckName.isNotBlank()) Primary else PastelLavender,
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "＋",
                                color = if (newDeckName.isNotBlank()) SurfaceWhite else MutedInk,
                                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = MutedInk, fontWeight = FontWeight.Bold)
            }
        }
    )
}

/** Deck detail: cards, add methods, learn actions. */
@Composable
fun UserDeckDetailScreen(
    repository: UserContentRepository,
    deckId: Long,
    deckName: String,
    onBack: () -> Unit,
    onLearn: (String) -> Unit,
    onSpeakDeck: () -> Unit
) {
    val deck by repository.observeDeck(deckId).collectAsState(initial = null)
    val cards by repository.observeCards(deckId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<UserCardEntity?>(null) }
    var confirmDeleteDeck by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val mastered = cards.count { it.mastery >= 2 }
    val fraction = if (cards.isEmpty()) 0f else mastered.toFloat() / cards.size

    AppPage(showBanner = false) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                // Slim top bar only; name/counts live in the header card below.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeckBackButton(onBack)
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = { confirmDeleteDeck = true },
                        shape = CircleShape, color = ErrorSoft, modifier = Modifier.size(48.dp)
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("🗑", fontSize = 17.sp)
                        }
                    }
                }
            }
            item {
                // Header card in this deck's pastel, matching its list card.
                Surface(
                    Modifier.fillMaxWidth().heightIn(min = 112.dp),
                    shape = AppCardShape, color = deckTint(deckId), shadowElevation = 2.dp
                ) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(Modifier.size(52.dp), shape = ControlShape, color = SurfaceWhite) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(deckEmoji(deckId), fontSize = 25.sp)
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(deck?.name ?: deckName, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 22.sp)
                                Text(
                                    stringResource(R.string.deck_counts, cards.size, mastered),
                                    color = MutedInk, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            StitchPill("${(fraction * 100).toInt()}%")
                        }
                        Box(Modifier.padding(top = 14.dp)) { StitchProgress(fraction) }
                    }
                }
            }
            notice?.let { text ->
                item {
                    Surface(Modifier.fillMaxWidth(), shape = ControlShape, color = PastelMint) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("✓", color = Success, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                            Text(
                                text, color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.5.sp,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            }
            if (cards.isNotEmpty()) {
                item {
                    Text("Learn this deck", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DeckAction("🎴", stringResource(R.string.flashcard), "Flip & rate", PastelLavender, Modifier.weight(1f)) { onLearn("flashcard") }
                        DeckAction("🧪", stringResource(R.string.quiz), "4 choices", PastelSky, Modifier.weight(1f)) { onLearn("quiz") }
                        DeckAction("🎙", stringResource(R.string.speaking), "Read aloud", PastelRose, Modifier.weight(1f)) { onSpeakDeck() }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VioletButton(
                        "＋ ${stringResource(R.string.deck_add_card)}",
                        Modifier.weight(1f)
                    ) { showAdd = true }
                    Surface(
                        onClick = { showPaste = true },
                        modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                        shape = DeckPillShape, color = SurfaceWhite, shadowElevation = 3.dp
                    ) {
                        Box(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "📋 ${stringResource(R.string.deck_paste_list)}",
                                color = Primary, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
            if (cards.isEmpty()) {
                item {
                    DeckEmptyState("🗂", stringResource(R.string.deck_cards_empty), PastelSky)
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Cards", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, modifier = Modifier.weight(1f))
                        StitchPill("${cards.size}", SurfaceWhite, MutedInk)
                    }
                }
            }
            items(cards, key = { it.id }) { card ->
                Surface(
                    onClick = { editing = card },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
                    shape = AppCardShape, color = SurfaceWhite, shadowElevation = 2.dp
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(Modifier.size(44.dp), shape = ControlShape, color = deckTint(card.id)) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    card.english.trim().take(1).uppercase().ifBlank { "?" },
                                    color = Primary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp
                                )
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 13.dp)) {
                            Text(card.english, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
                            if (card.meaning.isNotBlank()) {
                                Text(card.meaning, color = MutedInk, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                            if (!card.phonetic.isNullOrBlank()) {
                                Text(card.phonetic, color = Primary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        MasteryChip(card.mastery)
                    }
                }
            }
        }
    }

    if (showAdd) {
        CardEditDialog(
            repository = repository,
            initial = null,
            onDismiss = { showAdd = false },
            onSave = { english, meaning, phonetic ->
                scope.launch {
                    repository.addCard(deckId, english, meaning, phonetic)
                    showAdd = false
                }
            }
        )
    }
    editing?.let { card ->
        CardEditDialog(
            repository = repository,
            initial = card,
            onDismiss = { editing = null },
            onSave = { english, meaning, phonetic ->
                scope.launch {
                    repository.updateCard(card.copy(english = english, meaning = meaning, phonetic = phonetic))
                    editing = null
                }
            },
            onDelete = {
                scope.launch {
                    repository.deleteCard(card.id)
                    editing = null
                }
            }
        )
    }
    if (showPaste) {
        PasteImportDialog(
            onDismiss = { showPaste = false },
            onImport = { parsed ->
                scope.launch {
                    val added = repository.importCards(deckId, parsed.cards)
                    showPaste = false
                    notice = "+$added cards imported"
                }
            }
        )
    }
    if (confirmDeleteDeck) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDeck = false },
            shape = AppCardShape, containerColor = SurfaceWhite,
            title = { DeckDialogTitle("🗑", stringResource(R.string.deck_delete_title), ErrorSoft) },
            text = {
                Text(
                    stringResource(R.string.deck_delete_body),
                    color = MutedInk, fontSize = 14.sp, lineHeight = 20.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repository.deleteDeck(deckId)
                            confirmDeleteDeck = false
                            onBack()
                        }
                    },
                    modifier = Modifier.heightIn(min = 50.dp),
                    shape = DeckPillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Error)
                ) { Text(stringResource(R.string.delete), fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteDeck = false }) {
                    Text(stringResource(R.string.cancel), color = MutedInk, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/** Mastery pill: mastered / in review / new, from the real mastery value. */
@Composable
private fun MasteryChip(mastery: Int) {
    when {
        mastery >= 2 -> StitchPill("★ Mastered", PastelMint, Success)
        mastery == 1 -> StitchPill("↻ Review", PastelButter, AmberText)
        else -> StitchPill("• New", PastelLavender, Primary)
    }
}

@Composable
private fun DeckAction(icon: String, label: String, subtitle: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 118.dp),
        shape = AppCardShape, color = tint, shadowElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Surface(Modifier.size(40.dp), shape = RoundedCornerShape(13.dp), color = SurfaceWhite) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(icon, fontSize = 19.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(label, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, lineHeight = 17.sp)
            Text(subtitle, color = MutedInk, fontSize = 11.5.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** Add/edit one card. Quick-add: typing English auto-fills meaning+IPA. */
@Composable
private fun CardEditDialog(
    repository: UserContentRepository,
    initial: UserCardEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String?) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var english by remember { mutableStateOf(initial?.english ?: "") }
    var meaning by remember { mutableStateOf(initial?.meaning ?: "") }
    var phonetic by remember { mutableStateOf(initial?.phonetic ?: "") }
    var autoFilled by remember { mutableStateOf(false) }

    LaunchedEffect(english) {
        // Auto-fill only into empty fields, never overwrite the learner.
        if (english.isNotBlank() && meaning.isBlank()) {
            repository.suggest(english)?.let { suggestion ->
                meaning = suggestion.meaning
                if (phonetic.isBlank()) phonetic = suggestion.phonetic ?: ""
                autoFilled = true
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppCardShape, containerColor = SurfaceWhite,
        title = {
            DeckDialogTitle(
                if (initial == null) "＋" else "✏️",
                stringResource(if (initial == null) R.string.deck_add_card else R.string.card_edit),
                if (initial == null) PastelLavender else PastelButter
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DeckTextField(
                    value = english, onValueChange = { english = it },
                    label = stringResource(R.string.card_english_hint)
                )
                DeckTextField(
                    value = meaning, onValueChange = { meaning = it; autoFilled = false },
                    label = stringResource(R.string.card_meaning_hint)
                )
                DeckTextField(
                    value = phonetic, onValueChange = { phonetic = it }, singleLine = true,
                    label = stringResource(R.string.card_phonetic_hint)
                )
                if (autoFilled) {
                    Surface(shape = ControlShape, color = PastelMint, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.card_autofilled),
                            color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, lineHeight = 17.sp,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)
                        )
                    }
                }
                if (initial != null) {
                    Row { MasteryChip(initial.mastery) }
                }
            }
        },
        confirmButton = {
            VioletButton(stringResource(R.string.save), enabled = english.isNotBlank()) {
                onSave(english, meaning, phonetic.ifBlank { null })
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.delete), color = Error, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel), color = MutedInk, fontWeight = FontWeight.Bold)
                }
            }
        }
    )
}

/** Paste a multiline list, preview parse, bulk import. */
@Composable
private fun PasteImportDialog(
    onDismiss: () -> Unit,
    onImport: (org.callapp.regularenglish.data.repository.PasteParseResult) -> Unit
) {
    var text by remember { mutableStateOf("") }
    val parsed = remember(text) { UserContentRepository.parsePaste(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = AppCardShape, containerColor = SurfaceWhite,
        title = { DeckDialogTitle("📋", stringResource(R.string.deck_paste_list), PastelPeach) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.deck_paste_hint),
                    color = MutedInk, fontSize = 13.sp, lineHeight = 18.sp
                )
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    placeholder = { Text("apple - táo\nThank you - Cảm ơn") },
                    shape = ControlShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp)
                )
                if (text.isNotBlank()) {
                    Surface(shape = ControlShape, color = PastelMint, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.deck_paste_preview, parsed.cards.size, parsed.skippedLines),
                                    color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                StitchPill("${parsed.cards.size}")
                            }
                            parsed.cards.take(3).forEach { card ->
                                Surface(shape = RoundedCornerShape(12.dp), color = SurfaceWhite, modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(card.english, color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        if (card.meaning.isNotBlank()) {
                                            Text(
                                                "  —  ${card.meaning}", color = MutedInk, fontSize = 13.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            VioletButton(
                stringResource(R.string.deck_import_count, parsed.cards.size),
                enabled = parsed.cards.isNotEmpty()
            ) { onImport(parsed) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = MutedInk, fontWeight = FontWeight.Bold)
            }
        }
    )
}

/**
 * Learn a deck: flashcards (flip + rate) or 4-choice meaning quiz.
 * Ratings/answers update card mastery; XP/streak via analytics like
 * other activities. Wrong quiz answers set mastery=review on the card
 * itself (never phrase_progress — different id space).
 */
@Composable
fun DeckLearnScreen(
    repository: UserContentRepository,
    analyticsRepository: LearningAnalyticsRepository,
    deckId: Long,
    deckName: String,
    mode: String,
    onBack: () -> Unit
) {
    val cards by repository.observeCards(deckId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<List<UserCardEntity>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var correctCount by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }

    LaunchedEffect(cards) {
        if (session.isEmpty() && cards.isNotEmpty()) {
            // Review-due cards first, then new, then mastered.
            session = cards.sortedBy { it.mastery }.shuffled()
                .sortedBy { it.mastery }
            index = 0
        }
    }
    val card = session.getOrNull(index)

    fun advance() {
        flipped = false
        selected = null
        if (index >= session.lastIndex) {
            finished = true
            scope.launch { analyticsRepository.recordStudy(2, correctCount * 2) }
        } else {
            index++
        }
    }

    AppPage(showBanner = false) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeckBackButton(onBack)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(deckName, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 26.sp)
                    Text(
                        stringResource(if (mode == "quiz") R.string.quiz else R.string.flashcard),
                        color = MutedInk, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (session.isNotEmpty() && !finished) {
                    StitchPill("${index + 1}/${session.size}", PastelButter, AmberText)
                }
            }
            if (session.isNotEmpty() && !finished) {
                StitchProgress(
                    (index + 1).toFloat() / session.size,
                    track = PastelLavender
                )
            }

            when {
                cards.isEmpty() -> DeckEmptyState(
                    "🗂", stringResource(R.string.deck_cards_empty), PastelSky
                )
                finished -> Surface(
                    Modifier.fillMaxWidth(), shape = AppCardShape, color = PastelMint
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(shape = CircleShape, color = SurfaceWhite, modifier = Modifier.size(76.dp)) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("🎉", fontSize = 36.sp)
                            }
                        }
                        Text(
                            stringResource(R.string.deck_learn_done, correctCount, session.size),
                            color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, lineHeight = 25.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp)
                        )
                        VioletButton(
                            stringResource(R.string.done),
                            Modifier.fillMaxWidth().padding(top = 20.dp)
                        ) { onBack() }
                    }
                }
                card == null -> Spacer(Modifier.height(40.dp))
                mode == "quiz" -> {
                    val options = remember(card.id, session) {
                        val distractors = session
                            .filter { it.id != card.id && it.meaning.isNotBlank() && it.meaning != card.meaning }
                            .map { it.meaning }.distinct().shuffled().take(3)
                        (listOf(card.meaning) + distractors).shuffled()
                    }
                    Surface(
                        Modifier.fillMaxWidth().heightIn(min = 150.dp),
                        shape = AppCardShape, color = PastelSky, shadowElevation = 2.dp
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            StitchPill(stringResource(R.string.quiz_meaning_question))
                            Text(
                                card.english, color = Ink, fontWeight = FontWeight.ExtraBold,
                                fontSize = 26.sp, lineHeight = 32.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                            if (!card.phonetic.isNullOrBlank()) {
                                Text(card.phonetic, color = Primary, fontSize = 13.5.sp, modifier = Modifier.padding(top = 5.dp))
                            }
                        }
                    }
                    options.forEachIndexed { optionIndex, option ->
                        val isAnswer = option == card.meaning
                        val isSelected = selected == option
                        Surface(
                            onClick = {
                                if (selected == null) {
                                    selected = option
                                    val correct = isAnswer
                                    if (correct) correctCount++
                                    scope.launch {
                                        repository.setMastery(card.id, if (correct) 2 else 1)
                                        if (correct) analyticsRepository.recordReview()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                            shape = AppCardShape,
                            color = when {
                                selected == null -> SurfaceWhite
                                isAnswer -> PastelMint
                                isSelected -> ErrorSoft
                                else -> SurfaceWhite
                            },
                            shadowElevation = 2.dp
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(Modifier.size(34.dp), shape = CircleShape, color = Pastels[optionIndex % Pastels.size]) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            "${'A' + optionIndex}", color = Primary,
                                            fontWeight = FontWeight.ExtraBold, fontSize = 14.sp
                                        )
                                    }
                                }
                                Text(
                                    option, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    modifier = Modifier.weight(1f).padding(start = 12.dp)
                                )
                                if (selected != null && isAnswer) {
                                    Text("✓", color = Success, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                } else if (selected != null && isSelected) {
                                    Text("✕", color = Error, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                }
                            }
                        }
                    }
                    if (selected != null) {
                        VioletButton(
                            stringResource(R.string.speaking_next),
                            Modifier.fillMaxWidth()
                        ) { advance() }
                    }
                }
                else -> {
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 320.dp)
                            .background(
                                Brush.linearGradient(
                                    if (flipped) listOf(PastelMint, PastelSky)
                                    else listOf(PastelLavender, PastelRose)
                                ),
                                AppCardShape
                            )
                            .clickable { flipped = !flipped }
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            StitchPill(
                                if (flipped) "Meaning" else "English",
                                SurfaceWhite, Primary
                            )
                            Text(
                                if (flipped) card.meaning.ifBlank { "—" } else card.english,
                                color = Ink, fontSize = 28.sp, lineHeight = 34.sp,
                                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 14.dp)
                            )
                            if (!flipped && !card.phonetic.isNullOrBlank()) {
                                Text(card.phonetic, color = Primary, fontSize = 14.5.sp, modifier = Modifier.padding(top = 8.dp))
                            }
                            Text(
                                stringResource(if (flipped) R.string.card_rate_hint else R.string.card_tap_reveal),
                                color = MutedInk, fontSize = 12.5.sp, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 18.dp)
                            )
                        }
                    }
                    if (flipped) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                onClick = {
                                    scope.launch { repository.setMastery(card.id, 1) }
                                    advance()
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = DeckPillShape, color = SurfaceWhite, shadowElevation = 3.dp
                            ) {
                                Box(
                                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 15.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "↻ ${stringResource(R.string.card_again)}",
                                        color = AmberText, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    correctCount++
                                    scope.launch {
                                        repository.setMastery(card.id, 2)
                                        analyticsRepository.recordReview()
                                    }
                                    advance()
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                                shape = DeckPillShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Success),
                                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
                            ) {
                                Text(
                                    "✓ ${stringResource(R.string.card_remembered)}",
                                    fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

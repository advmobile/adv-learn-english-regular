package org.callapp.regularenglish.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.callapp.regularenglish.config.AppConfig
import org.callapp.regularenglish.data.local.AppDatabase
import org.callapp.regularenglish.data.local.dao.DeckWithCount
import org.callapp.regularenglish.data.local.entity.UserCardEntity
import org.callapp.regularenglish.data.local.entity.UserDeckEntity
import javax.inject.Inject
import javax.inject.Singleton

/** Auto-suggested meaning/phonetic for quick-add, from synced content. */
data class CardSuggestion(val meaning: String, val phonetic: String?)

/** One parsed line from a pasted list. */
data class ParsedCard(val english: String, val meaning: String)

data class PasteParseResult(val cards: List<ParsedCard>, val skippedLines: Int)

/**
 * User content platform, layer 1: learner-created decks/cards, local-first.
 *
 * Every learning feature binds to the same card contract (english + meaning
 * + optional phonetic) regardless of where content came from — API sync,
 * manual add, paste import, saved from a lesson, or shared from another
 * app. Mastery is stored on the card itself, never in phrase_progress,
 * whose id space belongs to synced phrases/words.
 */
@Singleton
class UserContentRepository @Inject constructor(
    private val db: AppDatabase,
    private val languageSettings: LanguageSettingsRepository
) {
    private val dao get() = db.userContentDao()

    fun observeDecks(): Flow<List<DeckWithCount>> = dao.observeDecksWithCount()

    fun observeDeck(id: Long): Flow<UserDeckEntity?> = dao.observeDeck(id)

    fun observeCards(deckId: Long): Flow<List<UserCardEntity>> = dao.observeCards(deckId)

    suspend fun cardsOnce(deckId: Long): List<UserCardEntity> = withContext(Dispatchers.IO) {
        dao.cardsOnce(deckId)
    }

    suspend fun createDeck(name: String): Long = withContext(Dispatchers.IO) {
        dao.insertDeck(UserDeckEntity(name = name.trim(), createdAt = System.currentTimeMillis()))
    }

    suspend fun renameDeck(deck: UserDeckEntity, name: String) = withContext(Dispatchers.IO) {
        dao.updateDeck(deck.copy(name = name.trim()))
    }

    suspend fun deleteDeck(id: Long) = withContext(Dispatchers.IO) { dao.deleteDeck(id) }

    suspend fun addCard(
        deckId: Long,
        english: String,
        meaning: String,
        phonetic: String? = null,
        source: String = SOURCE_MANUAL
    ): Long = withContext(Dispatchers.IO) {
        dao.insertCard(
            UserCardEntity(
                deckId = deckId,
                english = english.trim(),
                meaning = meaning.trim(),
                phonetic = phonetic?.trim()?.ifBlank { null },
                source = source,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateCard(card: UserCardEntity) = withContext(Dispatchers.IO) {
        dao.updateCard(
            card.copy(
                english = card.english.trim(),
                meaning = card.meaning.trim(),
                phonetic = card.phonetic?.trim()?.ifBlank { null }
            )
        )
    }

    suspend fun deleteCard(id: Long) = withContext(Dispatchers.IO) { dao.deleteCard(id) }

    /** mastery: 0 new, 1 review (wrong/again), 2 mastered. */
    suspend fun setMastery(cardId: Long, mastery: Int) = withContext(Dispatchers.IO) {
        dao.setMastery(cardId, mastery.coerceIn(0, 2))
    }

    suspend fun importCards(deckId: Long, cards: List<ParsedCard>, source: String = SOURCE_PASTE): Int =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val existing = dao.cardsOnce(deckId).map { it.english.lowercase() }.toSet()
            val fresh = cards
                .filter { it.english.isNotBlank() && it.english.lowercase() !in existing }
                .distinctBy { it.english.lowercase() }
                .mapIndexed { i, c ->
                    UserCardEntity(
                        deckId = deckId,
                        english = c.english.trim(),
                        meaning = c.meaning.trim(),
                        source = source,
                        createdAt = now + i
                    )
                }
            if (fresh.isNotEmpty()) dao.insertCards(fresh)
            fresh.size
        }

    /**
     * Quick-add auto-fill: look the typed English up in already-synced
     * words first (meaning + IPA), then phrases (meaning). Local only —
     * no API call while adding.
     */
    suspend fun suggest(english: String): CardSuggestion? = withContext(Dispatchers.IO) {
        val query = english.trim().lowercase()
        if (query.isBlank()) return@withContext null
        val language = languageSettings.current()
        val row = db.vocabularyDao().observeAll(language).first()
            .firstOrNull { it.word.trim().lowercase() == query }
        if (row != null && row.meaning.isNotBlank()) {
            return@withContext CardSuggestion(row.meaning.trim(), row.ipa.trim().ifBlank { null })
        }
        return@withContext null
    }

    companion object {
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_PASTE = "paste"
        const val SOURCE_SAVED = "saved"
        const val SOURCE_SHARED = "shared"
        const val SAVED_DECK_NAME = "Saved"

        /**
         * Parse a pasted list. Accepted separators per line, in priority
         * order: tab, " - ", " – ", " : ", comma, semicolon. Lines without
         * a separator are kept as English-only cards (meaning blank, filled
         * later by quick-add suggestion or edit) unless blank. Duplicate
         * English lines collapse to the first occurrence.
         */
        fun parsePaste(text: String): PasteParseResult {
            val cards = mutableListOf<ParsedCard>()
            val seen = mutableSetOf<String>()
            var skipped = 0
            for (raw in text.lines()) {
                val line = raw.trim().trimStart('-', '•', '*', ' ').trim()
                if (line.isBlank()) continue
                val sep = listOf("\t", " - ", " – ", " — ", " : ", ";", ",")
                    .firstOrNull { line.contains(it) }
                val english: String
                val meaning: String
                if (sep == null) {
                    english = line
                    meaning = ""
                } else {
                    val idx = line.indexOf(sep)
                    english = line.substring(0, idx).trim()
                    meaning = line.substring(idx + sep.length).trim()
                }
                if (english.isBlank()) {
                    skipped++
                    continue
                }
                if (!seen.add(english.lowercase())) {
                    skipped++
                    continue
                }
                cards.add(ParsedCard(english, meaning))
            }
            return PasteParseResult(cards, skipped)
        }
    }
}

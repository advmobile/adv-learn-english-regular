package org.callapp.regularenglish.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import org.callapp.regularenglish.data.local.entity.UserCardEntity
import org.callapp.regularenglish.data.local.entity.UserDeckEntity

/** Deck row with live card counts for the deck list. */
data class DeckWithCount(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val cardCount: Int,
    val masteredCount: Int
)

@Dao
interface UserContentDao {
    @Query(
        "SELECT d.id AS id, d.name AS name, d.created_at AS createdAt, " +
            "COUNT(c.id) AS cardCount, " +
            "COALESCE(SUM(CASE WHEN c.mastery >= 2 THEN 1 ELSE 0 END), 0) AS masteredCount " +
            "FROM user_deck d LEFT JOIN user_card c ON c.deck_id = d.id " +
            "GROUP BY d.id ORDER BY d.created_at DESC"
    )
    fun observeDecksWithCount(): Flow<List<DeckWithCount>>

    @Query("SELECT * FROM user_deck WHERE id = :id LIMIT 1")
    fun observeDeck(id: Long): Flow<UserDeckEntity?>

    @Query("SELECT * FROM user_card WHERE deck_id = :deckId ORDER BY created_at DESC")
    fun observeCards(deckId: Long): Flow<List<UserCardEntity>>

    @Query("SELECT * FROM user_card WHERE deck_id = :deckId ORDER BY created_at DESC")
    fun cardsOnce(deckId: Long): List<UserCardEntity>

    @Insert
    fun insertDeck(deck: UserDeckEntity): Long

    @Update
    fun updateDeck(deck: UserDeckEntity): Int

    @Query("DELETE FROM user_deck WHERE id = :id")
    fun deleteDeck(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertCard(card: UserCardEntity): Long

    @Insert
    fun insertCards(cards: List<UserCardEntity>): List<Long>

    @Update
    fun updateCard(card: UserCardEntity): Int

    @Query("DELETE FROM user_card WHERE id = :id")
    fun deleteCard(id: Long): Int

    @Query("UPDATE user_card SET mastery = :mastery WHERE id = :id")
    fun setMastery(id: Long, mastery: Int): Int
}

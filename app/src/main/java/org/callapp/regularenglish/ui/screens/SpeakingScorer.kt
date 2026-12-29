package org.callapp.regularenglish.ui.screens

import java.util.Locale

/** One target word and whether the learner said it (in order). */
internal data class SpeakingWordState(val word: String, val correct: Boolean)

internal data class SpeakingResult(
    val score: Int,
    val heard: String,
    val words: List<SpeakingWordState>,
    val extraWords: List<String>
)

/** Score at/above which a spoken line counts as success. */
internal const val SPEAKING_SUCCESS_SCORE = 80

internal fun normalizeSpeakingWords(text: String): List<String> =
    text.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9' ]"), " ")
        .split(Regex("\\s+"))
        .map { it.trim('\'') }
        .filter { it.isNotBlank() }

/**
 * Word-level score via longest-common-subsequence alignment, so word order
 * matters and each target word can be colored correct/missing.
 * Score = matched target words / target words; extra spoken words are
 * reported, not penalized beyond not matching.
 * Shared by Speaking Practice and Conversation Roleplay.
 */
internal fun scoreSpeaking(target: String, heard: String): SpeakingResult {
    val targetWords = normalizeSpeakingWords(target)
    val heardWords = normalizeSpeakingWords(heard)
    if (targetWords.isEmpty()) return SpeakingResult(0, heard, emptyList(), heardWords)

    val dp = Array(targetWords.size + 1) { IntArray(heardWords.size + 1) }
    for (i in targetWords.indices.reversed()) {
        for (j in heardWords.indices.reversed()) {
            dp[i][j] = if (targetWords[i] == heardWords[j]) dp[i + 1][j + 1] + 1
            else maxOf(dp[i + 1][j], dp[i][j + 1])
        }
    }
    val correct = BooleanArray(targetWords.size)
    val heardUsed = BooleanArray(heardWords.size)
    var i = 0
    var j = 0
    while (i < targetWords.size && j < heardWords.size) {
        when {
            targetWords[i] == heardWords[j] -> {
                correct[i] = true
                heardUsed[j] = true
                i++; j++
            }
            dp[i + 1][j] >= dp[i][j + 1] -> i++
            else -> j++
        }
    }
    val matched = correct.count { it }
    return SpeakingResult(
        score = matched * 100 / targetWords.size,
        heard = heard,
        words = targetWords.mapIndexed { idx, word -> SpeakingWordState(word, correct[idx]) },
        extraWords = heardWords.filterIndexed { idx, _ -> !heardUsed[idx] }
    )
}

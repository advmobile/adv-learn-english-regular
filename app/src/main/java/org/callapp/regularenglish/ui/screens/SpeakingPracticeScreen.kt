package org.callapp.regularenglish.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.callapp.regularenglish.R
import org.callapp.regularenglish.data.repository.LearningAnalyticsRepository
import org.callapp.regularenglish.domain.repository.ContentRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

data class GameTopic(val id: Long, val title: String, val icon: String = "")
data class GameSentence(val text: String, val translation: String, val audioUrl: String? = null, val id: Long = 0L)

/**
 * Speaking Practice ("Luyện nói"): read a synced FPMI phrase aloud, get a
 * word-level pronunciation score from on-device speech recognition.
 *
 * Data comes only from already-synced Room content via [GameWordsRepository]
 * (no runtime API, same contract as the games). Phrases due in the review
 * queue come first. Results feed the habit loop: XP + mission progress via
 * [LearningAnalyticsRepository.recordSpeaking], phrases under 80% enter the
 * review queue.
 */
@Composable
fun SpeakingPracticeScreen(
    contentRepository: ContentRepository,
    analyticsRepository: LearningAnalyticsRepository,
    onBack: () -> Unit,
    // Flagship: speak from a user-created deck instead of synced phrases.
    // Deck card ids are negative-encoded (-cardId) so they can never enter
    // phrase_progress, whose id space belongs to synced content.
    userContentRepository: org.callapp.regularenglish.data.repository.UserContentRepository? = null,
    deckId: Long? = null,
    deckName: String? = null,
    // Home-screen widget deep link: start on this phrase, optionally
    // auto-playing its pronunciation once TTS is ready.
    initialPhraseId: Long = 0L,
    autoSpeak: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var topics by remember { mutableStateOf<List<GameTopic>>(emptyList()) }
    var selectedTopicId by remember { mutableStateOf<Long?>(null) }
    var phrases by remember { mutableStateOf<List<GameSentence>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var index by remember { mutableIntStateOf(0) }
    var showTranslation by remember { mutableStateOf(true) }
    var recording by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<SpeakingResult?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var scoredIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var sessionDone by remember { mutableIntStateOf(0) }
    var sessionSuccess by remember { mutableIntStateOf(0) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var autoSpoke by remember { mutableStateOf(false) }

    val phrase = phrases.getOrNull(index)
    val recognitionAvailable = remember { SpeechRecognizer.isRecognitionAvailable(context) }

    DisposableEffect(Unit) {
        lateinit var engine: TextToSpeech
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine.language = Locale.US
                ttsReady = true
            }
        }
        tts = engine
        onDispose {
            engine.shutdown()
            recognizer?.destroy()
        }
    }

    suspend fun loadPhrases(topicId: Long?) {
        loading = true
        val dueIds = analyticsRepository.observePhraseProgress().first()
            .filter { it.grade == "REVIEW" }
            .map { it.phraseId }
            .toSet()
        val allVocab = contentRepository.observeAllVocabulary().first()
        val lessonIds = if (topicId == null) null else contentRepository.observeAllLessons().first().filter { it.topicId == topicId.toString() }.map { it.id }.toSet()
        val loaded = allVocab.filter { lessonIds == null || it.lessonId in lessonIds }
            .map { GameSentence(text = it.word, translation = it.meaning, audioUrl = null, id = it.id) }
        // Review-due phrases first (shuffled), then the rest shuffled.
        val (due, rest) = loaded.partition { it.id in dueIds }
        val ordered = due.shuffled() + rest.shuffled()
        // Widget deep link: the tapped phrase comes first.
        phrases = if (initialPhraseId > 0L) {
            val target = ordered.firstOrNull { it.id == initialPhraseId }
            if (target != null) listOf(target) + ordered.filter { it.id != initialPhraseId }
            else ordered
        } else {
            ordered
        }
        index = 0
        result = null
        partial = ""
        errorMessage = null
        loading = false
    }

    LaunchedEffect(Unit) {
        if (deckId != null && userContentRepository != null) {
            loading = true
            phrases = userContentRepository.cardsOnce(deckId)
                .filter { it.english.isNotBlank() }
                .map {
                    GameSentence(
                        text = it.english,
                        translation = it.meaning,
                        audioUrl = null,
                        id = -it.id
                    )
                }
                .shuffled()
            index = 0
            loading = false
        } else {
            topics = contentRepository.observeTopics().first().mapNotNull { t -> t.id.toLongOrNull()?.let { GameTopic(it, t.title, t.icon) } }
            loadPhrases(null)
        }
    }

    // Widget "Listen" tap: pronounce the starting phrase once.
    LaunchedEffect(ttsReady, phrase?.id) {
        val current = phrase
        if (autoSpeak && !autoSpoke && ttsReady && current != null &&
            (initialPhraseId <= 0L || current.id == initialPhraseId)
        ) {
            autoSpoke = true
            tts?.speak(current.text, TextToSpeech.QUEUE_FLUSH, null, "widget_${current.id}")
        }
    }

    fun onScored(current: GameSentence, scored: SpeakingResult) {
        result = scored
        recording = false
        partial = ""
        val success = scored.score >= SPEAKING_SUCCESS_SCORE
        if (current.id !in scoredIds) {
            // XP/mission once per phrase per session — retries are for
            // learning, not farming.
            scoredIds = scoredIds + current.id
            sessionDone++
            if (success) sessionSuccess++
            scope.launch { analyticsRepository.recordSpeaking(success) }
        }
        if (current.id > 0L) {
            if (!success) scope.launch { analyticsRepository.markMissed(listOf(current.id)) }
        } else if (current.id < 0L && userContentRepository != null) {
            scope.launch {
                userContentRepository.setMastery(-current.id, if (success) 2 else 1)
            }
        }
    }

    fun startRecognition() {
        val current = phrase ?: return
        if (!recognitionAvailable) {
            errorMessage = context.getString(R.string.speaking_unavailable)
            return
        }
        errorMessage = null
        result = null
        partial = ""
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { recording = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                recording = false
                partial = ""
                errorMessage = context.getString(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.speaking_error_no_match
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_SERVER -> R.string.speaking_error_network
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.speaking_error_permission
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> R.string.speaking_error_busy
                        else -> R.string.speaking_error_generic
                    }
                )
            }
            override fun onResults(results: Bundle?) {
                val heard = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (heard.isBlank()) {
                    recording = false
                    errorMessage = context.getString(R.string.speaking_error_no_match)
                } else {
                    onScored(current, scoreSpeaking(current.text, heard))
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).also { rec ->
            rec.setRecognitionListener(listener)
            rec.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            )
        }
    }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecognition()
        else errorMessage = context.getString(R.string.speaking_error_permission)
    }

    fun toggleRecording() {
        if (recording) {
            recognizer?.stopListening()
            recording = false
        } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startRecognition()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun nextPhrase() {
        recognizer?.cancel()
        recording = false
        result = null
        partial = ""
        errorMessage = null
        if (phrases.isEmpty()) return
        if (index >= phrases.lastIndex) {
            phrases = phrases.shuffled()
            index = 0
        } else {
            index++
        }
    }

    AppPage(showBanner = false) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StitchBackButton("") { onBack() }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(deckName ?: stringResource(R.string.speaking_practice), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                        Text(stringResource(R.string.speaking_subtitle), color = MutedInk, fontSize = 12.sp)
                    }
                    if (sessionDone > 0) {
                        Surface(shape = AppCardShape, color = AmberContainer) {
                            Text("🎙 $sessionSuccess/$sessionDone", Modifier.padding(horizontal = 9.dp, vertical = 6.dp), color = AmberText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
            if (topics.isNotEmpty()) {
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SpeakingChip(stringResource(R.string.all), selectedTopicId == null) {
                            selectedTopicId = null
                            scope.launch { loadPhrases(null) }
                        }
                        topics.forEach { topic ->
                            SpeakingChip(topic.title, selectedTopicId == topic.id) {
                                selectedTopicId = topic.id
                                scope.launch { loadPhrases(topic.id) }
                            }
                        }
                    }
                }
            }
            item {
                when {
                    loading -> Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Primary)
                    }
                    phrase == null -> WhiteCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("🎙", fontSize = 40.sp)
                            Text(
                                stringResource(R.string.speaking_empty),
                                color = MutedInk,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                    }
                    else -> WhiteCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                stringResource(R.string.speaking_progress, index + 1, phrases.size),
                                color = Primary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(Modifier.height(16.dp))
                            // Target phrase, word-colored after scoring.
                            val scored = result
                            if (scored == null) {
                                Text(
                                    phrase.text, color = Ink, textAlign = TextAlign.Center,
                                    fontSize = 23.sp, fontWeight = FontWeight.ExtraBold
                                )
                            } else {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        scored.words.joinToString(" ") { it.word },
                                        textAlign = TextAlign.Center,
                                        fontSize = 23.sp, fontWeight = FontWeight.ExtraBold,
                                        color = Ink
                                    )
                                }
                                // Per-word verdict row (green = said in order).
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        scored.words.chunked(6).forEach { chunk ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                chunk.forEach { state ->
                                                    Text(
                                                        state.word,
                                                        color = if (state.correct) Emerald else Error,
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        if (scored.extraWords.isNotEmpty()) {
                                            Text(
                                                stringResource(
                                                    R.string.speaking_extra,
                                                    scored.extraWords.joinToString(" ")
                                                ),
                                                color = MutedInk, fontSize = 12.sp,
                                                modifier = Modifier.padding(top = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (showTranslation && phrase.translation.isNotBlank()) {
                                Text(
                                    phrase.translation, color = MutedInk,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                            Row(
                                Modifier.padding(top = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        tts?.speak(
                                            phrase.text, TextToSpeech.QUEUE_FLUSH, null,
                                            "speaking_${phrase.id}"
                                        )
                                    },
                                    shape = ControlShape
                                ) { Text(stringResource(R.string.speaking_listen)) }
                                OutlinedButton(
                                    onClick = { showTranslation = !showTranslation },
                                    shape = ControlShape
                                ) {
                                    Text(
                                        stringResource(
                                            if (showTranslation) R.string.speaking_hide_meaning
                                            else R.string.speaking_show_meaning
                                        )
                                    )
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                            Surface(
                                onClick = { toggleRecording() },
                                modifier = Modifier.size(118.dp),
                                shape = CircleShape,
                                color = if (recording) Error.copy(alpha = .18f) else Emerald.copy(alpha = .15f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        if (recording) "●" else "🎙",
                                        color = if (recording) Error else Ink,
                                        fontSize = 44.sp
                                    )
                                }
                            }
                            Text(
                                when {
                                    recording -> stringResource(R.string.speaking_listening)
                                    !recognitionAvailable -> stringResource(R.string.speaking_unavailable)
                                    else -> stringResource(R.string.speaking_tap_mic)
                                },
                                color = Ink, fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 14.dp)
                            )
                            if (partial.isNotBlank()) {
                                Text(
                                    "“$partial”", color = MutedInk,
                                    textAlign = TextAlign.Center, fontSize = 14.sp,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                            errorMessage?.let { message ->
                                Text(
                                    message, color = Error, textAlign = TextAlign.Center,
                                    fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                            result?.let { scoredResult ->
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "${scoredResult.score}%",
                                    color = if (scoredResult.score >= SPEAKING_SUCCESS_SCORE) Emerald else Gold,
                                    fontSize = 30.sp, fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    stringResource(
                                        when {
                                            scoredResult.score >= 95 -> R.string.speaking_tier_excellent
                                            scoredResult.score >= SPEAKING_SUCCESS_SCORE -> R.string.speaking_tier_great
                                            scoredResult.score >= 50 -> R.string.speaking_tier_close
                                            else -> R.string.speaking_tier_retry
                                        }
                                    ),
                                    color = Ink, fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                Text(
                                    stringResource(R.string.speaking_heard, scoredResult.heard),
                                    color = MutedInk, fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            Spacer(Modifier.height(20.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (result != null) {
                                    OutlinedButton(onClick = { result = null; errorMessage = null }, shape = ControlShape) {
                                        Text(stringResource(R.string.speaking_retry))
                                    }
                                }
                                Button(
                                    onClick = { nextPhrase() },
                                    shape = ControlShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = Primary)
                                ) { Text(stringResource(R.string.speaking_next), fontWeight = FontWeight.ExtraBold) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeakingChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ControlShape,
        color = if (selected) Primary else SurfaceContainer
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            color = if (selected) SurfaceWhite else Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

package org.callapp.regularenglish.ui.navigation

import android.net.Uri
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.callapp.regularenglish.ui.screens.HomeScreen
import org.callapp.regularenglish.ui.screens.LessonScreen
import org.callapp.regularenglish.ui.screens.OnboardingScreen
import org.callapp.regularenglish.ui.screens.ProfileScreen
import org.callapp.regularenglish.ui.screens.TopicsScreen
import org.callapp.regularenglish.ui.screens.TopicLessonsScreen
import org.callapp.regularenglish.ui.screens.LanguageSelectionScreen
import org.callapp.regularenglish.ui.screens.InitialContentLoading
import org.callapp.regularenglish.ui.screens.PracticeReviewScreen
import org.callapp.regularenglish.ui.screens.DailyPracticeScreen
import org.callapp.regularenglish.ui.screens.ReviewScreen
import org.callapp.regularenglish.ui.screens.SentenceBuilderScreen
import org.callapp.regularenglish.ui.screens.SentenceQuestScreen
import org.callapp.regularenglish.ui.screens.UserDecksScreen
import org.callapp.regularenglish.ui.screens.UserDeckDetailScreen
import org.callapp.regularenglish.ui.screens.DeckLearnScreen
import org.callapp.regularenglish.ui.screens.SpeakingPracticeScreen
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.callapp.regularenglish.domain.repository.ContentRepository
import org.callapp.regularenglish.data.repository.ContentSyncRepository
import org.callapp.regularenglish.data.repository.LearningProgressRepository
import org.callapp.regularenglish.data.repository.LearningAnalyticsRepository
import org.callapp.regularenglish.reminder.ReminderSettingsRepository
import org.callapp.regularenglish.data.repository.LanguageSettingsRepository
import org.callapp.regularenglish.ads.AdMobManager

@Composable
fun RegularEnglishNavGraph(userContentRepository: org.callapp.regularenglish.data.repository.UserContentRepository, contentRepository: ContentRepository, contentSyncRepository: ContentSyncRepository, progressRepository: LearningProgressRepository, analyticsRepository: LearningAnalyticsRepository, reminderRepository: ReminderSettingsRepository, languageRepository: LanguageSettingsRepository, notificationLessonId: String?) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    fun navigateAfterAction(navigation: () -> Unit) = AdMobManager.continueAfterScreenAction(context as? Activity, navigation)
    // Standalone ADV: multi-language, keep first-run language selection.
    val startDestination = when {
        context.getSharedPreferences("language_settings", android.content.Context.MODE_PRIVATE).getBoolean("selected", false) -> "content_loading"
        else -> "language"
    }
    NavHost(navController = navController, startDestination = startDestination) {
        composable("language") {
            LanguageSelectionScreen { code ->
                context.getSharedPreferences("language_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("selected", true).apply()
                scope.launch {
                    context.getSharedPreferences("language_settings", android.content.Context.MODE_PRIVATE)
                        .edit().putBoolean("selected", true).apply()
                    languageRepository.set(code)
                    navController.navigate("content_loading") {
                        popUpTo("language") { inclusive = true }
                    }
                }
            }
        }
        composable("content_loading") {
            InitialContentLoading(contentSyncRepository) {
                val destination = notificationLessonId
                    ?.takeIf { it.isNotBlank() }
                    ?.let { "lesson?lessonId=${Uri.encode(it)}" }
                    ?: "home"
                navController.navigate(destination) {
                    popUpTo("content_loading") { inclusive = true }
                }
            }
        }
        composable("onboarding") { OnboardingScreen(analyticsRepository, languageRepository) { navigateAfterAction { navController.navigate("home") { popUpTo("onboarding") { inclusive = true } } } } }
        composable("home") { HomeScreen(contentRepository, progressRepository, analyticsRepository, { lessonId -> navigateAfterAction { navController.navigate("lesson?lessonId=$lessonId") } }, { navigateAfterAction { navController.navigate("profile") } }, { topicId -> navigateAfterAction { if (topicId == "all") navController.navigate("topics") else navController.navigate("topic/$topicId") } }, { navigateAfterAction { navController.navigate("practice") } }, { navigateAfterAction { navController.navigate("review") } }, onOpenSentenceGame = { navigateAfterAction { navController.navigate("sentence_game") } }, onOpenSentenceQuest = { navigateAfterAction { navController.navigate("sentence_quest") } }, onOpenDecks = { navigateAfterAction { navController.navigate("decks") } }, onOpenSpeaking = { navigateAfterAction { navController.navigate("speaking_practice") } }) }
        composable("sentence_game") { SentenceBuilderScreen(contentRepository, onBack = { navController.popBackStack() }) }
        composable("sentence_quest") { SentenceQuestScreen(contentRepository, onBack = { navController.popBackStack() }) }
        composable("practice") { DailyPracticeScreen(contentRepository, progressRepository, analyticsRepository, { navigateAfterAction { navController.navigate("home") } }, {}, { navigateAfterAction { navController.navigate("review") } }, { navigateAfterAction { navController.navigate("topics") } }, { navigateAfterAction { navController.navigate("profile") } }) }
        composable("review") { ReviewScreen(contentRepository, analyticsRepository, { navigateAfterAction { navController.navigate("home") } }, { navigateAfterAction { navController.navigate("practice") } }, {}, { navigateAfterAction { navController.navigate("topics") } }, { navigateAfterAction { navController.navigate("profile") } }) }
        composable("topics") { TopicsScreen(contentRepository, onBack = { navController.popBackStack() }, onOpenTopic = { navigateAfterAction { navController.navigate("topic/$it") } }, onHome = { navigateAfterAction { navController.navigate("home") } }, onPractice = { navigateAfterAction { navController.navigate("practice") } }, onReview = { navigateAfterAction { navController.navigate("review") } }, onProfile = { navigateAfterAction { navController.navigate("profile") } }) }
        composable("topic/{topicId}") { entry -> TopicLessonsScreen(contentRepository, contentSyncRepository, progressRepository, entry.arguments?.getString("topicId").orEmpty(), onBack = { navController.popBackStack() }, onOpenLesson = { lesson -> navigateAfterAction { navController.navigate("lesson?lessonId=${lesson.id}") } }) }
        composable("lesson?lessonId={lessonId}", arguments = listOf(navArgument("lessonId") { type = NavType.StringType; defaultValue = "" })) { entry -> LessonScreen(contentRepository, progressRepository, analyticsRepository, onBack = { navController.popBackStack() }, lessonId = entry.arguments?.getString("lessonId").orEmpty()) }
        composable("decks") { UserDecksScreen(userContentRepository, onBack = { navController.popBackStack() }, onOpenDeck = { deckId, deckName -> navigateAfterAction { navController.navigate("deck/$deckId?name=${Uri.encode(deckName)}") } }) }
        composable("deck/{deckId}?name={name}", arguments = listOf(navArgument("deckId") { type = NavType.LongType }, navArgument("name") { type = NavType.StringType; defaultValue = "" })) { entry ->
            val deckId = entry.arguments?.getLong("deckId") ?: 0L
            val deckName = entry.arguments?.getString("name").orEmpty()
            UserDeckDetailScreen(userContentRepository, deckId, deckName, onBack = { navController.popBackStack() }, onLearn = { mode -> navigateAfterAction { navController.navigate("deck_learn/$deckId/$mode?name=${Uri.encode(deckName)}") } }, onSpeakDeck = { navigateAfterAction { navController.navigate("deck_speaking/$deckId?name=${Uri.encode(deckName)}") } })
        }
        composable("deck_learn/{deckId}/{mode}?name={name}", arguments = listOf(navArgument("deckId") { type = NavType.LongType }, navArgument("mode") { type = NavType.StringType }, navArgument("name") { type = NavType.StringType; defaultValue = "" })) { entry ->
            DeckLearnScreen(userContentRepository, analyticsRepository, entry.arguments?.getLong("deckId") ?: 0L, entry.arguments?.getString("name").orEmpty(), entry.arguments?.getString("mode").orEmpty(), onBack = { navController.popBackStack() })
        }
        composable("deck_speaking/{deckId}?name={name}", arguments = listOf(navArgument("deckId") { type = NavType.LongType }, navArgument("name") { type = NavType.StringType; defaultValue = "" })) { entry ->
            SpeakingPracticeScreen(contentRepository, analyticsRepository, onBack = { navController.popBackStack() }, userContentRepository = userContentRepository, deckId = entry.arguments?.getLong("deckId"), deckName = entry.arguments?.getString("name"))
        }
        composable("speaking_practice?phraseId={phraseId}&speak={speak}", arguments = listOf(navArgument("phraseId") { type = NavType.LongType; defaultValue = 0L }, navArgument("speak") { type = NavType.BoolType; defaultValue = false })) { entry ->
            SpeakingPracticeScreen(contentRepository, analyticsRepository, onBack = { navController.popBackStack() }, initialPhraseId = entry.arguments?.getLong("phraseId") ?: 0L, autoSpeak = entry.arguments?.getBoolean("speak") ?: false)
        }
        composable("profile") { ProfileScreen(analyticsRepository, reminderRepository, onHome = { navigateAfterAction { navController.navigate("home") } }, onLearn = { navigateAfterAction { navController.navigate("topics") } }, onPractice = { navigateAfterAction { navController.navigate("practice") } }, onReview = { navigateAfterAction { navController.navigate("review") } }) }
    }
}

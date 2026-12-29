package org.callapp.regularenglish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import org.callapp.regularenglish.R
import org.callapp.regularenglish.domain.repository.ContentRepository
import org.callapp.regularenglish.data.repository.ContentSyncRepository
import org.callapp.regularenglish.data.repository.LearningProgressRepository

data class TopicUi(val id: String, val title: String, val subtitle: String, val icon: String, val lessons: List<LessonUi>)
data class LessonUi(val id: String = "", val title: String, val subtitle: String, val progress: Int = 0, val locked: Boolean = false)

/**
 * Stitch topics (2026-12-28): pastel 2-column topic grid cycling the
 * Stitch pastels, real topic icons, pill back chip. Routes unchanged.
 */
@Composable
fun TopicsScreen(repository: ContentRepository, onBack: () -> Unit, onOpenTopic: (String) -> Unit, onHome: () -> Unit, onPractice: () -> Unit, onReview: () -> Unit, onProfile: () -> Unit) {
    val remoteTopics by repository.observeTopics().collectAsState(initial = emptyList())
    AppPage { padding -> Box(Modifier.fillMaxSize()) { LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp), contentPadding = PaddingValues(top = 18.dp, bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            StitchBackButton { onBack() }
        }
        item { Text("Choose a topic", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp) }
        item { Text("Each topic contains short lessons for your learning path.", color = MutedInk, fontSize = 14.sp) }
        item { InlineAdBanner() }
        items(remoteTopics.chunked(2)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { topic ->
                    val tint = Pastels[remoteTopics.indexOf(topic).coerceAtLeast(0) % Pastels.size]
                    Surface(onClick = { onOpenTopic(topic.id) }, modifier = Modifier.weight(1f).heightIn(min = 148.dp), shape = AppCardShape, color = tint) {
                        Column(Modifier.padding(16.dp)) {
                            Surface(shape = ControlShape, color = SurfaceWhite, modifier = Modifier.size(42.dp)) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(topic.icon.ifBlank { "🎧" }, fontSize = 20.sp) }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(topic.title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 2)
                            if (topic.description.isNotBlank() && topic.description != topic.title) {
                                Text(topic.description, color = MutedInk, fontSize = 11.5.sp, lineHeight = 15.sp, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            StitchPill("✓ Offline", SurfaceWhite, Primary)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    Box(Modifier.align(Alignment.BottomCenter)) { FloatingBottomDock("learn", onHome = onHome, onLearn = {}, onPractice = onPractice, onReview = onReview, onProfile = onProfile) }
    } }
}

/**
 * Stitch topic lessons: pastel header card, white lesson cards with
 * pastel number tiles and real completion progress bars.
 */
@Composable
fun TopicLessonsScreen(repository: ContentRepository, syncRepository: ContentSyncRepository, progressRepository: LearningProgressRepository, topicId: String, onBack: () -> Unit, onOpenLesson: (LessonUi) -> Unit) {
    val lessons by repository.observeLessons(topicId).collectAsState(initial = emptyList())
    val progress by progressRepository.observeAll().collectAsState(initial = emptyList())
    val isLoading = remember(topicId) { mutableStateOf(true) }
    LaunchedEffect(topicId) {
        syncRepository.ensureTopicLessons(topicId)
        isLoading.value = false
    }
    AppPage { padding -> LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp), contentPadding = PaddingValues(top = 18.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            StitchBackButton(stringResource(R.string.topic)) { onBack() }
        }
        item {
            Box(
                Modifier.fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(PastelLavender, PastelRose)), AppCardShape)
                    .padding(18.dp)
            ) {
                Column {
                    Text("🎧", fontSize = 34.sp)
                    Text("Listening Lessons", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 6.dp))
                    Text(stringResource(R.string.offline_lessons), color = MutedInk, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    if (lessons.isNotEmpty()) {
                        val done = lessons.count { row -> (progress.firstOrNull { it.lessonId == row.id }?.completionPercentage ?: 0) >= 100 }
                        Spacer(Modifier.height(12.dp))
                        StitchProgress(done.toFloat() / lessons.size)
                        Text("$done/${lessons.size} ${stringResource(R.string.completed)}", color = MutedInk, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        item { InlineAdBanner() }
        if (isLoading.value && lessons.isEmpty()) item { Text("Loading lessons…", color = Primary, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        if (!isLoading.value && lessons.isEmpty()) item { Text("Unable to load lessons. Check your internet connection and open this topic again.", color = MutedInk, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        items(lessons.size) { index -> val row = lessons[index]; val lesson = LessonUi(row.id, row.title, row.description, progress.firstOrNull { it.lessonId == row.id }?.completionPercentage ?: 0); WhiteCard(Modifier.fillMaxWidth().roundClick { onOpenLesson(lesson) }) { LessonRow(index, lesson) } }
    } }
}

@Composable
private fun LessonRow(index: Int, lesson: LessonUi) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(44.dp), shape = ControlShape, color = Pastels[index % Pastels.size]) { Text("${index + 1}", Modifier.fillMaxSize().wrapContentHeight(Alignment.CenterVertically), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Primary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp) }
        Column(Modifier.weight(1f).padding(start = 13.dp)) {
            Text(lesson.title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1)
            if (lesson.subtitle.isNotBlank()) Text(lesson.subtitle, color = MutedInk, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 3.dp))
            if (lesson.progress > 0) {
                Spacer(Modifier.height(8.dp))
                StitchProgress(lesson.progress / 100f, color = if (lesson.progress >= 100) Success else Primary, track = PastelLavender)
            }
            Text(if (lesson.progress == 100) "✓ ${stringResource(R.string.completed)}" else if (lesson.progress > 0) "${lesson.progress}% ${stringResource(R.string.completed)}" else stringResource(R.string.start_learning_lesson), color = if (lesson.progress == 100) Success else Primary, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
        }
        Surface(Modifier.size(32.dp), shape = androidx.compose.foundation.shape.CircleShape, color = PastelLavender) { Text("›", Modifier.fillMaxSize().wrapContentHeight(Alignment.CenterVertically), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Primary, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
    }
}

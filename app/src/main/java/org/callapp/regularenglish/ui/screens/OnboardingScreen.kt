package org.callapp.regularenglish.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.callapp.regularenglish.data.repository.LearningAnalyticsRepository
import org.callapp.regularenglish.data.repository.LanguageSettingsRepository
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import org.callapp.regularenglish.R

@Composable
fun OnboardingScreen(analyticsRepository: LearningAnalyticsRepository, languageRepository: LanguageSettingsRepository, onStart: () -> Unit) {
    val analytics by analyticsRepository.observe().collectAsState(initial = org.callapp.regularenglish.data.repository.LearningAnalytics(0, 0, 0, 0, 10))
    val scope = rememberCoroutineScope()
    var selectedMinutes by remember { mutableIntStateOf(10) }
    LaunchedEffect(analytics.dailyGoalMinutes) { selectedMinutes = analytics.dailyGoalMinutes }
    val language by languageRepository.observe().collectAsState(initial = null)
    var selectedLanguage by remember { mutableStateOf("vi") }
    LaunchedEffect(language?.language) { selectedLanguage = language?.language ?: "vi" }
    AppPage { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp).verticalScroll(rememberScrollState()).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Surface(Modifier.size(44.dp), shape = ControlShape, color = PastelLavender) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("🌱") } }; Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text("Learn English Regular", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp); Text("Start your journey step by step", color = MutedInk, fontSize = 11.sp) }; StitchPill("★ A1–A2", PastelButter, AmberText) }
            Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(PastelLavender, PastelRose)), AppCardShape).padding(20.dp)) { Column { StitchPill("🌱  NATURAL START", SurfaceWhite, Primary); Text("Essential English for beginners", Modifier.padding(top = 14.dp), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 30.sp); Text("Build listening and speaking confidence through short, visual daily lessons.", Modifier.padding(top = 7.dp), color = MutedInk, fontSize = 15.sp, lineHeight = 22.sp); Text("📖", Modifier.fillMaxWidth().padding(top = 16.dp).background(SurfaceWhite.copy(alpha = .65f), AppCardShape).padding(vertical = 20.dp), textAlign = TextAlign.Center, fontSize = 54.sp); Text("500+ short, memorable lessons", Modifier.fillMaxWidth().padding(top = 10.dp), color = Primary, textAlign = TextAlign.Center, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) } }
            InlineAdBanner()
            Column { Text(stringResource(R.string.daily_goal), color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp); Text("Choose a pace that fits your routine", color = MutedInk, fontSize = 13.sp) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30).forEach { minutes ->
                    Surface(color = if (minutes == selectedMinutes) PastelLavender else Pastels[listOf(5, 10, 15, 30).indexOf(minutes) % Pastels.size], shape = AppCardShape, border = if (minutes == selectedMinutes) androidx.compose.foundation.BorderStroke(2.dp, Primary) else null, modifier = Modifier.weight(1f).height(108.dp).clickable { selectedMinutes = minutes }) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                            Text(if (minutes == 10) "🌿" else "🌱", textAlign = TextAlign.Center)
                            Text("$minutes min\n/ day", modifier = Modifier.fillMaxWidth(), color = if (minutes == selectedMinutes) Primary else Ink, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp)
                            Text(if (minutes == 10) "Balanced" else "Focused", modifier = Modifier.fillMaxWidth(), color = if (minutes == selectedMinutes) Primary else MutedInk, textAlign = TextAlign.Center, fontSize = 9.sp)
                        }
                    }
                }
            }
            Column { Text("Your current level", color = Ink, fontWeight = FontWeight.Bold, fontSize = 20.sp); Text("Help us personalize your first lesson", color = MutedInk, fontSize = 13.sp) }
            WhiteCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Surface(Modifier.size(44.dp), shape = ControlShape, color = PastelMint) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("✿", color = Success, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) } }; Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text("Starting from zero", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp); Text("Learn the alphabet, pronunciation, and numbers", color = MutedInk, fontSize = 11.sp) }; Text("●", color = Primary) } }
            WhiteCard(Modifier.fillMaxWidth()) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Surface(Modifier.size(44.dp), shape = ControlShape, color = PastelSky) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("▤", color = Primary, fontSize = 20.sp) } }; Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text("I know basic words and phrases", color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp); Text("Review quickly and build everyday sentences", color = MutedInk, fontSize = 11.sp) }; Text("○", color = MutedInk) } }
            Surface(Modifier.fillMaxWidth(), shape = AppCardShape, color = PastelButter) { Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) { Text("🔥", fontSize = 25.sp); Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text("Build a learning streak", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp); Text("Complete a learning activity every day", color = MutedInk, fontSize = 11.sp) }; StitchPill("+10 XP / day", SurfaceWhite, AmberText) } }
            Button(onClick = { scope.launch { analyticsRepository.setDailyGoal(selectedMinutes); onStart() } }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = PillShape, colors = ButtonDefaults.buttonColors(containerColor = Primary)) { Text("${stringResource(R.string.start_learning)}   →", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp) }
        }
    }
}

package org.callapp.regularenglish.ui.screens

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import org.callapp.regularenglish.R
import org.callapp.regularenglish.data.repository.LearningAnalyticsRepository
import org.callapp.regularenglish.reminder.ReminderSettingsRepository
import kotlinx.coroutines.launch
import org.callapp.regularenglish.ads.ConsentManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import org.callapp.regularenglish.widget.DailyPhraseWidgetReceiver

/**
 * Stitch ADV Profile (2026-12-28): lavender→rose gradient avatar card
 * with real streak/XP pills, pastel stat tiles, today's-goal progress,
 * real achievements, white settings cards with pastel icon tiles.
 * No stored user name exists, so none is invented. Reminder time picker
 * and privacy-choices behaviour unchanged.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    analyticsRepository: LearningAnalyticsRepository,
    reminderRepository: ReminderSettingsRepository,
    onHome: () -> Unit,
    onLearn: () -> Unit,
    onPractice: () -> Unit,
    onReview: () -> Unit
) {
    val analytics by analyticsRepository.observe().collectAsState(
        initial = org.callapp.regularenglish.data.repository.LearningAnalytics(0, 0, 0, 0, 10)
    )
    val reminder by reminderRepository.observe().collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? Activity
    val privacyChoicesRequired =
        remember(context) { ConsentManager.isPrivacyChoicesRequired(context) }
    val showTimePicker = remember { mutableStateOf(false) }
    val timeState = rememberTimePickerState(
        initialHour = reminder?.hour ?: 20,
        initialMinute = reminder?.minute ?: 0,
        is24Hour = true
    )
    val goalDone = analytics.todayMinutes >= analytics.dailyGoalMinutes
    val goalFraction = if (analytics.dailyGoalMinutes > 0) {
        analytics.todayMinutes.toFloat() / analytics.dailyGoalMinutes
    } else 0f

    AppPage(showBanner = false) { padding ->
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header: gradient card, white avatar circle, real pills.
                Box(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(PastelLavender, PastelRose)), AppCardShape)
                        .padding(20.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(Modifier.size(72.dp), shape = CircleShape, color = SurfaceWhite) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    ProfileGlyph(Primary, Modifier.size(38.dp))
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                Text("My Profile", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                                Text("Regular English", color = MutedInk, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StitchPill("🔥 ${analytics.streak}-day streak")
                            StitchPill("⚡ ${analytics.totalXp} XP", content = Primary)
                        }
                    }
                }

                // Pastel stat tiles (real streak / XP / mastered).
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileMetric("🔥", "${analytics.streak}", "Streak days", PastelPeach)
                    ProfileMetric("⚡", "${analytics.totalXp}", "Total XP", PastelLavender)
                    ProfileMetric("✓", "${analytics.masteredWords}", "Mastered", PastelMint)
                }

                // Today's goal with progress.
                WhiteCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Today's goal", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                            StitchPill(
                                "${analytics.todayMinutes} / ${analytics.dailyGoalMinutes} min",
                                container = PastelMint,
                                content = Success
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        StitchProgress(goalFraction, color = if (goalDone) Success else Primary, track = PastelLavender)
                        Text(
                            if (goalDone) "You have completed today's goal!"
                            else "${analytics.dailyGoalMinutes - analytics.todayMinutes} minutes left to reach your goal",
                            color = MutedInk, fontSize = 12.5.sp, modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }

                Text("Achievements", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                WhiteCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        AchievementRow(
                            done = analytics.masteredWords > 0, tint = PastelMint,
                            text = if (analytics.masteredWords > 0) "${analytics.masteredWords} words/phrases mastered"
                            else "Rate flashcards to build your mastered words"
                        )
                        AchievementRow(
                            done = analytics.streak > 0, tint = PastelPeach,
                            text = if (analytics.streak > 0) "${analytics.streak}-day learning streak"
                            else "Complete your first learning activity to begin a streak"
                        )
                        AchievementRow(
                            done = goalDone, tint = PastelButter,
                            text = if (goalDone) "Today's goal completed"
                            else "${analytics.dailyGoalMinutes - analytics.todayMinutes} minutes left for today's goal"
                        )
                    }
                }

                // Home-screen widget discoverability (requestPin, API 26+).
                // Always visible so the entry point is findable in-app;
                // the pin request itself is guarded for launchers that
                // do not support it.
                WhiteCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().roundClick {
                            runCatching {
                                val manager = AppWidgetManager.getInstance(context)
                                if (manager.isRequestPinAppWidgetSupported) {
                                    manager.requestPinAppWidget(
                                        ComponentName(context, DailyPhraseWidgetReceiver::class.java),
                                        null, null
                                    )
                                }
                            }
                        }.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(Modifier.size(44.dp), shape = ControlShape, color = PastelRose) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("📱", fontSize = 20.sp) }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(stringResource(R.string.widget_add_title), color = Ink, fontWeight = FontWeight.Bold)
                            Text(
                                stringResource(R.string.widget_add_subtitle),
                                color = MutedInk, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                        StitchPill(
                            stringResource(R.string.widget_add_button),
                            container = PastelRose, content = Primary
                        )
                    }
                }

                Text(stringResource(R.string.settings), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                WhiteCard(Modifier.fillMaxWidth()) {
                  Column {
                    Row(Modifier.fillMaxWidth().roundClick { showTimePicker.value = true }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(44.dp), shape = ControlShape, color = PastelSky) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⏰", fontSize = 20.sp) }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(stringResource(R.string.daily_reminder), color = Ink, fontWeight = FontWeight.Bold)
                            Text(
                                reminder?.takeIf { it.enabled }?.let {
                                    "${stringResource(R.string.daily_reminder)} • %02d:%02d".format(it.hour, it.minute)
                                } ?: stringResource(R.string.reminder_off),
                                color = MutedInk, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                        Switch(
                            checked = reminder?.enabled ?: true,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    reminderRepository.save(enabled, reminder?.hour ?: 20, reminder?.minute ?: 0)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = Primary,
                                uncheckedTrackColor = PastelLavender
                            )
                        )
                    }
                    if (privacyChoicesRequired) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(1.dp).background(PastelLavender))
                        Row(Modifier.fillMaxWidth().roundClick { activity?.let(ConsentManager::showPrivacyChoices) }.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(44.dp), shape = ControlShape, color = PastelRose) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("◌", color = Primary, fontSize = 22.sp) }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("Privacy choices", color = Ink, fontWeight = FontWeight.Bold)
                            Text("Manage advertising privacy preferences", color = MutedInk, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                        }
                        Text("›", color = Primary, fontSize = 22.sp)
                        }
                    }
                  }
                }
                if (showTimePicker.value) AlertDialog(
                    onDismissRequest = { showTimePicker.value = false },
                    title = { Text("Choose reminder time") },
                    text = { TimePicker(timeState) },
                    confirmButton = {
                        TextButton(onClick = {
                            scope.launch { reminderRepository.save(true, timeState.hour, timeState.minute) }
                            showTimePicker.value = false
                        }) { Text("Save", color = Primary, fontWeight = FontWeight.ExtraBold) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showTimePicker.value = false }) { Text("Cancel", color = MutedInk) }
                    }
                )
            }
            Box(Modifier.align(Alignment.BottomCenter)) {
                FloatingBottomDock("profile", onHome = onHome, onLearn = onLearn, onPractice = onPractice, onReview = onReview, onProfile = {})
            }
        }
    }
}

@Composable
private fun AchievementRow(done: Boolean, tint: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(36.dp), shape = CircleShape, color = if (done) tint else PastelLavender) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (done) "✓" else "○", color = if (done) Success else MutedInk, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Text(text, color = if (done) Ink else MutedInk, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun RowScope.ProfileMetric(icon: String, value: String, label: String, tint: Color) {
    Surface(modifier = Modifier.weight(1f), shape = AppCardShape, color = tint) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(icon, fontSize = 18.sp)
            Text(value, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
            Text(label, color = MutedInk, fontSize = 10.sp, maxLines = 1)
        }
    }
}

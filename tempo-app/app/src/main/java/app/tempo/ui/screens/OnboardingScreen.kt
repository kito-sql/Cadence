package app.tempo.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.planner.Peak
import app.tempo.ui.TempoViewModel
import app.tempo.ui.UiState
import app.tempo.ui.clockText
import app.tempo.ui.components.AccentLink
import app.tempo.ui.components.ChipRow
import app.tempo.ui.components.CtaPill
import app.tempo.ui.components.Dot
import app.tempo.ui.components.Eyebrow
import app.tempo.ui.components.GhostPill
import app.tempo.ui.components.Hairline
import app.tempo.ui.components.Segmented
import app.tempo.ui.components.SerifTitle
import app.tempo.ui.components.SoftBlock
import app.tempo.ui.components.priorityStyle
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo

/** Three short steps: welcome, subjects, daily rules. Target: a first plan in under three minutes. */
@Composable
fun OnboardingScreen(state: UiState, vm: TempoViewModel) {
    val c = Tempo.colors
    var step by rememberSaveable { mutableIntStateOf(0) }
    var maxPerDay by rememberSaveable { mutableIntStateOf(state.settings.maxPerDay) }
    var minutes by rememberSaveable { mutableIntStateOf(state.settings.sessionMinutes) }
    var peak by rememberSaveable { mutableStateOf(state.settings.peak) }
    var start by rememberSaveable { mutableIntStateOf(state.settings.weekdayStartMinute) }
    if (step > 0) BackHandler { step-- }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        when (step) {
            0 -> {
                Spacer(Modifier.height(72.dp))
                Eyebrow("Tempo")
                SerifTitle("Revision that bends, not breaks.", Modifier.padding(top = 6.dp), size = 44.sp)
                Text(
                    "Tell Tempo your subjects, exam dates and how many sessions you can manage a day. " +
                        "It plans the week, gives urgent subjects the most time, keeps the rest from going cold, " +
                        "and quietly re-plans when you miss a day.",
                    color = c.ink2, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 20.dp),
                )
                Spacer(Modifier.height(40.dp))
                CtaPill("Add my subjects", { step = 1 }, Modifier.fillMaxWidth(), fontSize = 15.sp, contentPadding = PaddingValues(vertical = 16.dp))
                Spacer(Modifier.height(10.dp))
                GhostPill(
                    "Try it with sample subjects",
                    { vm.loadSampleSubjects(); step = 2 },
                    Modifier.fillMaxWidth(),
                    fontSize = 14.sp,
                    contentPadding = PaddingValues(vertical = 15.dp),
                )
                Text(
                    "Everything stays on this phone. No account needed.",
                    color = c.ink3, fontSize = 12.5.sp, modifier = Modifier.padding(top = 20.dp),
                )
            }

            1 -> {
                Spacer(Modifier.height(24.dp))
                Eyebrow("Step 1 of 2")
                SerifTitle("What are you revising?", Modifier.padding(top = 4.dp))
                Text(
                    "Add each subject with its exam date. Priority is how much it matters; confidence is how ready you feel.",
                    color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
                )
                SoftBlock {
                    SubjectForm(
                        today = state.today,
                        submitLabel = "Add subject",
                        onSubmit = { name, p, exam, w -> vm.addSubject(name, p, exam, w, toast = false) },
                    )
                }
                if (state.subjects.isNotEmpty()) {
                    Text(
                        "${state.subjects.size} added", color = c.ink3, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
                    )
                    state.subjects.forEach { s ->
                        Hairline()
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Dot(priorityStyle(s.priority).fg)
                            Spacer(Modifier.width(10.dp))
                            Text(s.entity.name, color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Text(
                                s.examIn?.let { "Exam ${it}d" } ?: "No date",
                                color = c.ink3, fontSize = 12.5.sp, fontFamily = JetBrainsMono,
                            )
                        }
                    }
                    Hairline()
                }
                Spacer(Modifier.height(24.dp))
                CtaPill(
                    "Next",
                    { step = 2 },
                    Modifier.fillMaxWidth(),
                    enabled = state.subjects.isNotEmpty(),
                    fontSize = 15.sp,
                    contentPadding = PaddingValues(vertical = 16.dp),
                )
                if (state.subjects.isEmpty()) {
                    Text("Add at least one subject to continue.", color = c.ink3, fontSize = 12.5.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }

            else -> {
                Spacer(Modifier.height(24.dp))
                Eyebrow("Step 2 of 2")
                SerifTitle("How much time do you have?", Modifier.padding(top = 4.dp))
                Text(
                    "Be realistic. A smaller plan you finish beats a big one you skip. You can change this any day.",
                    color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp, bottom = 28.dp),
                )
                Text("Sessions per day", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                Segmented(listOf(1, 2, 3), maxPerDay, { "$it / day" }, { maxPerDay = it })
                Spacer(Modifier.height(28.dp))
                Text("Session length", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                ChipRow(listOf(25, 45, 60), minutes, { "${it}m" }, { minutes = it })
                Spacer(Modifier.height(28.dp))
                Text("When do you think most clearly?", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Your hardest session goes there. Skip it if you're not sure.",
                    color = c.ink3, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                )
                Segmented(
                    listOf(Peak.MORNING, Peak.AFTERNOON, Peak.EVENING, Peak.NONE),
                    peak,
                    { when (it) { Peak.MORNING -> "Morning"; Peak.AFTERNOON -> "Afternoon"; Peak.EVENING -> "Evening"; Peak.NONE -> "Not sure" } },
                    { peak = it },
                )
                if (peak != Peak.NONE) {
                    Text(
                        "On weekdays you usually start around",
                        color = c.ink2, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp),
                    )
                    ChipRow(listOf(15, 16, 17, 18, 19).map { it * 60 }, start, ::clockText, { start = it })
                }
                Spacer(Modifier.height(40.dp))
                CtaPill(
                    "Build my timetable",
                    { vm.completeOnboarding(maxPerDay, minutes, peak, start) },
                    Modifier.fillMaxWidth(),
                    enabled = state.subjects.isNotEmpty(),
                    fontSize = 15.sp,
                    contentPadding = PaddingValues(vertical = 16.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                    AccentLink("← Back to subjects", { step = 1 }, color = c.ink3, fontSize = 13.sp)
                }
            }
        }
    }
}

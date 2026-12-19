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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.planner.Outcome
import app.tempo.ui.FocusUi
import app.tempo.ui.Tab
import app.tempo.ui.TempoViewModel
import app.tempo.ui.UiState
import app.tempo.ui.components.AccentLink
import app.tempo.ui.components.CtaPill
import app.tempo.ui.components.EmptyState
import app.tempo.ui.components.Eyebrow
import app.tempo.ui.components.GhostPill
import app.tempo.ui.components.SerifTitle
import app.tempo.ui.components.SoftBlock
import app.tempo.ui.reasonText
import app.tempo.ui.roleText
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.max

@Composable
fun FocusScreen(state: UiState, vm: TempoViewModel) {
    val focus = state.focus
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        when {
            focus == null -> {
                Spacer(Modifier.height(16.dp))
                SerifTitle("Focus")
                EmptyState(
                    "Nothing left to focus on today",
                    "Every session today is checked in. Tomorrow's plan is on the Week tab.",
                    "See the week",
                ) { vm.selectTab(Tab.WEEK) }
            }
            focus.checkIn && focus.sprint -> SprintDone(focus, vm)
            focus.checkIn -> CheckIn(focus, vm)
            else -> Timer(focus, vm)
        }
    }
}

@Composable
private fun Timer(focus: FocusUi, vm: TempoViewModel) {
    val c = Tempo.colors
    val s = focus.session
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(focus.endAt) {
        while (focus.endAt > 0) {
            now = System.currentTimeMillis()
            if (now >= focus.endAt) {
                vm.finishFocus()
                break
            }
            delay(250)
        }
    }
    val remaining = if (focus.running) max(0, ceil((focus.endAt - now) / 1000.0).toInt()) else focus.remaining
    val fresh = !focus.running && !focus.sprint && (!focus.chosen || remaining >= s.minutes * 60)

    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(roleText(s.role), color = c.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (s.examIn != null) Text("Exam in ${s.examIn}d", color = c.ink3, fontSize = 13.sp, fontFamily = JetBrainsMono)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!focus.chosen) Eyebrow("Up next")
        SerifTitle(s.name, Modifier.padding(top = 4.dp))
        Text(
            reasonText(s), color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
        )
        StarterStep(focus.step, vm::shuffleStep, Modifier.padding(top = 24.dp))
        if (focus.sprint) Eyebrow("Just 5 minutes", Modifier.padding(top = 32.dp))
        Text(
            "%02d:%02d".format(remaining / 60, remaining % 60),
            color = c.ink,
            fontSize = 64.sp,
            fontFamily = JetBrainsMono,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-1).sp,
            modifier = Modifier.padding(top = if (focus.sprint) 4.dp else 32.dp, bottom = 36.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!focus.sprint) {
                GhostPill("+5m", vm::addFiveMinutes, fontSize = 14.sp, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp))
            }
            CtaPill(
                if (focus.running) "Pause" else if (focus.chosen && remaining < s.minutes * 60) "Resume" else "Start focus",
                onClick = vm::toggleTimer,
                fontSize = 15.sp,
                contentPadding = PaddingValues(horizontal = 40.dp, vertical = 14.dp),
            )
        }
        if (fresh) {
            GhostPill(
                "Just 5 minutes",
                vm::startSprint,
                Modifier.padding(top = 14.dp),
                textColor = c.accent,
                fontSize = 14.sp,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
            )
            Text(
                "Can't face the full session? Start small. You can stop after 5 minutes, no penalty.",
                color = c.ink3, fontSize = 12.5.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp),
            )
        }
        AccentLink("Finish & check in →", vm::finishFocus, modifier = Modifier.padding(top = 28.dp))
    }
}

@Composable
private fun CheckIn(focus: FocusUi, vm: TempoViewModel) {
    val c = Tempo.colors
    BackHandler { vm.cancelCheckIn() }
    Column(Modifier.padding(top = 40.dp, bottom = 24.dp)) {
        Eyebrow("Session complete")
        SerifTitle("How did ${focus.session.name} feel?", Modifier.padding(top = 4.dp), size = 36.sp)
        Text(
            "One tap adjusts the plan from tomorrow. No quizzes.",
            color = c.ink2, fontSize = 14.5.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 12.dp),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
        Option("Solid", "Felt clear. Space out the next revision slot.", c.accent) { vm.checkIn(Outcome.SOLID) }
        Option("Shaky", "Boost its priority so it returns within 48 hours.", c.med) { vm.checkIn(Outcome.SHAKY) }
        Option("Couldn't finish", "No penalty. It stays in the plan.", c.ink) { vm.checkIn(Outcome.UNFINISHED) }
    }
    Spacer(Modifier.height(20.dp))
    AccentLink("Back to the timer", vm::cancelCheckIn, color = c.ink3, fontSize = 13.sp)
}

@Composable
private fun Option(title: String, body: String, color: Color, onClick: () -> Unit) {
    val c = Tempo.colors
    SoftBlock(onClick = onClick) {
        Text(title, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(0.dp))
        Text(body, color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** The tiny first action for this session, with "Another" to rotate it. */
@Composable
private fun StarterStep(step: String, onAnother: () -> Unit, modifier: Modifier = Modifier) {
    if (step.isEmpty()) return
    val c = Tempo.colors
    SoftBlock(modifier, radius = 18.dp, padding = 16.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("First step", color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            AccentLink("Another", onAnother, color = c.ink3, fontSize = 12.sp)
        }
        Text(step, color = c.ink, fontSize = 14.5.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** After a 5-minute sprint: carry on, stop with no penalty, or check in straight away. */
@Composable
private fun SprintDone(focus: FocusUi, vm: TempoViewModel) {
    val c = Tempo.colors
    val rest = max(5, focus.session.minutes - 5)
    Column(Modifier.padding(top = 40.dp, bottom = 24.dp)) {
        Eyebrow("5 minutes done")
        SerifTitle("That was the hard part.", Modifier.padding(top = 4.dp), size = 36.sp)
        Text(
            "You've started ${focus.session.name}. Most people find it easier to keep going now. Your call.",
            color = c.ink2, fontSize = 14.5.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 12.dp),
        )
    }
    CtaPill(
        "Keep going · $rest min",
        vm::keepGoing,
        Modifier.fillMaxWidth(),
        fontSize = 15.sp,
        contentPadding = PaddingValues(vertical = 16.dp),
    )
    Spacer(Modifier.height(10.dp))
    GhostPill(
        "Stop here",
        vm::stopAfterSprint,
        Modifier.fillMaxWidth(),
        fontSize = 14.sp,
        contentPadding = PaddingValues(vertical = 15.dp),
    )
    Text(
        "Stopping counts as a start, not a fail. ${focus.session.name} stays in your plan.",
        color = c.ink3, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 12.dp),
    )
    Spacer(Modifier.height(20.dp))
    AccentLink("It went well, check in now →", vm::checkInAfterSprint, fontSize = 13.sp)
}

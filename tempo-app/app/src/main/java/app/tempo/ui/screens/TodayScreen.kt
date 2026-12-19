package app.tempo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.planner.Role
import app.tempo.ui.SessionUi
import app.tempo.ui.Tab
import app.tempo.ui.TempoViewModel
import app.tempo.ui.UiState
import app.tempo.ui.clockText
import app.tempo.ui.components.AccentLink
import app.tempo.ui.components.CtaPill
import app.tempo.ui.components.Dot
import app.tempo.ui.components.EmptyState
import app.tempo.ui.components.Eyebrow
import app.tempo.ui.components.GhostPill
import app.tempo.ui.components.Hairline
import app.tempo.ui.components.RoundNumber
import app.tempo.ui.components.SerifTitle
import app.tempo.ui.components.SoftBlock
import app.tempo.ui.components.priorityStyle
import app.tempo.ui.reasonText
import app.tempo.ui.roleText
import app.tempo.ui.statusText
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo

@Composable
fun TodayScreen(state: UiState, vm: TempoViewModel) {
    val c = Tempo.colors
    val today = state.week.firstOrNull() ?: return
    val sessions = today.sessions
    val totalMins = sessions.sumOf { it.minutes }
    val done = sessions.count { it.done }
    val firstPending = sessions.indexOfFirst { !it.done }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Eyebrow(today.full)
                SerifTitle(
                    if (sessions.size == 1) "1 session today" else "${sessions.size} sessions today",
                    Modifier.padding(top = 4.dp),
                    size = 36.sp,
                )
            }
            GhostPill("Max ${state.settings.maxPerDay}/d", onClick = vm::cycleMaxPerDay, fontFamily = JetBrainsMono, fontSize = 12.sp)
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, color = c.ink)) { append("$totalMins min") }
                    append(" planned · $done/${sessions.size} done")
                },
                color = c.ink2,
                fontSize = 13.5.sp,
                modifier = Modifier.weight(1f),
            )
            AccentLink("7-day view →", { vm.selectTab(Tab.WEEK) })
        }
        Hairline()

        if (state.easeNotice > 0) {
            CatchUpNotice(state.easeNotice, state.easeUntil, vm)
            Hairline()
        } else if (state.easing) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Easing back in: lighter days until ${state.easeUntil}.",
                    color = c.ink2, fontSize = 12.5.sp, modifier = Modifier.weight(1f),
                )
                AccentLink("Full plan", vm::endCatchUp, fontSize = 12.5.sp)
            }
            Hairline()
        }

        if (state.missedYesterday > 0 && state.easeNotice == 0) {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state.missedYesterday == 1) "Missed yesterday's session?" else "Missed ${state.missedYesterday} sessions yesterday?",
                        color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "Already re-spread across the next 7 days, without overloading today.",
                        color = c.ink2, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                GhostPill("Got it", onClick = vm::dismissMissed, textColor = c.accent)
            }
            Hairline()
        }

        when {
            state.subjects.isEmpty() -> EmptyState(
                "No subjects yet",
                "Add the subjects you're revising and their exam dates. Tempo builds your week from them.",
                "Add a subject",
            ) { vm.selectTab(Tab.SUBJECTS) }

            sessions.isEmpty() -> EmptyState(
                if (state.todayCap == 0) "Rest day" else "Nothing planned today",
                if (state.todayCap == 0) {
                    "Today is set to zero sessions. Your plan picks up again tomorrow."
                } else {
                    "Every subject's exam has passed or has no free day left. Add a subject or check the week."
                },
            )

            else -> Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                sessions.forEachIndexed { idx, s ->
                    SessionCard(idx, s, primary = idx == firstPending, vm)
                }
            }
        }

        Spacer(Modifier.height(28.dp))
        Hairline()
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Heavy lecture day?", color = c.ink3, fontSize = 13.sp)
                Text("Sessions for today only", color = c.ink3, fontSize = 11.5.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..3).forEach { n -> RoundNumber(n, state.todayCap == n) { vm.setTodayCap(n) } }
            }
        }
    }
}

@Composable
private fun SessionCard(idx: Int, s: SessionUi, primary: Boolean, vm: TempoViewModel) {
    val c = Tempo.colors
    val pc = priorityStyle(s.priority)
    SoftBlock(Modifier.alpha(if (s.done) 0.62f else 1f)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(pc.fg)
            Spacer(Modifier.width(8.dp))
            Text(
                "Session ${idx + 1} · ${roleText(s.role)}",
                color = if (s.role == Role.BALANCE) c.low else c.ink2,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                s.startMinute?.let { "${clockText(it)} · ${s.minutes} min" } ?: "${s.minutes} min",
                color = c.ink3, fontSize = 12.5.sp, fontFamily = JetBrainsMono,
            )
        }
        Text(s.name, color = c.ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
        Text(reasonText(s), color = c.ink2, fontSize = 13.5.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (s.done) {
                Text(statusText(s.status), color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                AccentLink("Undo", { vm.undo(s.id) }, color = c.ink3, fontSize = 13.sp)
            } else {
                if (primary) {
                    CtaPill("Start session", { vm.startFocus(s) })
                } else {
                    GhostPill("Start session", { vm.startFocus(s) }, background = c.bg, fontSize = 13.5.sp,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 10.dp))
                }
                Spacer(Modifier.weight(1f))
                if (s.examIn != null) Text("Exam in ${s.examIn}d", color = c.ink3, fontSize = 12.sp, fontFamily = JetBrainsMono)
            }
        }
    }
}

/** Shown the day catch-up mode starts: no guilt, a lighter few days, and a way out. */
@Composable
private fun CatchUpNotice(missedDays: Int, until: String, vm: TempoViewModel) {
    val c = Tempo.colors
    SoftBlock(Modifier.padding(vertical = 16.dp)) {
        Text("Welcome back", color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "You missed $missedDays days in a row. That happens. Until $until your days are one session lighter, " +
                "so you can ease back in. Your most urgent subjects still come first.",
            color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CtaPill("Sounds good", vm::dismissCatchUp)
            GhostPill(
                "Keep my full plan", vm::endCatchUp, background = c.bg, fontSize = 13.5.sp,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 11.dp),
            )
        }
    }
}

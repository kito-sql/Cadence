package app.tempo.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.planner.Priority
import app.tempo.ui.TempoViewModel
import app.tempo.ui.UiState
import app.tempo.ui.clockText
import app.tempo.ui.components.AccentLink
import app.tempo.ui.components.Dot
import app.tempo.ui.components.Hairline
import app.tempo.ui.components.ScreenHeader
import app.tempo.ui.components.SoftBlock
import app.tempo.ui.components.TempoSlider
import app.tempo.ui.components.priorityStyle
import app.tempo.ui.reasonText
import app.tempo.ui.roleText
import app.tempo.ui.statusText
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo
import kotlin.math.roundToInt

@Composable
fun WeekScreen(state: UiState, vm: TempoViewModel) {
    val c = Tempo.colors
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val active = state.week.getOrNull(selected) ?: state.week.firstOrNull() ?: return

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        ScreenHeader("Adaptive schedule", "This week")

        Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            state.week.forEachIndexed { i, d ->
                val on = i == selected
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (on) c.ink else c.bg)
                        .selectable(selected = on, role = Role.Tab, onClick = { selected = i })
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(d.short, fontSize = 11.sp, color = (if (on) c.bg else c.ink).copy(alpha = if (on) 0.75f else 0.55f))
                    Text(d.number, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = JetBrainsMono, color = if (on) c.bg else c.ink)
                    Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        d.sessions.forEach { s -> Dot(if (on) c.bg else priorityStyle(s.priority).fg, 6.dp) }
                    }
                }
            }
        }
        Hairline()

        // Priority compromise
        var balance by remember(state.settings.balance) { mutableFloatStateOf(state.settings.balance.toFloat()) }
        Column(Modifier.padding(vertical = 20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Priority compromise", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(
                    when {
                        balance < 30 -> "Urgent-first"
                        balance > 70 -> "Protect neglected"
                        else -> "Balanced mix"
                    },
                    color = c.accent,
                    fontSize = 12.5.sp,
                )
            }
            TempoSlider(
                value = balance,
                onValueChange = { balance = it },
                onValueChangeFinished = { vm.setBalance(balance.roundToInt()) },
                range = 0f..100f,
                steps = 9,
            )
            Row(Modifier.fillMaxWidth()) {
                Text("Strict high-priority", color = c.ink3, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                Text("Rotate low-priority", color = c.ink3, fontSize = 11.5.sp)
            }
        }
        Hairline()

        if (state.warnings.isNotEmpty()) {
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.warnings.forEach { w ->
                    SoftBlock(radius = 16.dp, padding = 14.dp) {
                        Row {
                            Dot(c.med)
                            Spacer(Modifier.width(10.dp))
                            Text(w, color = c.ink2, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                    }
                }
            }
        }

        val totalMins = active.sessions.sumOf { it.minutes }
        val urgent = active.sessions.count { it.priority == Priority.HIGH }
        Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
            Text(active.full, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                "$totalMins min · $urgent urgent, ${active.sessions.size - urgent} balance",
                color = c.ink3, fontSize = 12.5.sp, fontFamily = JetBrainsMono,
            )
        }

        if (active.sessions.isEmpty()) {
            Hairline()
            Text("A free day. Nothing planned.", color = c.ink3, fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 18.dp))
        }
        active.sessions.forEachIndexed { idx, s ->
            Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(priorityStyle(s.priority).fg)
                        Spacer(Modifier.width(8.dp))
                        Text("Slot ${idx + 1} · ${roleText(s.role)}", color = c.ink3, fontSize = 12.5.sp)
                    }
                    Text(s.name, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    Text(reasonText(s), color = c.ink2, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${s.minutes}m", color = c.ink, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, fontFamily = JetBrainsMono)
                    s.startMinute?.let { Text(clockText(it), color = c.ink3, fontSize = 12.sp, fontFamily = JetBrainsMono, modifier = Modifier.padding(top = 2.dp)) }
                    when {
                        s.done -> Text(statusText(s.status), color = c.ink3, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        s.day == state.today -> AccentLink("Focus", { vm.startFocus(s) }, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

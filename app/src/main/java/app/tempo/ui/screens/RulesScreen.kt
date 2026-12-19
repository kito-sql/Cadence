package app.tempo.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.data.ThemeMode
import app.tempo.planner.Peak
import app.tempo.notify.Notifier
import app.tempo.ui.Tab
import app.tempo.ui.TempoViewModel
import app.tempo.ui.UiState
import app.tempo.ui.StarterSteps
import app.tempo.ui.clockText
import app.tempo.ui.components.AccentLink
import app.tempo.ui.components.ChipRow
import app.tempo.ui.components.CtaPill
import app.tempo.ui.components.GhostPill
import app.tempo.ui.components.RuleSection
import app.tempo.ui.components.ScreenHeader
import app.tempo.ui.components.Segmented
import app.tempo.ui.components.TempoSlider
import app.tempo.ui.components.TempoSwitch
import app.tempo.ui.theme.DmSans
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(state: UiState, vm: TempoViewModel) {
    val c = Tempo.colors
    val s = state.settings
    val context = LocalContext.current
    var pickTime by remember { mutableStateOf<TimeTarget?>(null) }
    var confirmImport by remember { mutableStateOf(false) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setReminder(true, s.reminderMinute)
        else vm.showToast("Notifications are off for Tempo, so reminders can't be shown. You can allow them in system settings.")
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { vm.exportTo(context.contentResolver, it) }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importFrom(context.contentResolver, it) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        ScreenHeader("Scheduler guardrails", "Daily rules")

        RuleSection("Max sessions per day", "Hard ceiling so your timetable never turns into an impossible wall.") {
            Segmented(listOf(1, 2, 3), s.maxPerDay, { "$it / day" }, vm::setMaxPerDay)
        }

        RuleSection("Default session length", "Balance slots run at about 70% of this.") {
            ChipRow(listOf(25, 45, 60), s.sessionMinutes, { "${it}m" }, vm::setSessionMinutes)
        }

        var net by remember(s.safetyNetDays) { mutableFloatStateOf(s.safetyNetDays.toFloat()) }
        RuleSection(
            "Low-priority safety net",
            "Medium and low-priority subjects rotate into a balance slot before going cold. Never more than half your week.",
            trailing = {
                Text("Every ${net.roundToInt()}d", color = c.accent, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, fontFamily = JetBrainsMono)
            },
        ) {
            TempoSlider(net, { net = it }, { vm.setSafetyNet(net.roundToInt()) }, 2f..7f, steps = 4)
        }

        RuleSection(
            "Lighter Sunday",
            "Cap Sunday to 1 calm review slot.",
            trailing = { TempoSwitch(s.lighterSunday, vm::setLighterSunday, "Lighter Sunday") },
        )

        RuleSection("Weekly pattern", "Fewer sessions on busy days. Tap a day to step it down; 0 makes it a rest day.") {
            WeekPattern(state.weekPattern, vm::cycleWeekday)
        }

        RuleSection(
            "Best focus time",
            "Tempo puts your hardest session where you think most clearly, and suggests a start time for each session.",
        ) {
            Segmented(
                listOf(Peak.NONE, Peak.MORNING, Peak.AFTERNOON, Peak.EVENING),
                s.peak,
                ::peakLabel,
                vm::setPeak,
            )
            if (s.peak != Peak.NONE) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostPill("Weekdays from ${clockText(s.weekdayStartMinute)}", { pickTime = TimeTarget.WEEKDAY })
                    GhostPill("Weekends from ${clockText(s.weekendStartMinute)}", { pickTime = TimeTarget.WEEKEND })
                }
            }
        }

        RuleSection(
            "Ease back in after missed days",
            "After 2 or more missed days in a row, the next 3 days get one session fewer. Never right before an exam.",
            trailing = { TempoSwitch(s.easeBackIn, vm::setEaseBackIn, "Ease back in after missed days") },
        )

        RuleSection("Your starter steps", "Focus suggests a tiny first action for each session. Add your own and they're mixed in.") {
            CustomSteps(s.customSteps, vm::addCustomStep, vm::removeCustomStep)
        }

        RuleSection(
            "Daily reminder",
            if (s.reminderOn) "A notification listing today's sessions." else "Off. Turn on for a daily nudge with today's plan.",
            trailing = {
                TempoSwitch(
                    s.reminderOn,
                    { on ->
                        if (on && Build.VERSION.SDK_INT >= 33 && !Notifier.canPost(context)) {
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.setReminder(on, s.reminderMinute)
                        }
                    },
                    "Daily reminder",
                )
            },
        ) {
            if (s.reminderOn) {
                GhostPill(
                    "%02d:%02d".format(s.reminderMinute / 60, s.reminderMinute % 60),
                    { pickTime = TimeTarget.REMINDER },
                    fontFamily = JetBrainsMono,
                    fontSize = 14.sp,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        RuleSection("Appearance") {
            Segmented(
                listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK),
                s.theme,
                { when (it) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" } },
                vm::setTheme,
            )
        }

        RuleSection(
            "Backup",
            "Your plan is saved on this phone and in Android backup. Export a file to move it to another phone by hand.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostPill("Export", { exportLauncher.launch("tempo-backup-${LocalDate.now()}.json") })
                GhostPill("Import", { confirmImport = true })
            }
        }

        Text(
            "How Tempo plans: each subject is scored by priority × weakness × how close its exam is. " +
                "Every subject gets at least one session a week, the day before an exam is reserved for it, " +
                "and missed sessions are re-spread automatically.",
            color = c.ink3, fontSize = 12.5.sp, lineHeight = 18.sp,
        )
        Spacer(Modifier.height(24.dp))
        CtaPill(
            "View updated timetable",
            { vm.selectTab(Tab.WEEK) },
            modifier = Modifier.fillMaxWidth(),
            fontSize = 15.sp,
            contentPadding = PaddingValues(vertical = 16.dp),
        )
    }

    pickTime?.let { target ->
        val initial = when (target) {
            TimeTarget.REMINDER -> s.reminderMinute
            TimeTarget.WEEKDAY -> s.weekdayStartMinute
            TimeTarget.WEEKEND -> s.weekendStartMinute
        }
        val timeState = rememberTimePickerState(initial / 60, initial % 60)
        AlertDialog(
            onDismissRequest = { pickTime = null },
            confirmButton = {
                TextButton(onClick = {
                    val minute = timeState.hour * 60 + timeState.minute
                    when (target) {
                        TimeTarget.REMINDER -> vm.setReminder(true, minute)
                        TimeTarget.WEEKDAY -> vm.setStudyStart(weekend = false, minute)
                        TimeTarget.WEEKEND -> vm.setStudyStart(weekend = true, minute)
                    }
                    pickTime = null
                }) { Text("Set", color = c.accent) }
            },
            dismissButton = { TextButton(onClick = { pickTime = null }) { Text("Cancel", color = c.ink2) } },
            title = if (target == TimeTarget.REMINDER) null else {
                { Text(if (target == TimeTarget.WEEKDAY) "Usual start, Monday to Friday" else "Usual start, weekends", fontSize = 16.sp) }
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    TimePicker(
                        state = timeState,
                        colors = TimePickerDefaults.colors(
                            selectorColor = c.accent,
                            clockDialColor = c.surface,
                            timeSelectorSelectedContainerColor = c.accentSoft,
                            timeSelectorSelectedContentColor = c.ink,
                            timeSelectorUnselectedContainerColor = c.surface,
                        ),
                    )
                }
            },
            containerColor = c.bg,
        )
    }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("Replace your plan?") },
            text = { Text("Importing a backup replaces all subjects, sessions and history on this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmImport = false
                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }) { Text("Choose file", color = c.accent) }
            },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("Cancel", color = c.ink2) } },
            containerColor = c.bg,
        )
    }
}

private enum class TimeTarget { REMINDER, WEEKDAY, WEEKEND }

private fun peakLabel(p: Peak): String = when (p) {
    Peak.NONE -> "Not set"
    Peak.MORNING -> "Morning"
    Peak.AFTERNOON -> "Afternoon"
    Peak.EVENING -> "Evening"
}

/** Seven tappable days, Monday first, each showing its usual number of sessions. */
@Composable
private fun WeekPattern(pattern: List<Int>, onTap: (Int) -> Unit) {
    val c = Tempo.colors
    val letters = listOf("M", "T", "W", "T", "F", "S", "S")
    val names = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        pattern.forEachIndexed { dow, n ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(letters[dow], color = c.ink3, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (n == 0) c.bg else c.surface)
                        .border(1.dp, if (n == 0) c.line else Color.Transparent, CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "Change ${names[dow]}") { onTap(dow) }
                        .semantics { contentDescription = "${names[dow]}: ${if (n == 0) "rest day" else "$n sessions"}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (n == 0) "–" else "$n", color = if (n == 0) c.ink3 else c.ink, fontSize = 14.sp, fontFamily = JetBrainsMono)
                }
            }
        }
    }
    val total = pattern.sum()
    Text(
        "$total ${if (total == 1) "session" else "sessions"} in a usual week",
        color = c.ink3, fontSize = 12.5.sp, modifier = Modifier.padding(top = 10.dp),
    )
}

/** The student's own starter steps: a list with Remove, and a field to add one. */
@Composable
private fun CustomSteps(steps: List<String>, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    val c = Tempo.colors
    var text by remember { mutableStateOf("") }
    steps.forEach { step ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(step, color = c.ink, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            AccentLink("Remove", { onRemove(step) }, color = c.ink3, fontSize = 12.5.sp)
        }
    }
    if (steps.size < StarterSteps.MAX_CUSTOM) {
        val submit = {
            onAdd(text)
            text = ""
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = text,
                onValueChange = { text = it.take(StarterSteps.MAX_LENGTH) },
                singleLine = true,
                textStyle = TextStyle(color = c.ink, fontSize = 14.sp, fontFamily = DmSans),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.bg)
                            .border(1.dp, c.line, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (text.isEmpty()) Text("e.g. Open tutorial sheet 4", color = c.ink3, fontSize = 14.sp)
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            GhostPill("Add", submit, textColor = if (text.isBlank()) c.ink3 else c.accent)
        }
    }
}

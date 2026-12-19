package app.tempo.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.data.SubjectEntity
import app.tempo.planner.Priority
import app.tempo.ui.SubjectUi
import app.tempo.ui.TempoViewModel
import app.tempo.ui.UiState
import app.tempo.ui.components.AccentLink
import app.tempo.ui.components.CtaPill
import app.tempo.ui.components.Hairline
import app.tempo.ui.components.ScreenHeader
import app.tempo.ui.components.SoftBlock
import app.tempo.ui.components.priorityStyle
import app.tempo.ui.theme.DmSans
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DAY_MS = 86_400_000L
fun examLabel(day: Int): String =
    LocalDate.ofEpochDay(day.toLong()).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))

@Composable
fun SubjectsScreen(state: UiState, vm: TempoViewModel) {
    val c = Tempo.colors
    var adding by rememberSaveable { mutableStateOf(state.subjects.isEmpty()) }
    var editing by remember { mutableStateOf<SubjectUi?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
        ScreenHeader("Priority weights", "Subjects") {
            AccentLink(if (adding) "Cancel" else "+ Add", { adding = !adding })
        }

        if (adding) {
            SoftBlock(Modifier.padding(bottom = 24.dp)) {
                SubjectForm(
                    today = state.today,
                    submitLabel = "Add & recalculate",
                    onSubmit = { name, p, exam, w ->
                        vm.addSubject(name, p, exam, w)
                        adding = false
                    },
                )
            }
        }

        Text(
            "Tap a priority pill to cycle High → Medium → Low and re-optimise the week. Tap a subject to edit it.",
            color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(bottom = 16.dp),
        )

        state.subjects.forEach { s -> SubjectRow(s, onEdit = { editing = s }, onCycle = { vm.cyclePriority(s.entity.id) }) }
        if (state.subjects.isNotEmpty()) Hairline()

        if (state.archived.isNotEmpty()) {
            Text(
                "Finished exams", color = c.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 32.dp, bottom = 8.dp),
            )
            state.archived.forEach { s ->
                Hairline()
                Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.entity.name, color = c.ink2, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            s.entity.examDay?.let { "Exam ${examLabel(it)}" } ?: "No exam date",
                            color = c.ink3, fontSize = 12.5.sp, fontFamily = JetBrainsMono,
                        )
                    }
                    AccentLink("Restore", { vm.setArchived(s.entity.id, false) }, fontSize = 13.sp)
                }
            }
        }
    }

    editing?.let { s -> EditSubjectSheet(s, state.today, vm) { editing = null } }
}

@Composable
private fun SubjectRow(s: SubjectUi, onEdit: () -> Unit, onCycle: () -> Unit) {
    val c = Tempo.colors
    val pc = priorityStyle(s.priority)
    Hairline()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.entity.name, color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val exam = when (val e = s.examIn) {
                null -> "No exam date"
                0 -> "Exam today"
                else -> "Exam ${e}d"
            }
            val seen = when (val d = s.daysSince) {
                null -> "Not revised yet"
                0 -> "Last seen today"
                else -> "Last seen ${d}d ago"
            }
            Text("$exam · $seen", color = c.ink3, fontSize = 12.5.sp, fontFamily = JetBrainsMono, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            pc.label,
            color = pc.fg,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(pc.soft)
                .clickable(role = Role.Button, onClickLabel = "Change priority", onClick = onCycle)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** Name, exam date, priority and confidence. Used by the add form, the edit sheet and onboarding. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectForm(
    today: Int,
    submitLabel: String,
    onSubmit: (name: String, priority: Priority, examDay: Int?, weakness: Double) -> Unit,
    initial: SubjectEntity? = null,
) {
    val c = Tempo.colors
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var priority by rememberSaveable(initial?.id) { mutableStateOf(initial?.priorityEnum() ?: Priority.MEDIUM) }
    var examDay by rememberSaveable(initial?.id) { mutableStateOf(initial?.examDay ?: (today + 21)) }
    var hasExam by rememberSaveable(initial?.id) { mutableStateOf(initial == null || initial.examDay != null) }
    // Confidence 1 (shaky) to 5 (solid) maps to weakness 5 to 1.
    var confidence by rememberSaveable(initial?.id) {
        mutableStateOf(initial?.let { (6 - it.weakness).toInt().coerceIn(1, 5) } ?: 3)
    }
    var pickDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            Text("Subject name", color = c.ink2, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 6.dp))
            BasicTextField(
                value = name,
                onValueChange = { name = it.take(60); error = null },
                singleLine = true,
                textStyle = TextStyle(color = c.ink, fontSize = 14.5.sp, fontFamily = DmSans),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                decorationBox = { inner ->
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.bg)
                            .border(1.dp, c.line, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        if (name.isEmpty()) Text("e.g. Control Systems", color = c.ink3, fontSize = 14.5.sp)
                        inner()
                    }
                },
            )
            error?.let { Text(it, color = c.high, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp)) }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Exam date", color = c.ink2, fontSize = 13.sp, modifier = Modifier.weight(1f))
            if (hasExam) {
                SmallChip(examLabel(examDay), selected = true) { pickDate = true }
                Spacer(Modifier.width(6.dp))
                SmallChip("None", selected = false) { hasExam = false }
            } else {
                SmallChip("Set date", selected = false) { hasExam = true; pickDate = true }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Priority", color = c.ink2, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Priority.HIGH to "High", Priority.MEDIUM to "Med", Priority.LOW to "Low").forEach { (p, label) ->
                    SmallChip(label, priority == p) { priority = p }
                }
            }
        }

        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("How confident are you?", color = c.ink2, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(
                    when (confidence) { 1 -> "Very shaky"; 2 -> "Shaky"; 3 -> "Okay"; 4 -> "Good"; else -> "Solid" },
                    color = c.ink3, fontSize = 12.5.sp,
                )
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { n ->
                    val on = n == confidence
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) c.ink else c.bg)
                            .selectable(selected = on, role = Role.RadioButton, onClick = { confidence = n }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$n", color = if (on) c.bg else c.ink2, fontFamily = JetBrainsMono, fontSize = 13.sp)
                    }
                }
            }
        }

        CtaPill(
            submitLabel,
            onClick = {
                val trimmed = name.trim()
                if (trimmed.isEmpty()) {
                    error = "Enter a subject name first."
                } else {
                    onSubmit(trimmed, priority, if (hasExam) examDay else null, (6 - confidence).toDouble())
                    if (initial == null) {
                        name = ""
                        confidence = 3
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            fontSize = 14.sp,
            contentPadding = PaddingValues(vertical = 13.dp),
        )
    }

    if (pickDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = examDay * DAY_MS,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DAY_MS > today
                override fun isSelectableYear(year: Int) = year >= LocalDate.ofEpochDay(today.toLong()).year
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { examDay = (it / DAY_MS).toInt(); hasExam = true }
                    pickDate = false
                }) { Text("Set exam date", color = c.accent) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel", color = c.ink2) } },
        ) {
            DatePicker(state = pickerState, title = { Text("Exam date", Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

@Composable
private fun SmallChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Tempo.colors
    Text(
        text,
        color = if (selected) c.bg else c.ink2,
        fontSize = 12.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) c.ink else c.bg)
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditSubjectSheet(s: SubjectUi, today: Int, vm: TempoViewModel, onClose: () -> Unit) {
    val c = Tempo.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = c.surface) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Text("Edit subject", color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 16.dp))
            SubjectForm(
                today = today,
                submitLabel = "Save & recalculate",
                initial = s.entity,
                onSubmit = { name, p, exam, w ->
                    vm.saveSubject(s.entity.copy(name = name, priority = p.name, examDay = exam, weakness = w))
                    onClose()
                },
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                AccentLink("Mark exam finished", { vm.setArchived(s.entity.id, true); onClose() }, color = c.ink2, fontSize = 13.sp)
                AccentLink("Delete", { confirmDelete = true }, color = c.high, fontSize = 13.sp)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${s.entity.name}?") },
            text = { Text("Its sessions and check-in history are removed too. To keep the history, mark the exam finished instead.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteSubject(s.entity.id, s.entity.name); confirmDelete = false; onClose() }) {
                    Text("Delete", color = c.high)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = c.ink2) } },
            containerColor = c.bg,
        )
    }
}

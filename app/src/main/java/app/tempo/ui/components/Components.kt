package app.tempo.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tempo.planner.Priority
import app.tempo.ui.theme.DmSans
import app.tempo.ui.theme.InstrumentSerif
import app.tempo.ui.theme.JetBrainsMono
import app.tempo.ui.theme.Tempo

/** Small caption above a headline: "Thu, Dec 17", "Priority weights". */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = Tempo.colors.ink3, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = DmSans)
}

/** Editorial serif headline. */
@Composable
fun SerifTitle(text: String, modifier: Modifier = Modifier, size: TextUnit = 34.sp) {
    Text(
        text,
        modifier = modifier,
        color = Tempo.colors.ink,
        fontSize = size,
        lineHeight = (size.value * 1.08f).sp,
        fontFamily = InstrumentSerif,
        letterSpacing = (-0.3).sp,
    )
}

@Composable
fun ScreenHeader(eyebrow: String, title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Eyebrow(eyebrow)
            SerifTitle(title, Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = HorizontalDivider(modifier, thickness = 1.dp, color = Tempo.colors.line)

/** `.soft-block`: the rounded surface card. */
@Composable
fun SoftBlock(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    padding: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tempo.colors.surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** `.cta-pill`: the black (white in dark mode) primary button. */
@Composable
fun CtaPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 13.5.sp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
    enabled: Boolean = true,
) {
    val c = Tempo.colors
    Box(
        modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (enabled) c.ctaBg else c.ctaBg.copy(alpha = 0.35f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = c.ctaFg, fontSize = fontSize, fontWeight = FontWeight.SemiBold, fontFamily = DmSans)
    }
}

/** `.ghost-pill`: the quiet secondary button. */
@Composable
fun GhostPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color = Tempo.colors.ink,
    background: Color = Tempo.colors.surface,
    fontSize: TextUnit = 13.sp,
    fontFamily: FontFamily = DmSans,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
) {
    Box(
        modifier
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = textColor, fontSize = fontSize, fontWeight = FontWeight.Medium, fontFamily = fontFamily)
    }
}

/** A text-only link in the accent colour: "7-day view →". */
@Composable
fun AccentLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, fontSize: TextUnit = 13.5.sp, color: Color = Tempo.colors.accent) {
    Text(
        text,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp),
        color = color,
        fontSize = fontSize,
        fontWeight = FontWeight.SemiBold,
        fontFamily = DmSans,
    )
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

data class PriorityStyle(val fg: Color, val soft: Color, val label: String)

@Composable
fun priorityStyle(p: Priority): PriorityStyle {
    val c = Tempo.colors
    return when (p) {
        Priority.HIGH -> PriorityStyle(c.high, c.highSoft, "High")
        Priority.MEDIUM -> PriorityStyle(c.med, c.medSoft, "Medium")
        Priority.LOW -> PriorityStyle(c.low, c.lowSoft, "Low")
    }
}

/** Pill-shaped segmented control (`soft-block p-1 grid`), as used for "Max sessions per day". */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Tempo.colors
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(c.surface).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) c.bg else Color.Transparent, label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(o) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), color = if (on) c.ink else c.ink3, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, fontFamily = DmSans)
            }
        }
    }
}

/** A row of solid chips (session length 25m / 45m / 60m). */
@Composable
fun <T> ChipRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, mono: Boolean = true) {
    val c = Tempo.colors
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (on) c.ink else c.surface)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(o) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o),
                    color = if (on) c.bg else c.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = if (mono) JetBrainsMono else DmSans,
                )
            }
        }
    }
}

/** Small round number buttons ("Heavy lecture day?" 1 / 2 / 3). */
@Composable
fun RoundNumber(n: Int, selected: Boolean, onClick: () -> Unit) {
    val c = Tempo.colors
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (selected) c.ink else c.surface)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("$n", color = if (selected) c.bg else c.ink2, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFamily = JetBrainsMono)
    }
}

/** The design's custom switch (Lighter Sunday). */
@Composable
fun TempoSwitch(checked: Boolean, onChange: (Boolean) -> Unit, contentDescription: String) {
    val c = Tempo.colors
    val track by animateColorAsState(if (checked) c.accent else c.surfaceHover, label = "switch")
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(track)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics { this.contentDescription = contentDescription }
            .padding(4.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(20.dp).shadow(1.dp, CircleShape).clip(CircleShape).background(Color.White))
    }
}

@Composable
fun TempoSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    modifier: Modifier = Modifier,
) {
    val c = Tempo.colors
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = range,
        steps = steps,
        modifier = modifier.fillMaxWidth(),
        colors = SliderDefaults.colors(
            thumbColor = c.accent,
            activeTrackColor = c.accent,
            inactiveTrackColor = c.surfaceHover,
            activeTickColor = c.accentSoft,
            inactiveTickColor = c.line,
        ),
    )
}

/** A titled section with a hairline under it, as on the Rules screen. */
@Composable
fun RuleSection(title: String, description: String? = null, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit = {}) {
    val c = Tempo.colors
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = c.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                if (description != null) {
                    Text(description, color = c.ink2, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp))
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
    Hairline()
    Spacer(Modifier.height(24.dp))
}

/** Centred empty-state block with an optional action. */
@Composable
fun EmptyState(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    val c = Tempo.colors
    SoftBlock(Modifier.padding(top = 24.dp)) {
        Text(title, color = c.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = c.ink2, fontSize = 13.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp))
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            CtaPill(action, onAction)
        }
    }
}

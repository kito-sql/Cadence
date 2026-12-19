package app.tempo

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.tempo.data.ThemeMode
import app.tempo.ui.Tab
import app.tempo.ui.TempoViewModel
import app.tempo.ui.ToastMsg
import app.tempo.ui.components.Hairline
import app.tempo.ui.screens.FocusScreen
import app.tempo.ui.screens.OnboardingScreen
import app.tempo.ui.screens.RulesScreen
import app.tempo.ui.screens.SubjectsScreen
import app.tempo.ui.screens.TodayScreen
import app.tempo.ui.screens.WeekScreen
import app.tempo.ui.theme.Tempo
import app.tempo.ui.theme.TempoIcons
import app.tempo.ui.theme.TempoTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as TempoApp).container
        setContent {
            val vm: TempoViewModel = viewModel(factory = viewModelFactory { initializer { TempoViewModel(container) } })
            TempoRoot(vm, onDarkChanged = { dark ->
                val style = if (dark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            })
        }
    }
}

@Composable
fun TempoRoot(vm: TempoViewModel, onDarkChanged: (Boolean) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val tab by vm.tab.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }

    val dark = when (state.settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    LaunchedEffect(dark) { onDarkChanged(dark) }

    TempoTheme(dark) {
        val c = Tempo.colors
        Box(Modifier.fillMaxSize().background(c.bg)) {
            if (!state.loaded) return@Box
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).imePadding()) {
                    if (!state.settings.onboarded) {
                        OnboardingScreen(state, vm)
                    } else {
                        if (tab != Tab.TODAY) BackHandler { vm.selectTab(Tab.TODAY) }
                        Crossfade(tab, label = "tab") { t ->
                            when (t) {
                                Tab.TODAY -> TodayScreen(state, vm)
                                Tab.WEEK -> WeekScreen(state, vm)
                                Tab.FOCUS -> FocusScreen(state, vm)
                                Tab.SUBJECTS -> SubjectsScreen(state, vm)
                                Tab.RULES -> RulesScreen(state, vm)
                            }
                        }
                    }
                    ToastHost(toast, vm, Modifier.align(Alignment.BottomCenter))
                }
                if (state.settings.onboarded) BottomBar(tab, vm::selectTab)
            }
        }
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    val c = Tempo.colors
    Column(Modifier.fillMaxWidth().background(c.bg).navigationBarsPadding()) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { t ->
                val on = t == current
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(t) })
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(TempoIcons.get(t.name.lowercase(), on), contentDescription = null, tint = if (on) c.ink else c.ink3)
                    Text(
                        t.label,
                        fontSize = 11.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) c.ink else c.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToastHost(toast: ToastMsg?, vm: TempoViewModel, modifier: Modifier) {
    val c = Tempo.colors
    LaunchedEffect(toast?.id) {
        val id = toast?.id ?: return@LaunchedEffect
        delay(3_200)
        vm.clearToast(id)
    }
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
        modifier = modifier.padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(
            toast?.text.orEmpty(),
            color = c.toastFg,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(12.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(c.toastBg)
                .padding(horizontal = 18.dp, vertical = 13.dp),
        )
    }
}

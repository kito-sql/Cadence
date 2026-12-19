package app.tempo.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.tempo.planner.Peak
import app.tempo.planner.Rules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val onboarded: Boolean = false,
    val maxPerDay: Int = 3,
    val sessionMinutes: Int = 45,
    val balance: Int = 50,
    val safetyNetDays: Int = 4,
    val lighterSunday: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val reminderOn: Boolean = false,
    /** Minutes after midnight for the daily reminder. */
    val reminderMinute: Int = 17 * 60,
    /** Last epoch day the app ran its day rollover. */
    val lastOpenedDay: Int = -1,
    /** Day on which the "missed yesterday" strip should show, and how many were missed. */
    val missedNoticeDay: Int = -1,
    val missedCount: Int = 0,
    /** Focus timer: the session being focused on, or -1. */
    val focusSessionId: Long = -1,
    /** Wall-clock end time while running, or 0 when paused. */
    val focusEndAt: Long = 0,
    /** Seconds left while paused. */
    val focusRemaining: Int = 0,
    /** True once the timer ends or the student taps Finish: show the check-in. */
    val focusCheckIn: Boolean = false,
    /** True while the focus timer is a 5-minute "just start" sprint. */
    val focusSprint: Boolean = false,
    /** Sessions allowed on each weekday, Monday first. */
    val weekdayCaps: List<Int> = List(7) { 3 },
    val peak: Peak = Peak.NONE,
    val weekdayStartMinute: Int = 17 * 60,
    val weekendStartMinute: Int = 10 * 60,
    /** Catch-up mode after two or more missed days in a row. */
    val easeBackIn: Boolean = true,
    /** Last day of the current catch-up period, or -1. */
    val easeUntilDay: Int = -1,
    /** Day on which the "welcome back" notice shows, and how many days were missed. */
    val easeNoticeDay: Int = -1,
    val easeMissedDays: Int = 0,
    /** The student's own starter steps, offered alongside the built-in ones. */
    val customSteps: List<String> = emptyList(),
) {
    fun toRules() = Rules(
        maxPerDay = maxPerDay,
        sessionMinutes = sessionMinutes,
        balance = balance,
        safetyNetDays = safetyNetDays,
        lighterSunday = lighterSunday,
        weekdayCaps = weekdayCaps,
        easeUntilDay = easeUntilDay.takeIf { it >= 0 },
        peak = peak,
        weekdayStartMinute = weekdayStartMinute,
        weekendStartMinute = weekendStartMinute,
    )
}

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsStore(private val context: Context) {
    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val maxPerDay = intPreferencesKey("max_per_day")
        val sessionMinutes = intPreferencesKey("session_minutes")
        val balance = intPreferencesKey("balance")
        val safetyNet = intPreferencesKey("safety_net_days")
        val lighterSunday = booleanPreferencesKey("lighter_sunday")
        val theme = stringPreferencesKey("theme")
        val reminderOn = booleanPreferencesKey("reminder_on")
        val reminderMinute = intPreferencesKey("reminder_minute")
        val lastOpenedDay = intPreferencesKey("last_opened_day")
        val missedNoticeDay = intPreferencesKey("missed_notice_day")
        val missedCount = intPreferencesKey("missed_count")
        val focusSessionId = longPreferencesKey("focus_session_id")
        val focusEndAt = longPreferencesKey("focus_end_at")
        val focusRemaining = intPreferencesKey("focus_remaining")
        val focusCheckIn = booleanPreferencesKey("focus_check_in")
        val focusSprint = booleanPreferencesKey("focus_sprint")
        val weekdayCaps = stringPreferencesKey("weekday_caps")
        val peak = stringPreferencesKey("peak")
        val weekdayStart = intPreferencesKey("weekday_start")
        val weekendStart = intPreferencesKey("weekend_start")
        val easeBackIn = booleanPreferencesKey("ease_back_in")
        val easeUntilDay = intPreferencesKey("ease_until_day")
        val easeNoticeDay = intPreferencesKey("ease_notice_day")
        val easeMissedDays = intPreferencesKey("ease_missed_days")
        val customSteps = stringPreferencesKey("custom_steps")
    }

    val flow: Flow<Settings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): Settings = flow.first()

    suspend fun update(transform: (Settings) -> Settings) {
        context.dataStore.edit { prefs ->
            val s = transform(prefs.toSettings())
            prefs[K.onboarded] = s.onboarded
            prefs[K.maxPerDay] = s.maxPerDay
            prefs[K.sessionMinutes] = s.sessionMinutes
            prefs[K.balance] = s.balance
            prefs[K.safetyNet] = s.safetyNetDays
            prefs[K.lighterSunday] = s.lighterSunday
            prefs[K.theme] = s.theme.name
            prefs[K.reminderOn] = s.reminderOn
            prefs[K.reminderMinute] = s.reminderMinute
            prefs[K.lastOpenedDay] = s.lastOpenedDay
            prefs[K.missedNoticeDay] = s.missedNoticeDay
            prefs[K.missedCount] = s.missedCount
            prefs[K.focusSessionId] = s.focusSessionId
            prefs[K.focusEndAt] = s.focusEndAt
            prefs[K.focusRemaining] = s.focusRemaining
            prefs[K.focusCheckIn] = s.focusCheckIn
            prefs[K.focusSprint] = s.focusSprint
            prefs[K.weekdayCaps] = s.weekdayCaps.joinToString(",")
            prefs[K.peak] = s.peak.name
            prefs[K.weekdayStart] = s.weekdayStartMinute
            prefs[K.weekendStart] = s.weekendStartMinute
            prefs[K.easeBackIn] = s.easeBackIn
            prefs[K.easeUntilDay] = s.easeUntilDay
            prefs[K.easeNoticeDay] = s.easeNoticeDay
            prefs[K.easeMissedDays] = s.easeMissedDays
            prefs[K.customSteps] = s.customSteps.joinToString(STEP_SEPARATOR)
        }
    }

    private fun Preferences.toSettings(): Settings {
        val d = Settings()
        return Settings(
            onboarded = this[K.onboarded] ?: d.onboarded,
            maxPerDay = (this[K.maxPerDay] ?: d.maxPerDay).coerceIn(1, 3),
            sessionMinutes = this[K.sessionMinutes] ?: d.sessionMinutes,
            balance = (this[K.balance] ?: d.balance).coerceIn(0, 100),
            safetyNetDays = (this[K.safetyNet] ?: d.safetyNetDays).coerceIn(2, 7),
            lighterSunday = this[K.lighterSunday] ?: d.lighterSunday,
            theme = runCatching { ThemeMode.valueOf(this[K.theme] ?: "") }.getOrDefault(d.theme),
            reminderOn = this[K.reminderOn] ?: d.reminderOn,
            reminderMinute = this[K.reminderMinute] ?: d.reminderMinute,
            lastOpenedDay = this[K.lastOpenedDay] ?: d.lastOpenedDay,
            missedNoticeDay = this[K.missedNoticeDay] ?: d.missedNoticeDay,
            missedCount = this[K.missedCount] ?: d.missedCount,
            focusSessionId = this[K.focusSessionId] ?: d.focusSessionId,
            focusEndAt = this[K.focusEndAt] ?: d.focusEndAt,
            focusRemaining = this[K.focusRemaining] ?: d.focusRemaining,
            focusCheckIn = this[K.focusCheckIn] ?: d.focusCheckIn,
            focusSprint = this[K.focusSprint] ?: d.focusSprint,
            weekdayCaps = parseCaps(this[K.weekdayCaps]) ?: d.weekdayCaps,
            peak = runCatching { Peak.valueOf(this[K.peak] ?: "") }.getOrDefault(d.peak),
            weekdayStartMinute = (this[K.weekdayStart] ?: d.weekdayStartMinute).coerceIn(0, 23 * 60 + 59),
            weekendStartMinute = (this[K.weekendStart] ?: d.weekendStartMinute).coerceIn(0, 23 * 60 + 59),
            easeBackIn = this[K.easeBackIn] ?: d.easeBackIn,
            easeUntilDay = this[K.easeUntilDay] ?: d.easeUntilDay,
            easeNoticeDay = this[K.easeNoticeDay] ?: d.easeNoticeDay,
            easeMissedDays = this[K.easeMissedDays] ?: d.easeMissedDays,
            customSteps = this[K.customSteps]?.split(STEP_SEPARATOR)?.filter { it.isNotBlank() } ?: d.customSteps,
        )
    }
}

private const val STEP_SEPARATOR = "\u001F"

/** "3,0,3,1,3,2,3" → seven caps, or null if the text is malformed. */
internal fun parseCaps(text: String?): List<Int>? {
    val caps = text?.split(",")?.map { it.trim().toIntOrNull() ?: return null } ?: return null
    return caps.takeIf { it.size == 7 }?.map { it.coerceIn(0, 3) }
}

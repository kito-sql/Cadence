# Cadence (Tempo) — Smart Exam Revision Timetabler

> **Revision that bends, not breaks.**  
> A native Kotlin & Jetpack Compose Android app that builds a 7-day adaptive study plan across your exams—prioritizing urgent subjects, rotating lower-priority topics before they go cold, and automatically re-planning after every check-in, missed day, or rule change.

---

## Features

- **Adaptive 7-Day Planner (`:core:planner`)** — Deterministic scheduling engine written in pure Kotlin. Scores subjects by `importance × weakness × urgency`, guarantees minimum coverage and a configurable low-priority safety net (2–7 days), reserves exam-eve slots, and allocates remaining capacity via the D'Hondt method.
- **Five Core Screens**
  - **Today** — Ordered daily sessions (`Must revise`, `Steady pace`, `Balance slot`, `Exam eve`) with plain-language reasons, a one-day session cap override (`Max X/d`), and missed-day rollover notices.
  - **Week** — 7-day session strip, priority compromise slider (`Strict high-priority` ↔ `Balanced mix` ↔ `Rotate low-priority`), and per-day breakdown.
  - **Focus** — Persistent countdown timer (survives app closing), `+5m`, pause/resume, background "time's up" notification, and one-tap check-ins (**Solid**, **Shaky**, **Couldn't finish**) with **Undo**.
  - **Subjects** — Exam-date sorted list with quick-tap priority cycling (`High → Medium → Low`), confidence setting, add/edit bottom sheet, archive, and delete.
  - **Rules** — Daily max sessions (`1–3`), default session length (`25`, `45`, `60` min), low-priority safety net, **Lighter Sunday** cap, daily reminder time picker, theme (`System` / `Light` / `Dark`), and JSON backup export/import.
- **100% Offline & Private** — No accounts, no network permissions, no tracking. All subjects, schedules, check-in logs, and settings stay locally on your device with JSON export/import.

---

## Screenshots

| Onboarding | Today | Focus Timer |
| :---: | :---: | :---: |
| ![Onboarding](screenshots/01-onboarding-welcome.png) | ![Today](screenshots/03-today.png) | ![Focus](screenshots/04-focus.png) |

| Week View | Subjects | Rules |
| :---: | :---: | :---: |
| ![Week](screenshots/07-week.png) | ![Subjects](screenshots/08-subjects.png) | ![Rules](screenshots/09-rules.png) |

| Today (Dark) | Week (Dark) |
| :---: | :---: |
| ![Today Dark](screenshots/10-today-dark.png) | ![Week Dark](screenshots/11-week-dark.png) |

---

## Architecture & Project Structure

```text
.
├── app/                              # Android application module (:app)
│   ├── schemas/                      # Exported Room database schemas
│   └── src/
│       ├── main/java/app/tempo/
│       │   ├── data/                 # Room entities/DAO, DataStore settings, repository, JSON backup
│       │   ├── notify/               # Notification channels, AlarmManager scheduling, receivers
│       │   └── ui/                   # TempoViewModel, Compose screens, reusable components, theme
│       └── test/java/app/tempo/      # Repository, starter-steps & Robolectric Compose screenshot tests
├── core/
│   └── planner/                      # Pure-Kotlin scheduling module (:core:planner, zero Android deps)
│       └── src/
│           ├── main/kotlin/app/tempo/planner/   # Model.kt, Planner.kt
│           └── test/kotlin/app/tempo/planner/   # PlannerTest.kt
├── gradle/                           # Gradle Wrapper & version catalog (libs.versions.toml)
├── licenses/                         # Bundled SIL Open Font Licenses (DM Sans, Instrument Serif, JetBrains Mono)
├── screenshots/                      # Rendered light & dark UI snapshots from ScreenshotTest
├── build.gradle.kts
└── settings.gradle.kts
```

**Data flow:** `Compose UI` → `TempoViewModel` → `TempoRepository` (Room transactions + re-plan triggers) → `Planner` (pure Kotlin deterministic planner).

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin `2.4.21` |
| **UI** | Jetpack Compose (BOM `2026.09.00`), Material 3 |
| **Build** | Android Gradle Plugin `9.5.3`, KSP `2.3.16`, Gradle `9.9.4`, JDK `21` (JVM target `17`) |
| **SDK Targets** | `minSdk 26` (Android 8.0) · `targetSdk 36` · `compileSdk 37` |
| **Persistence** | Room `2.8.5` (SQLite), Jetpack DataStore `1.2.1` |
| **Notifications** | `AlarmManager` inexact window alarms + boot/time-change receivers |
| **Testing** | JUnit 4 (`4.13.2`), Robolectric `4.18.1`, Compose UI Test, Coroutines Test |
| **Fonts** | DM Sans, Instrument Serif, JetBrains Mono (bundled in `app/src/main/res/font/`) |

---

## Getting Started

### Prerequisites
- **JDK 21** (`JAVA_HOME` configured)
- **Android SDK** with `platforms;android-37.0` and `build-tools;37.0.0` (plus `platform-tools` for `adb`)
- `local.properties` pointing to your local SDK (ignored by Git):
  ```properties
  sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
  ```

### Build & Run
```bash
# Build debug APK (outputs to app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Install onto a connected Android device or emulator
./gradlew installDebug
```
Or open this repository folder directly in **Android Studio** and click **Run**.

*(On Windows PowerShell, use `.\gradlew.bat` instead of `./gradlew`.)*

### Run Tests
```bash
# Run pure-Kotlin planner tests + Android repository & Compose UI screenshot tests
./gradlew :core:planner:test :app:testDebugUnitTest
```
`ScreenshotTest` renders screens via Robolectric native graphics and writes updated PNGs to `screenshots/`.

### Release Build
To generate a Play Store `.aab` bundle (`isMinifyEnabled = true`, `isShrinkResources = true`), configure a `signingConfig` in `app/build.gradle.kts` and run:
```bash
./gradlew bundleRelease
```

---

## Licenses

App source code is hosted in this repository. Bundled open-source fonts (`DM Sans`, `Instrument Serif`, `JetBrains Mono`) are licensed under the SIL Open Font License—see [`licenses/`](licenses/).

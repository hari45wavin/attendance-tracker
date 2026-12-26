<p align="center">
  <img src="docs/assets/logo.png" alt="Attendance Tracker Logo" width="112" />
</p>

<h1 align="center">Attendance Tracker</h1>

<p align="center">
  A native, offline-first Android app built with <strong>Kotlin</strong>, <strong>Jetpack Compose</strong>, <strong>Material 3</strong>, <strong>Room</strong>, <strong>AlarmManager</strong>, and <strong>Jetpack Glance</strong> to track class attendance effortlessly—without ads, accounts, or manual timetable tedium.
</p>

---

## Screenshots

| Dashboard & Today's Queue | Subject Calendar & Day Inspector | Weekly Schedule Editing |
| :---: | :---: | :---: |
| <img src="docs/screenshots/dashboard.png" alt="Dashboard showing overall attendance, today's classes quick actions, subject summary, and past logs" width="260" /> | <img src="docs/screenshots/subject_calendar.png" alt="Subject detail monthly calendar heatmap and Day Inspector bottom sheet" width="260" /> | <img src="docs/screenshots/edit_schedule_slot.png" alt="Weekly schedule screen and Edit Weekly Slot bottom sheet" width="260" /> |
| Overall % • Quick Yes / No / Cancelled • Bunk status | Monthly heatmap • Tap any date to edit or add | In-place slot editing • Time pickers & delete |

| Interactive Home Screen Widget | End-of-Class Alert & Widget Picker | Reliability & Offline Backup |
| :---: | :---: | :---: |
| <img src="docs/screenshots/widgets.png" alt="Live Jetpack Glance home screen widget in pending and caught-up states" width="290" /> | <img src="docs/screenshots/alerts_and_picker.png" alt="Persistent end-of-class notification with inline actions and launcher widget preview" width="290" /> | <img src="docs/screenshots/settings.png" alt="App Settings showing Notification Reliability and Offline Backup & Restore" width="245" /> |
| Pending & caught-up states • One-tap Room sync | Inline Yes / No / Cancelled • Live 4×2 preview | Live permission checks • SAF JSON backup |

---

## What Is It?

**Attendance Tracker** is an Android app (Android 8.0+ / API 26+) designed around the real workflow of a student's day:

- **AI Timetable Import (Image & PDF):** Upload a photo, screenshot, or PDF of your college timetable. The app extracts every scheduled class (`subjectName`, `dayOfWeek`, 24-hour `startTime` / `endTime`) into an interactive **Review & Edit Schedule** staging screen so you can tweak names, fix times, or delete unwanted slots before anything touches your database.
- **Automated End-of-Class Alerts:** Using `AlarmManager` (`setExactAndAllowWhileIdle`), the app schedules exact triggers for the end time of every class in your weekly timetable and posts a persistent notification with three inline actions: **Yes** (Present), **No** (Absent), and **Cancelled**. Unanswered alerts stay stacked in your notification tray until you clear them.
- **Interactive Home Screen Widget (Jetpack Glance):** View all pending classes for today right on your home screen and mark **Yes**, **No**, or **Cancelled** in one tap—updating Room, cancelling the matching notification in the tray, and refreshing the widget immediately.
- **Today's Classes Queue & Live Dashboard:** Mark or adjust today's scheduled classes, track per-subject and overall attendance percentages with progress bars, inspect monthly per-subject attendance calendars, log extra/makeup classes, and tap any past log to edit its status.
- **Exact Bunk & Recovery Calculator:** Tells you at a glance whether you are **Safe to Skip** $N$ classes or **Need to Attend** $N$ classes to meet your target percentage (e.g. 75%).
- **Offline JSON Backup & Restore:** Export and restore your subjects, weekly schedule, and attendance history via Android's Storage Access Framework (`SAF`) with strict schema validation.

---

## How Is It Different from Other Attendance Apps?

Most attendance trackers force you to manually enter every course and slot, forget to remind you at the right moment, rely on floating-point math that rounds bunk counts inconsistently, or lock your data behind ads and cloud accounts.

| Area | Typical Attendance Apps | Attendance Tracker |
| :--- | :--- | :--- |
| **Timetable Setup** | Manual entry slot-by-slot | **AI Vision import from Image or PDF** (Groq `qwen/qwen3.8-27b` primary + OpenRouter `nvidia/nemotron-3.5-super-vl:free` fallback + optional Gemini) with **mandatory human review** before saving |
| **Logging Friction** | Must open the app every day | **3 places to log in 1 tap:** persistent end-of-class notification actions, Glance home screen widget, or Today's Classes dashboard queue — all synced in real time |
| **Unanswered Reminders** | Single overwriting alert or silent miss | **Per-occurrence stacked notifications** (`PendingIntent` & ID per class slot) that stay in the tray until answered or dismissed |
| **Mid-Semester Adoption** | Forces backfilling old dates or skewed totals | **Initial baseline counts** (`initialAttended`, `initialTotal`, `initialCancelled`) per subject so you can start mid-semester accurately |
| **Bunk / Recovery Math** | Approximate floats with rounding bugs | **Exact integer arithmetic** (`AttendanceCalculator`) with clean zero-class/all-cancelled handling |
| **Privacy & Keys** | Analytics SDKs, accounts, or hardcoded keys | **100% local Room SQLite**, no account required, BYOK API keys encrypted on-device with **Android Keystore (`AES/GCM/NoPadding`)** and excluded from backups |

---

## Who Can Use It?

- **College & University Students** with strict minimum attendance rules (75%, 80%, 85%, etc.) who need reliable "can I skip today?" and recovery numbers per subject.
- **Mid-Semester Starters** who already know their current attended/conducted counts and want to start tracking from today without losing historical accuracy.
- **Students with Complex Timetables** including multi-hour lab blocks, cancelled lectures, rescheduled slots, and extra/makeup classes.
- **Privacy-Conscious Users** who want full control over their data and their own free/BYOK AI provider keys (Groq, OpenRouter, or Gemini), with zero third-party tracking.

---

## Why Should You Use It?

1. **You Won't Forget to Log Classes:** Prompts arrive at the exact minute each class ends. Ignore them during back-to-back lectures, and clear them from the stacked notification tray, home screen widget, or Dashboard at night.
2. **Sharp, Readable AI Scans Without Lock-In:** Sharp timetable screenshots (`<= 2.5 MB` and `<= 2048 px`) are uploaded unmodified without lossy recompression, PDFs are rendered cleanly onto white backgrounds via `PdfRenderer`, and Groq automatically falls back to OpenRouter's free vision model on `429`/`503` outages.
3. **Human-in-the-Loop Safety:** AI extractions never write directly to Room. You always inspect, edit, add, or remove slots before tapping **Confirm & Save to Device**.
4. **Resilient Across Reboots & App Updates:** Alarms reschedule automatically after device reboots (`BOOT_COMPLETED`) and exact-alarm permission grants, and Room migrations (`MIGRATION_1_2`) preserve existing records.
5. **Portable Data Ownership:** Export your entire attendance state to a clean `.json` file anytime—with API keys and local settings strictly excluded.

---

## Architecture & Tech Stack

- **Language & UI:** Kotlin (`2.3.21`), Jetpack Compose, Material 3 (Dynamic Color on Android 12+)
- **Local Persistence:** Room (`2.7.2`) with `Subject`, `AttendanceLog`, and `WeeklySchedule` entities, KSP schema export, and transactional sync (`RoomAttendanceRepository`)
- **Home Screen Widget:** Jetpack Glance (`1.2.0`) (`PendingClassesWidget`, `RecordPendingClassActionCallback`)
- **Scheduling & Alerts:** `AlarmManager.setExactAndAllowWhileIdle`, `NotificationCompat`, `BroadcastReceiver`s (`ClassEndAlarmReceiver`, `AttendanceActionReceiver`, `RescheduleAlarmsReceiver`)
- **AI Vision Networking & Parsing:** OkHttp (`4.12.0`), `kotlinx-serialization-json` (`1.10.0`), provider-agnostic `TimetableParserProvider` + `TimetableParserCoordinator`
- **Security:** Android Keystore `AES/GCM/NoPadding` encryption (`EncryptedProviderConfigStore`) for locally saved API keys
- **Target SDKs:** `minSdk = 26` (Android 8.0) • `compileSdk = 35` • `targetSdk = 35`

### Key Package Layout

```text
app/src/main/java/com/hariom/attendancetracker/
├── data/
│   ├── backup/         # SAF JSON backup models & strict schema validator
│   ├── local/          # Room database, entities, DAOs, migrations, Keystore config store
│   ├── remote/         # Groq, OpenRouter, Gemini providers, retry coordinator, image/PDF preprocessor
│   └── repository/     # AttendanceRepository & transactional RoomAttendanceRepository
├── domain/             # AttendanceCalculator (integer math) & SubjectCalendarModel
├── notifications/      # AlarmManager scheduler, time calculator, notification helper & receivers
├── ui/
│   ├── screens/        # DashboardScreen, TimetableImportScreen, SubjectDetailScreen, SettingsDialog
│   ├── theme/          # Material 3 light/dark & dynamic theming
│   └── viewmodel/      # AttendanceViewModel & TimetableImportViewModel
└── widget/             # Jetpack Glance PendingClassesWidget & action callback
```

---

## Getting Started (Build & Run)

### Prerequisites
- JDK 21
- Android SDK (`platforms;android-35`, `build-tools;35.0.0`) or Android Studio

### Build & Test Commands

```bash
# Run all JVM unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Build release APK (R8 minification enabled; falls back to debug signing if release keystore env vars are unset)
./gradlew assembleRelease
```

### On-Device Setup
1. **Permissions:** On first launch, tap **Allow Notifications** (`POST_NOTIFICATIONS` on Android 13+) and **Exact Alarms** (`SCHEDULE_EXACT_ALARM` on Android 12+) from the Dashboard prompt or **App Settings** so end-of-class alerts fire on time.
2. **AI Timetable Scanning (Optional):** Open **App Settings** (gear icon) → **Timetable AI Provider & Keys**:
   - **Primary Provider:** Defaults to **Groq** (`qwen/qwen3.8-27b`). Paste your Groq API key.
   - **Optional Fallback:** Paste an **OpenRouter** API key (`nvidia/nemotron-3.5-super-vl:free`) to enable automatic fallback when Groq is rate-limited (`429`) or unavailable (`503`).
   - **Optional Gemini:** Select **Gemini** (`gemini-3.8-flash`) if preferred.
   - Tap **Save Provider Settings**. Keys are encrypted on-device with Android Keystore and never stored in `BuildConfig`, logs, or backups.
3. **Home Screen Widget:** Long-press your Android home screen → **Widgets** → add **Pending Classes**.

---

## License

**Source-Available — Free for personal use, commercial license required for forks or commercial use.**

Copyright © 2026 Hariom Joshi (`@hari45wavin`). All rights reserved.

- **Free:** Download, install, inspect source code, and use locally for personal, educational, non-commercial use.
- **Not permitted without a paid license:** Redistributing builds, publishing forks/derivative apps, rebranding, or any commercial/monetized use.

See [LICENSE](LICENSE) for full terms and commercial licensing contact details.

<img src="assets/icon.svg" width="64" height="64" alt="">

# MSRIT Attendance & Next-Class Android Widget

An Android Home Screen Widget (Jetpack Glance) built for MSRIT students that answers two questions at a glance:

1. **What's my next class?** (Course, Room, Time & Countdown)
2. **What happens if I skip it?** (Current % → Projected % if skipped, 85% / 75% MSRIT threshold status, and safe-skip/recovery count)

See [PROJECT_REPORT.md](PROJECT_REPORT.md) for the full project report, `parents.msrit.edu` data model, scope, and limitations.

## Build & Run
1. Open this folder in **Android Studio** (Ladybug / Meerkat or newer, JDK 17, Android SDK 35).
2. Let Gradle sync dependencies.
3. Run the `app` configuration on an Android 8.0+ phone or emulator.
4. Long-press your Android home screen → **Widgets** → **MSRIT Next Class** → drag **Next Class & Skip Impact** onto your home screen.
5. Open the app → **Portal** tab to enter your MSRIT USN + Date of Birth (or test immediately using Demo Mode) and **Timetable** tab to map your room numbers and class slots.

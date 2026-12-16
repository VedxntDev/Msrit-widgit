# MSRIT Attendance & Next-Class Android Widget — Project Report

## 1. Executive Summary

This project implements a minimal, high-utility **Android Home Screen Widget** inspired by the *"two things I need on my widget"* concept:

1. **What's my next class?** — Shows the upcoming scheduled class (course name/code, start time, countdown, and classroom/lab location).
2. **What happens if I skip this class?** — Computes the exact attendance impact of skipping that specific class (e.g., `78.6% → 75.9% (-2.7%)`), alongside the MSRIT 85% / 75% eligibility status and how many consecutive classes you can safely skip or must attend.

Data is synced from **MSRIT's Parent Portal (`https://parents.msrit.edu/`)** powered by **Contineo ERP**, combined with a semester timetable stored locally on the device.

---

## 2. Data Available from `parents.msrit.edu` (Contineo ERP)

### 2.1 Portal Structure & Authentication
- **Entry URL:** `https://parents.msrit.edu/` → redirects to `https://parents.msrit.edu/webfiles/`, which lists active academic terms (e.g., *ODD TERM 2026-2027*, *EVEN TERM 2025-2026*, *On Demand Exam Term 2026*).
- **Login Mechanism:** Form-based POST authentication using:
  - **Username:** Student **USN** (University Seat Number, e.g., `1MS23CS001`).
  - **Password:** Student **Date of Birth** (`YYYY-MM-DD` or `DD-MM-YYYY` / split `dd`/`mm`/`yyyy` depending on the term portal's form).
  - **Session:** Cookie-based (`PHPSESSID` / Joomla session cookie) + hidden CSRF/form tokens parsed from the login HTML.
- **No Official API:** Contineo does not expose a public REST/GraphQL API; data is extracted by parsing the authenticated HTML dashboard and attendance tables.

### 2.2 Fields Fetched from the Portal
| Data Category | Fields Extracted | Used For |
|---|---|---|
| **Student Profile** | Name, USN, Semester, Branch/Department | Display & verification |
| **Course List** | Course Code (e.g., `CS51`), Course Title | Matching against timetable slots |
| **Attendance Counts** | `classesAttended` (present), `totalClassesHeld` (conducted), `percentage` | Exact skip-impact calculation |
| **CIE / Internal Marks** *(optional)* | Test 1, Test 2, Quiz/Assignment scores | Optional in-app view (not shown on minimal widget) |

### 2.3 What `parents.msrit.edu` Typically Does *Not* Provide
- **Room / Classroom / Lab Numbers & Exact Period Timings:** Most Contineo parent portal deployments show *course-wise cumulative attendance* and *CIE marks*, **not** a live period-by-period timetable with room numbers.
- **Solution in This App:** The app fetches your **enrolled courses and live attendance counts** from `parents.msrit.edu`, and lets you map your **weekly timetable (day, start/end time, room number)** once per semester (via in-app editor or JSON import).

---

## 3. Core Calculations

### 3.1 "What happens if I skip this class?"
Given a course with $A$ classes attended out of $T$ classes held:

- **Current Attendance:**
  $$P_{\text{curr}} = \frac{A}{T} \times 100$$
- **If You Skip 1 Class** (assuming a 1-hour lecture; multi-hour labs can be configured as `weight = 2` or `3`):
  $$P_{\text{skip}} = \frac{A}{T + w} \times 100$$
- **Delta:**
  $$\Delta = P_{\text{skip}} - P_{\text{curr}}$$
- **If You Attend 1 Class:**
  $$P_{\text{attend}} = \frac{A + w}{T + w} \times 100$$
- **Safe-to-Skip Buffer** (to stay $\ge 85\%$ or $\ge 75\%$ target $R \in \{0.85, 0.75\}$):
  $$\text{Can Skip} = \left\lfloor \frac{A}{R} - T \right\rfloor \quad (\text{if } P_{\text{curr}} \ge R \times 100)$$
- **Classes Needed to Recover** (if below target $R$):
  $$\text{Must Attend} = \left\lceil \frac{R \cdot T - A}{1 - R} \right\rceil$$

### 3.2 "What's my next class?"
1. Read current device day-of-week and time (`LocalDateTime.now()`).
2. Query today's remaining timetable slots where `endTime > now` (or `startTime > now`, with a configurable grace window like showing an ongoing class for the first 15 minutes).
3. If no classes remain today, look ahead to the next scheduled day (e.g., *"Tomorrow · 09:00 AM — Operating Systems (LH-204)"*).
4. Join the matched `courseCode` with the latest synced `AttendanceRecord` from Room DB.

---

## 4. Features Built & Planned

### 4.1 Implemented in This Project (MVP)
1. **Android Home Screen Widget (Jetpack Glance):**
   - **Compact 4×2 / Resizable Widget** with dark/light Material You support.
   - **Section 1 — Next Class:** Course name, code, room/location, start–end time, and countdown (`in 22m`).
   - **Section 2 — Skip Impact:** Current % → Projected % if skipped, color-coded status badge (`SAFE >= 85%`, `BORDERLINE 75–85%`, `DANGER < 75%`), and safe-skip / recovery count.
   - **Manual Refresh Button** on the widget to trigger an immediate background sync.
2. **Background Sync (`WorkManager`):**
   - Periodic sync (every 6 hours, configurable) + on-demand sync when the user taps Refresh.
   - Offline-first: widget always renders from local Room database / DataStore even without internet.
3. **MSRIT Contineo Scraper Client (`OkHttp` + `Jsoup`):**
   - Discovers active term URL from `https://parents.msrit.edu/webfiles/`.
   - Authenticates with USN + DOB, manages session cookies, parses attendance table HTML.
   - Includes a **Demo / Offline Mock Mode** so the widget and skip simulator can be tested without live credentials.
4. **Companion Android App (Jetpack Compose):**
   - **Dashboard:** Full course-wise attendance list with interactive *"What if I skip?"* simulator.
   - **Timetable Editor:** Add/edit weekly class slots (Day, Time, Course, Room, Weight).
   - **Settings:** USN & DOB stored securely via Android `EncryptedSharedPreferences`, target attendance threshold (85% MSRIT standard / 75% condonation), and sync interval.

### 4.2 Future / Phase 2 Features (Out of MVP Scope)
- **Timetable OCR / PDF Import:** Scan a timetable image or college PDF using ML Kit to auto-populate weekly slots.
- **Smart Morning Notification:** Daily summary at 8:00 AM with today's classes and any courses below 85%.
- **Bunk Planner:** Multi-day skip planner (*"What if I take Friday off?"*).
- **Wear OS Tile:** Companion tile for smartwatches.

---

## 5. Project Scope

### In Scope
- Native Android application (minSdk 26 / Android 8.0+, targetSdk 35) written in **Kotlin**.
- Home screen widget built with **Jetpack Glance**.
- Direct client-side scraping of `parents.msrit.edu` (no third-party backend server required — credentials never leave the user's phone).
- Local persistence of attendance snapshots and weekly timetable.
- Accurate mathematical modeling of skip impact and MSRIT threshold rules (85% standard, 75% minimum with condonation).

### Out of Scope
- iOS WidgetKit app.
- Central cloud server storing student USNs/DOBs (avoided intentionally for privacy and security).
- Automated CAPTCHA solving (if the portal enables a CAPTCHA, the app prompts the user rather than bypassing it).
- Modifying or submitting data to the college ERP.

---

## 6. Limitations & Risks

1. **No Official API & HTML Fragility:**
   - `parents.msrit.edu` uses Contineo's server-rendered HTML. If MSRIT updates the portal layout, term URLs, or form field names, the Jsoup CSS selectors in `ContineoClient.kt` must be updated.
2. **Timetable Not Always on Parent Portal:**
   - Because Contineo's parent view often omits room numbers and period timings, users must enter or import their weekly timetable once per semester.
3. **Portal Slowness / Rate Limiting / Downtime:**
   - Institutional servers frequently time out during peak hours (e.g., before CIEs/SEE) or block rapid repeated requests. The app mitigates this with local caching and conservative WorkManager intervals.
4. **CAPTCHA / Security Changes:**
   - If MSRIT adds reCAPTCHA or OTP verification to `parents.msrit.edu`, automated background sync cannot proceed without user interaction (a WebView login fallback would be needed).
5. **Android Background & Battery Restrictions:**
   - Android OEMs (Xiaomi MIUI, Samsung OneUI, Oppo/Vivo ColorOS) aggressively kill background `WorkManager` jobs unless the user disables battery optimization for the app.
   - Android widgets cannot update every second; countdowns update on widget refresh intervals (minimum 15–30 min via WorkManager/AlarmManager or system `updatePeriodMillis`).
6. **Attendance Lag:**
   - Faculty may upload attendance days after a class occurs. The app's *"if I skip"* calculation is based on the latest portal snapshot plus any manual local adjustments.

---

## 7. System Architecture

```text
┌──────────────────────────────────────────────────────────┐
│                  Android Home Screen                     │
│   ┌──────────────────────────────────────────────────┐   │
│   │  Glance Widget: Next Class + Skip Impact         │   │
│   └───────────────────────▲──────────────────────────┘   │
└───────────────────────────┼──────────────────────────────┘
                            │ Reads state
┌───────────────────────────┴──────────────────────────────┐
│                 Local Storage (Device)                   │
│  • Attendance Snapshot Store (JSON / DataStore)          │
│  • Weekly Timetable Store                                │
│  • Encrypted Credentials (EncryptedSharedPreferences)    │
└───────────────────────────▲──────────────────────────────┘
                            │ Updates
┌───────────────────────────┴──────────────────────────────┐
│              Sync & Calculation Engine                   │
│  • WorkManager (Periodic + Manual Refresh)               │
│  • NextClassResolver (Time + Day + Timetable)            │
│  • SkipImpactCalculator (85% / 75% MSRIT math)           │
│  • ContineoClient (OkHttp + Jsoup HTML parser)           │
└───────────────────────────▲──────────────────────────────┘
                            │ HTTPS (USN + DOB)
┌───────────────────────────┴──────────────────────────────┐
│               https://parents.msrit.edu/                 │
│                 (Contineo ERP Portal)                    │
└──────────────────────────────────────────────────────────┘
```


---

## 8. Continuous Fetching & CAPTCHA Architecture (System Design)

### Why Unattended Continuous Fetching Is Blocked Today
`https://parents.msrit.edu/newparents/` enforces two server-side restrictions:
1. **Google reCAPTCHA** on the login form (`grecaptcha.execute()`).
2. **Third-party app / WebView block:** Returns *"Login not allowed: This portal cannot be used from third-party apps. Please open it in Chrome or Safari."*

Because of these controls, any unattended background scraper (`WorkManager`) or embedded `WebView` is blocked from logging in automatically.

### How Continuous Fetching Is Solved in Production (Interview / Real-World Design)
1. **Official Institutional API + Push Webhooks (Ideal Production Solution):**
   - Contineo / MSRIT IT exposes a read-only **OAuth2 / Token-based Student API** (e.g., `GET /api/v1/attendance?since=<etag>`).
   - When a faculty member uploads attendance after a 10:00 AM lecture, the ERP emits an event → **Firebase Cloud Messaging (FCM)** silent data push wakes the Android app → `WorkManager` fetches only the updated course delta and refreshes the Glance widget immediately (zero polling waste, zero CAPTCHA).
2. **Client-Side Hybrid (Implemented in This App Without Official API):**
   - **Chrome + Bulk Paste Import:** User opens `parents.msrit.edu` in Chrome, copies the attendance table, and pastes it once into the app (`ChromePasteParser`) to populate all courses.
   - **Optimistic Hour-by-Hour Tracking:** After each class, the user taps **`+1 Attended`** or **`+1 Missed`** on the course card so the widget's **Can miss / Must take** and **% impact** stay accurate throughout the day, then reconciles against Chrome whenever needed.
   - **Default Target:** Set to **75%** (with optional 85% toggle).

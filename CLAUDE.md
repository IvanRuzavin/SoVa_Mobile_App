# SoVa App

A private Android app for two people (a couple). It has five tabs: **Чат**, **Покупки**, **Спорт**, **Питание** and **Рамка** (remote control for the SoVa DigiFrame LED clock).
**The whole UI is in Russian.** Strings are hardcoded Russian literals in the Compose code; there are no `strings.xml` translations. Keep new UI text in Russian.
The user talks to Claude in English.

## Features & decisions (already agreed, don't re-litigate)

1. **Messenger for 2 people.** Firebase Firestore with realtime snapshot listeners. Auth is Firebase **email/password**; the two accounts are created by hand in the console, and the app has no sign-up.
   Push notifications and photos in chat need the Blaze plan, which the user hasn't enabled.
2. **Shopping list.** This is a "default products" catalog. You tick what's needed; ticked items make up the "Купить" list for the next trip.
   - **No splitting by shop** (Maxi/Lidl/… have no APIs, so the user dropped it).
   - "Завершить покупки" asks for the price of each item (prefilled with the last price) and the receipt total, then saves a **trip**.
   - The "История" tab shows monthly spending, each trip with its items and prices (▲/▼ vs the previous price), and a per-product price history in the product dialog.
   - Currency is dinars (`formatDinars`).
3. **Activity tracker.** The couple uses **Mi Fitness**, which syncs to **Health Connect**. The app reads steps, workouts, active and total calories and sleep (with stages).
   - **There is no distance:** Mi Fitness doesn't provide it, so the user asked to remove it everywhere (permission, UI, history, achievements).
   - Gamification: XP, levels, streaks, about 80 achievements, and a couple challenge.
   - **The partner's full dashboard is viewable** through the Я/partner switcher.
4. **Calorie tracker with an ingredient database (no AI; the user rejected photo-AI because of cost).**
   - About 250 built-in foods with Russian names and values per 100 g, plus shared custom foods. Amounts in grams or pieces, under Завтрак/Обед/Ужин/Перекусы.
   - Budget = goal + active calories burned (Health Connect).
   - **Its own gamification:** nutrition level, XP, streaks, about 40 achievements, a couple weekly goal, and the partner's diary viewable through the switcher.
4b. **Recipe suggestions («Меню дня» in Питание).**
   - One recipe per meal (Завтрак/Обед/Ужин/Перекусы) for each day, with nutrition per serving computed from `FoodDatabase`.
   - Plans run in **91-day cycles**: no recipe repeats within a cycle, and each cycle uses a different shuffle.
   - The recipe dialog has: ingredients for 1–4 servings, steps, «Купить продукты» (ticks or adds ingredients on the shared «Купить» list with amounts), «Съел(а) порцию» (logs the ingredients to the diary) and «Другой вариант».
   - The menu card also has «День в покупки» (for 2 servings) and **«План на 2 недели»** (`PlanDialog`). The couple shops once every 2 weeks.
     - The planner shows 7 or 14 days of the menu with checkboxes (per recipe, per day, per meal type), swaps, and a servings count.
     - It previews the merged shopping list and adds everything in one go.
   - Swaps («Другой вариант») are **saved in Firestore** in `meals/_shared.swaps` (`"yyyy-MM-dd_MealType": n`). That way the planned menu stays the same on both phones and after restarts, and matches what was bought.
5. **History views** (shared `ui/History.kt`) for Спорт and Питание, for both people:
   - Неделя / Месяц / Год bar charts with a dashed goal line and period summaries.
   - Drill-down: Год → tap a month → Месяц → tap a day → day details.
   - Each tab shows a "this week" preview card that opens the history.
6. **Profiles:** each user sets a name and photo (gear: the top-bar avatar → `ProfileDialog`). Avatars are shown in chat, the switchers and the couple cards.
7. **Owl branding:** the launcher icon is a brown owl winking its right eye on a night sky (`ic_launcher_foreground/background.xml`).
   - The splash screen (core-splashscreen) plays `avd_owl_wink.xml`, where the owl winks.
   - `ui/OwlLogo` (Compose `AnimatedImageVector`) winks every few seconds on the login screen.

**AI keys are never put in the APK.** The only AI feature left, the optional ✨ category suggestion in the shopping product dialog, goes through the Cloudflare Worker in `backend/`. The app hides it while `sova.backendUrl` is unset. It's not deployed.

## Tech stack
- Kotlin, Jetpack Compose, Material 3, single `:app` module, minSdk 28, target/compileSdk 37
- AGP 9.5 (built-in Kotlin), Kotlin 2.4.21. Firebase BoM 35 is compiled with Kotlin 2.4, so don't downgrade Kotlin.
- Firebase: `firebase-auth`, `firebase-firestore` (main modules; KTX no longer exists), plus `kotlinx-coroutines-play-services` for `await()`.
- Health Connect `connect-client` 1.1.0. Daily aggregates come from `aggregateGroupByPeriod`; sleep comes from `readRecords(SleepSessionRecord)`, de-duplicated across apps and assigned to the wake-up date. Only steps are required; the other permissions are optional.
- **Health Connect pitfalls (learned on the OnePlus, Android 13, where Health Connect is a separate APK):**
  - `readRecords` returns `pageToken = ""` (not null) on the last page. Always treat empty as "done" and cap the number of pages. An infinite loop burned the whole Health Connect rate-limit quota ("Rate limited request quota has been exceeded").
  - OnePlus/Oppo freeze the Health Connect app (`OplusHansManager`), so every Health Connect call is wrapped in a timeout.
  - Refreshes are throttled to once a minute, except when the user forces one (after granting permissions or tapping «Повторить»).
  - `HealthRepository` logs each call with the tag `SoVaHealth`, including a raw step-record check per source app.
  - Mi Fitness only pushes data to Health Connect when it syncs with the band, which mostly happens when the app is opened. The «🔄 Обновить из Mi Fitness» button on Спорт opens Mi Fitness (`com.xiaomi.wearable`, declared in `<queries>`). `ActivityViewModel.onResumed` then re-reads straight away and again after 15 s. This was verified on the OnePlus: 0 → 11 360 steps.
  - Reading Mi Fitness directly was rejected: there's no official API, and the unofficial Xiaomi cloud would need the password and break the terms of service.
- `core-splashscreen` 1.2.0; `compose animation-graphics` (from the BOM) for the animated owl.
- Simple MVVM: Repository (Firestore in `callbackFlow`) → ViewModel (`StateFlow`) → Compose. No DI framework. Most Firestore writes are not awaited, so they work offline.
- Profiles are provided through the `LocalProfiles` CompositionLocal (`profile/ProfileUi.kt`), set up in `MainTabs`.
- The `google-services` plugin is applied only if `app/google-services.json` exists.
- Building from the CLI: set `JAVA_HOME=D:\AndroidStudio\jbr` first. Use `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`.
- AI backend URL: `sova.backendUrl=...` in `local.properties` becomes `BuildConfig.BACKEND_URL`.

## Code layout (`app/src/main/java/rs/sova/sova_app/`)
- `MainActivity.kt`: `installSplashScreen()`, then hosts `SoVaApp()`
- `ui/SoVaApp.kt`: Firebase check → login → tabs; avatar in the top bar opens the profile dialog
- `ui/History.kt`: `HistoryMetric`, `BarChart`, `WeekPreviewCard`, `HistoryScreen` (full-screen, period drill-down, takes a `dayDetail` slot)
- `ui/AchievementsUi.kt`: `SectionCard`, `StatBox`, `AchievementsCard`, `AchievementsDialog` (shared by Спорт and Питание)
- `ui/OwlLogo.kt`
- `profile/`: `ProfileRepository` (`profiles/{uid}`, photo = 256 px JPEG base64 inline because Storage needs Blaze), `ProfileUi` (`Profiles`, `LocalProfiles`, `Avatar`, `PersonSwitcher`, `ProfileDialog`)
- `auth/`, `chat/`: chat shows partner avatars and names from profiles
- `shopping/`: `ShoppingModels` (Product, Trip, Categories with a legacy English→Russian map, starter products), `ShoppingRepository` (products, trips, one-time legacy rename), `ShoppingViewModel`, `ShoppingScreen` (Купить / Все продукты / История, `FinishTripDialog`, `TripDialog`), `ProductDialog`, `ProductSuggester`
- `activity/`:
  - `Gamification` (pure rules plus helpers `bestRun`, `currentRun`, `AchievementBuilder`; unit-tested)
  - `HealthRepository`
  - `ActivityRepository` (summary plus `activity/{uid}/days`)
  - `ActivityViewModel` (my progress from Health Connect, partner progress from their `days`)
  - `ActivityScreen` (`activityMetrics` for history)
  - `HealthPrivacyActivity`
- `calories/`:
  - `FoodDatabase` (Russian, `find(id)`)
  - `MealsRepository` (entries, day summaries, goals, custom foods, backfill)
  - `NutritionGamification` (`NutritionDay`, `NutritionProgress`, achievements)
  - `CaloriesViewModel` (viewed person, summary sync)
  - `CaloriesScreen` (`nutritionMetrics`)
  - `FoodPicker`
  - `Recipes.kt`: `RecipeBook` and `MealPlanner`.
    - Recipes are generated from components (protein × side × vegetables for lunch, protein × 2 vegetables for dinner, porridge/yogurt/eggs for breakfast, fruit × addition for snacks) plus hand-written soups, salads and breakfasts.
    - Pools: about 360 breakfasts, 1 300 lunches, 700 dinners and 106 snacks.
    - `MealPlanner` shuffles the pools per 91-day cycle; dinner avoids lunch's main ingredient.
    - `RecipeBookTest` checks that all ingredients exist, kcal ranges per meal, no repeats within a cycle, and that the next cycle differs.
  - `RecipeShopping`: merges ingredients into `ShoppingNeed`s. Names are mapped to the shopping-list names ("Яйцо" → "Яйца"), and cooked grains are converted to a dry amount. `ShoppingRepository.markNeeded` ticks existing products or adds new ones.
  - `RecipeUi.kt`: `MenuCard`, `RecipeDialog`
- `backend/Backend.kt`: HTTP client for the Worker
- `digiframe/`: `DigiFrameModels` (`FrameMode`, `FramePicture`, `FrameControl`, `FrameStatus`, `nextControl`, `unsupportedChars`; unit-tested), `DigiFrameRepository`, `DigiFrameViewModel`, `DigiFrameScreen` (Рамка tab: online status, mode chips, picture chips, сообщение, brightness auto/slider)
  - Mode 5 is **Картинка** (it replaced the never-connected Спорт screen): `picture` 0 Сердце (beating heart), 1 Совушки, 2 Цветы, 3 Радуга, 4 Звёзды. Ids must match the firmware's `df64_picture_t`.
  - **Сообщение** is no longer a running string: the frame word-wraps the text over the whole 64×64 screen, as big as it fits (short text = huge letters). The font also has `, ' ( )` now (`FONT_CHARS`).
  - The frame's owl sleeps (nightcap, Zzz) 22:00–07:00 and wears a scarf below 5 °C; this is firmware-only, the app has no setting for it.
- `firestore.rules` (project root): paste into the Firebase console with the two real emails

## Firestore data model
- `profiles/{uid}`: `{ name, avatar (base64 JPEG) }`. Only the owner can write.
- `chats/us/messages/{id}`: `{ text, senderId, senderName, createdAt }`
- `shopping/us/products/{id}`: `{ name, category, quantity, needed, bought, oneOff, lastPrice, updatedAt }`. The old `shops` field is ignored.
- `shopping/us/trips/{id}`: `{ date, total, by, items: [{ productId, name, category, price }] }`
- `activity/{uid}`: summary `{ name, startDate, stepGoal, daysBackfilled, xp, level, todayDate, todaySteps, todayActiveKcal, weekStart, weekSteps, dailyStreak, weeklyStreak, lastSleepDate, lastSleepMinutes, lastSleepScore, updatedAt }`
- `activity/{uid}/days/{yyyy-MM-dd}`: `{ steps, exerciseMinutes, activeKcal, totalKcal, sleepStart, sleepEnd, sleepAsleep, sleepDeep, sleepRem, sleepLight, sleepAwake, sleepHasStages }`.
  All days are written on the first sync after this feature; after that only the last 3 days on each refresh. XP is recomputed from Health Connect since `startDate`.
- `meals/{uid}`: `{ dailyTarget, proteinGoal, daysBackfilled }`
- `meals/{uid}/entries/{id}`: `{ foodId, foodName, grams, kcalPer100, proteinPer100, carbsPer100, fatPer100, mealType, eatenAt, calories, protein, carbs, fat, updatedAt }`
- `meals/{uid}/days/{yyyy-MM-dd}`: `NutritionDay { eaten, protein, carbs, fat, burned, target, proteinGoal, entries, foods[], vegFruitGrams, breakfast }`.
  It's kept in sync by `CaloriesViewModel` for the viewed date, and backfilled once from all entries.
- `meals/_shared/foods/{id}`: custom foods `{ name, kcal, protein, carbs, fat, pieceGrams, pieceName }`
- `digiframe/control`: `{ seq, mode, message, picture (0..4), brightness (-1 = auto), by, updatedAt }`. Written by the app (`seq` incremented on every send); the frame polls it and applies a command when `seq` changes.
- `digiframe/status`: `{ ackSeq (last applied seq), mode, message, picture, brightness, safePacing, uptimeS, fw, lastSeen (server time) }`. Written only by the frame's own Firebase account (`DIGIFRAME@example.com` in the rules); the app treats it as online when `lastSeen` is within 3 minutes.
  Brightness: the frame goes to level 1 at 21:00 and 4 at 07:00 and clears a manual percentage at each switch. So the app takes the brightness from `status` (100 % = auto) unless a command is pending (`effectiveBrightness`).
  The frame talks to Firestore over its ESP Wi-Fi module (REST). BLE was rejected because both mikroBUS sockets on the frame are taken. Telegram can also change the frame, so the app builds the next command from `status`, not only from `control`.

## Gamification rules
- **Спорт:**
  - Daily goal: steps ≥ goal (default 8000) OR ≥ 30 workout minutes. Weekly goal: ≥ 4 goal days.
  - XP per day: steps/100 (max 200) + 2 × workout minutes (max 240) + 50 for the goal + 20 for 7 h+ sleep. Total XP for level L = 125·(L−1)·L.
  - Sleep score is our own formula: duration 70 %, deep+REM share 30 %, minus an awake penalty.
  - Team goal: 120k steps a week.
- **Питание:**
  - A day is "logged" with ≥ 2 entries. The goal is met when logged and 60 % of the goal ≤ eaten ≤ goal + burned.
  - XP: +10 logged, +40 goal met, +20 protein ≥ protein goal (default 90 g), +15 for vegetables and fruit ≥ 400 g. Same level curve.
  - Couple goal: 10 goal days per week combined, plus a count of "both in goal" days.

## Status
- [x] Chat, shopping (with price history), activity, calories, history views, profiles, Russian UI, owl icon and splash
- [x] Рамка tab for the SoVa DigiFrame (firmware repo: SoVa_DigiFrame)
- [ ] Push notifications and chat photos (need Blaze)
- [ ] Optional: deploy the backend for the ✨ suggestions (`backend/README.md`)

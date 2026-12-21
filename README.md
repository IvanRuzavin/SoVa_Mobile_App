<div align="center">

# 🦉 SoVa

**A private Android app for two: chat, shopping, sport, nutrition and our LED clock in one place.**

Kotlin · Jetpack Compose · Material 3 · Firebase · Health Connect

*The app UI is in Russian.*

</div>

---

## ✨ Features

### 💬 Чат (Chat)
- Realtime messenger for the two of you (Firebase Firestore)
- Profile photos and names, shown next to each message

### 🛒 Покупки (Shopping)
- **Product catalog**: tick what you need, and it appears on the **«Купить»** list
- Starter catalog of ~40 everyday products, plus your own products and categories
- **Finish a trip** by entering the price of each product (pre-filled with last time's price) and the receipt total
- **History**: monthly spending chart, every trip with its prices, and ▲/▼ price changes compared with the previous trip
- Price history for every product
- Works offline in the store and syncs between both phones

### 🏃 Спорт (Activity)
- Steps, workouts, active/total calories and sleep (including deep/light/REM stages) from **Mi Fitness → Health Connect**
- **«Обновить из Mi Fitness»** button: opens Mi Fitness so it syncs the band, then reloads automatically
- **Gamification**:
  - XP and levels (from "Диванный картофель 🥔" to "Легендарная сова 🦉")
  - Daily and weekly streaks
  - Our own sleep score
  - ~80 achievements with progress bars
- **Couple challenge**: a shared weekly step goal, and 👑 for whoever leads the week
- **Partner view**: switch Я ↔ partner to see the full dashboard of the other person

### 🍽️ Питание (Nutrition)
- **Food diary** with ~250 built-in foods (Serbian dishes included). Each has kcal/protein/carbs/fat per 100 g plus piece sizes
- **Your own foods**, shared between both phones
- Breakfast / Lunch / Dinner / Snacks
- **Daily budget** = goal + calories burned (from Health Connect), with macros and a protein goal
- **Меню дня**: a healthy recipe suggestion for every meal, every day
  - ~360 breakfasts, ~1 300 lunches, ~700 dinners, ~100 snacks
  - **91-day cycles**: no repeats within a cycle, and every cycle is shuffled differently
  - Each recipe shows ingredients for 1–4 servings, steps, and nutrition per serving
  - One tap: **🛒 buy ingredients**, **📝 log a serving**, **🔄 show another option**
- **План на 2 недели**: plan 1–2 weeks of meals, untick or swap recipes, and send all ingredients (merged, with amounts to buy) to the shopping list at once
- **Gamification**: nutrition level, logging and goal streaks, ~40 achievements, a couple weekly goal, and the partner's diary

### 🕰️ Рамка (SoVa DigiFrame)
- Remote control for the [SoVa DigiFrame](https://github.com/IvanRuzavin/SoVa_DigiFrame) 64×64 LED clock
- Online / offline status and what the frame is showing right now
- Switch modes (clock, weather, message…), send a **сообщение** that fills the whole screen (up to 64 characters, short text = big letters), set brightness or leave it on auto
- **Картинка**: show an animated picture: a beating heart ❤️, two owls 🦉, flowers 🌷, a rainbow 🌈 or a starry night ✨
- Works from anywhere: the app writes a command to Firestore and the frame picks it up over Wi-Fi within a few seconds

### 📊 History (Activity & Nutrition)
- Week / Month / Year bar charts with a goal line and period summaries
- Drill down: **Year → month → day → day details**, for either person

### 🦉 Branding
- A winking-owl launcher icon, an animated splash screen, and an owl that winks on the login screen

---

## 🧱 Tech stack

| Area | Used |
|---|---|
| Language / UI | Kotlin 2.4, Jetpack Compose, Material 3 |
| Build | AGP 9.5 (built-in Kotlin), Gradle 9.6, version catalog |
| Backend | Firebase Auth (email/password) + Cloud Firestore (free Spark plan) |
| Health data | Health Connect `connect-client` 1.1.0 |
| Other | core-splashscreen, Compose animation-graphics |
| Architecture | Repository (Firestore `callbackFlow`) → ViewModel (`StateFlow`) → Compose |
| Optional AI | Cloudflare Worker in `backend/` (Claude), used only for ✨ product-category suggestions |

`minSdk 28` · `targetSdk 37`

---

## 🚀 Getting started

### 1. Prerequisites
- **Android Studio** (recent version, which bundles the JDK)
- An Android phone with Android 9+ (USB or Wi-Fi debugging enabled)
- A free **Firebase** account

### 2. Firebase setup (one time)
1. Create a project at [console.firebase.google.com](https://console.firebase.google.com).
2. **Add an Android app** with the package name `rs.sova.sova_app`, then download **`google-services.json`** into the **`app/`** folder.
   It's git-ignored on purpose. Without it the app builds, but shows a "Firebase не настроен" screen.
3. **Authentication** → Get started → enable **Email/Password**, then add **two users** (the app has no sign-up).
4. **Firestore Database** → create a database (region `eur3`).
5. **Firestore → Rules**: paste [`firestore.rules`](firestore.rules), replace `PERSON1@example.com` / `PERSON2@example.com` with your two login emails (lowercase), and **Publish**.
6. *(Optional, for Рамка)* add a third Email/Password user for the frame and put its email instead of `DIGIFRAME@example.com` in the rules. See the SoVa DigiFrame README for the frame side.

### 3. Build & run
Open the folder in Android Studio, let Gradle sync, choose your phone and press **▶ Run**.

Or from the command line (Windows):
```powershell
.\gradlew.bat :app:installDebug           # build and install on the connected phone
.\gradlew.bat :app:testDebugUnitTest      # unit tests (gamification, recipes, DigiFrame)
```
> If Gradle says `JAVA_HOME is not set`, point it to Android Studio's JDK, e.g.
> `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"`

**Installing on the second phone:** run from Android Studio, or use **Build → Generate APKs** and send `app/build/outputs/apk/debug/app-debug.apk`.

### 4. Health Connect + Mi Fitness (for Спорт)
1. In **Mi Fitness** → Profile → **Health Connect**, turn on syncing and allow all data types.
2. In SoVa → **Спорт** → **Подключить Health Connect**, turn on **«Разрешить все»**, then tap **«Разрешить»**.
3. Tap **«🔄 Обновить из Mi Fitness»** whenever the numbers look old.

> **OnePlus / Oppo / Xiaomi phones:** go to Settings → Apps → **Health Connect** and **Mi Fitness** → Battery → *allow background activity*.
> Otherwise the system freezes them and data arrives late.

### 5. Optional: AI category suggestions
The ✨ button in the product dialog uses a small Cloudflare Worker that calls Claude.
It's hidden until it's configured. See [`backend/README.md`](backend/README.md), then add the deployed URL to `local.properties`:
```properties
sova.backendUrl=https://sova-backend.<your-subdomain>.workers.dev
```

---

## 🗂️ Project structure

```
app/src/main/java/rs/sova/sova_app/
├── MainActivity.kt          # splash + Compose host
├── ui/                      # app shell & tabs, history charts, achievements UI, owl logo, theme
├── auth/                    # login (Firebase email/password)
├── profile/                 # names & photos, Я/partner switcher
├── chat/                    # messenger
├── shopping/                # catalog, to-buy list, trips & price history
├── activity/                # Health Connect, gamification rules, dashboard
├── calories/                # food database, diary, recipes & meal planner, nutrition game
├── digiframe/               # Рамка tab: DigiFrame remote control over Firestore
└── backend/                 # HTTP client for the optional Worker
backend/                     # Cloudflare Worker (TypeScript), optional
firestore.rules              # security rules for Firestore
CLAUDE.md                    # detailed notes: decisions, data model, gotchas
```

### Firestore data (overview)
| Path | What |
|---|---|
| `profiles/{uid}` | name, photo |
| `chats/us/messages` | chat messages |
| `shopping/us/products`, `shopping/us/trips` | catalog / to-buy list, finished trips with prices |
| `activity/{uid}`, `activity/{uid}/days` | activity summary and daily stats (for the partner view & history) |
| `meals/{uid}/entries`, `meals/{uid}/days` | food diary and daily nutrition summaries |
| `meals/_shared` | shared custom foods and menu swaps |

More details are in [`CLAUDE.md`](CLAUDE.md).

---

## 🛠️ Troubleshooting

| Problem | Fix |
|---|---|
| "Firebase не настроен" | Put `google-services.json` into `app/` and rebuild |
| Login fails | The user must exist in Firebase Authentication, and the email must be in `firestore.rules` |
| Спорт shows 0 steps | Open Mi Fitness (or tap «Обновить из Mi Fitness»), and check Health Connect → App permissions → Mi Fitness |
| "Health Connect не отвечает" / rate limit | Allow Health Connect to run in the background (battery settings), wait a few minutes, then tap «Повторить» |
| Profile photo isn't saved | Re-publish `firestore.rules` (it needs the `profiles` block) |

---

<div align="center">Made with 🦉 for two</div>

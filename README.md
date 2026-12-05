# 🚗 AutoCare

> Android app that connects **car owners** and **repair shops** — maintenance history, repair tracking, chat and an AI mechanic assistant.

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white)
![Android](https://img.shields.io/badge/Android-API%2024%2B-3DDC84?logo=android&logoColor=white)
![Firebase](https://img.shields.io/badge/Firebase-Auth%20%7C%20Firestore%20%7C%20Storage%20%7C%20FCM-FFCA28?logo=firebase&logoColor=black)
![Gemini](https://img.shields.io/badge/Gemini-2.5%20Flash-8E75B2?logo=googlegemini&logoColor=white)

Final project for **Mobile Application Development (DAM)** — BSc in Computer Engineering & Multimedia, ISEL.

## ✨ Features

**Car owner**
- 🚘 **Garage** — register and manage your cars, each with its own profile
- 🧾 **Maintenance log** — history of services; receipts can be **photographed and parsed by Gemini** (problem, cost, shop)
- 🤖 **AI car chat** — ask an AI assistant about your specific car
- 💡 **Recommendations** — maintenance suggestions and alerts
- 🔧 **Repair tracking** — follow the status of a repair in real time
- 💬 **Chat with shops** and public shop profiles with location (Google Maps)

**Repair shop**
- 📊 **Dashboard** with active repairs and a repair status updater
- 💶 **Financials** — labour and parts per repair and global shop financials
- 🗂️ **History** of completed repairs and public shop profile

**General** — email/password auth with email verification, role selection (client / shop), push notifications, PT/EN localization.

## 🏗️ Architecture

- **MVVM** — Fragments + ViewModels (`ClientViewModel`, `ShopViewModel`, `AuthViewModel`)
- **Repository pattern** — `FirebaseRepository` (Auth, Firestore, Storage) and `GeminiRepository` (REST calls with OkHttp)
- **Navigation Component** with Safe Args, **ViewBinding**, Material Components
- Engineering docs (requirements, user stories, data model, architecture, testing, ADRs) in [`docs/`](docs/)

```
app/src/main/java/com/autocare/
├── data/models        # Car, MaintenanceRecord, RepairPart, LaborEntry, Chat, Message, User…
├── data/repository    # FirebaseRepository, GeminiRepository
└── ui/{auth,client,shop,settings}
```

## ▶️ Running

1. Clone and open in Android Studio.
2. Copy `local.properties.example` → `local.properties` and fill in `GEMINI_API_KEY` and `MAPS_API_KEY`.
3. Create a Firebase project and put your `google-services.json` in `app/`.
4. Run on an emulator/device (API 24+).

> API keys are read at build time from `local.properties` (not versioned) — never hard-coded.

## 👤 Author
**Afonso Ruas** — [LinkedIn](https://www.linkedin.com/in/afonso-ruas-371bab398)

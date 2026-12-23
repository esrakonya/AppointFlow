# AppointFlow

[![CI](https://github.com/esrakonya/AppointFlow/actions/workflows/ci.yml/badge.svg)](https://github.com/esrakonya/AppointFlow/actions/workflows/ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)

English | [Türkçe](README.tr.md)

An appointment booking app for service businesses, built with Kotlin, Jetpack Compose,
Clean Architecture and Firebase. Customers book services in free time slots; the
business owner manages services, the business profile and the daily schedule.

Each build is tied to one business (`TARGET_BUSINESS_OWNER_ID`), so the same codebase
can be shipped as a separate app for a barber shop, a dental clinic or a law firm,
with each business configuring its own profile and services.

<p align="center">
  <img src="screenshots/appointflow_demo.gif" width="400" alt="AppointFlow demo">
</p>

## Features

**Customer**
- Sign up / sign in with email and password
- Browse the business's services
- Pick a date and a free time slot (working hours 09:00–18:00, 15-minute grid,
  at least 30 minutes ahead)
- See and cancel upcoming bookings
- Edit their own profile

**Business owner**
- Separate owner sign up / sign in
- Add, edit, delete and activate/deactivate services (name, description, duration, price)
- Edit the business profile and upload a logo (Firebase Storage)
- Daily schedule of appointments

## How double booking is prevented

Checking availability and then writing the booking in two separate steps leaves a
race: two customers can see the same slot as free and both book it. AppointFlow
closes this gap in three layers:

1. **Fixed time blocks with deterministic IDs.** A booking is split into
   15-minute blocks. Each block is a document in `bookedSlots` with the ID
   `{ownerId}_{yyyyMMdd}_{HHmm}`. Two overlapping bookings always need at
   least one document with the same ID.

   ```text
   10:00 booking, 45 min  ->  ..._20261223_1000, ..._1015, ..._1030
   10:30 booking, 30 min  ->  ..._20261223_1030, ..._1045   <- collides on 1030
   ```

2. **One transaction.** The appointment and all of its blocks are written in a single
   Firestore transaction. The transaction first reads every block; if any already
   exists it aborts with `SlotAlreadyBookedException`, and nothing is written.

3. **Security rules.** `bookedSlots` documents can only be created, never updated,
   and the ID must match the block format. Even a modified client cannot overwrite
   someone else's block.

If a slot is taken between selecting it and confirming, the customer sees
"This time was just booked by someone else" and the slot list reloads.

**Offline.** Booked slots are always read from the server (`Source.SERVER`):
a cached result can be old or empty and would show booked times as free.
Without a connection the customer sees a connection message instead. If a
booking is confirmed offline, the selected slot is kept so it can be retried.

## Security rules

The Firestore rules are versioned in [`firestore.rules`](firestore.rules).

| Collection | Read | Write |
|---|---|---|
| `users` | Only the user | Only the user |
| `businesses` | Signed-in users | Only the owner |
| `services` | Signed-in users | Only the owner |
| `appointments` | The customer or the business owner | Create for yourself, cancel your own, no updates |
| `bookedSlots` | Signed-in users | Create for yourself with a valid ID, delete by the customer or owner, no updates |

## Testing

| Layer | What it covers | Count | Runs in CI |
|---|---|---|---|
| Unit tests (JUnit, MockK, Turbine, Truth, coroutines-test) | Use cases, ViewModels, slot block logic | 150 | Yes |
| Security rules tests (`@firebase/rules-unit-testing`) | Who can read and write each collection | 8 | Yes |
| Integration tests (instrumented, Firebase emulators) | Concurrent bookings, overlaps, back-to-back bookings, cancel, sign-up rollback, missing profile repair | 8 | No, run locally |

```bash
# Unit tests
./gradlew testDebugUnitTest

# Security rules tests (needs the Firebase CLI and Java 21+)
firebase emulators:exec --only firestore --project demo-appointflow "npm --prefix firestore-tests test"

# Integration tests (needs a running Android emulator)
firebase emulators:exec --only auth,firestore --project demo-appointflow "./gradlew connectedDebugAndroidTest"
```

## Tech stack

- **Language:** Kotlin
- **UI:** Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** Clean Architecture (data / domain / ui), MVVM, use cases
- **DI:** Hilt
- **Async:** Coroutines, Flow
- **Backend:** Firebase Authentication, Cloud Firestore, Firebase Storage
- **Testing:** JUnit, MockK, Turbine, Truth, Firebase Emulator Suite
- **CI:** GitHub Actions

## Project structure

```text
com.stellarforge.composebooking/
├── data/     # Firestore data sources, repository implementations, models
├── di/       # Hilt modules
├── domain/   # Use cases, repository interfaces, domain exceptions
├── ui/       # Compose screens, ViewModels, navigation, theme
└── utils/    # Constants, validation, helpers
```

## Getting started

1. Create a Firebase project and add an Android app with the package name
   `com.stellarforge.composebooking`.
2. Download `google-services.json` into `app/`. The repo only contains
   `app/google-services.json.example`.
3. Enable Email/Password authentication, Firestore and Storage.
4. Deploy the rules: `firebase deploy --only firestore:rules --project <your-project-id>`
5. Set `TARGET_BUSINESS_OWNER_ID` in `utils/FirebaseConstants.kt` to the UID of
   the owner account.

## Screenshots

### Same app, different businesses
The app and theme are the same; only the business profile and services differ.

| Barber | Dental clinic | Law firm |
| :---: | :---: | :---: |
| <img src="screenshots/04_Light_Customer_Service_List.png" width="230"> | <img src="screenshots/24_Dentist.png" width="230"> | <img src="screenshots/25_Lawyer.png" width="230"> |

### Dark mode
| Sign in | Services | Booking |
| :---: | :---: | :---: |
| <img src="screenshots/15_Dark_Customer_SignIn.png" width="230"> | <img src="screenshots/16_Dark_Customer_Service_List.png" width="230"> | <img src="screenshots/17_Dark_Booking_Screen.png" width="230"> |

<details>
<summary><b>More screenshots</b></summary>
<p align="center">
  <img src="screenshots/01_Light_SplashScreen.png" width="180">
  <img src="screenshots/02_Light_Customer_SignUp_Screen.png" width="180">
  <img src="screenshots/05_Light_Booking_Screen.png" width="180">
  <img src="screenshots/10_Light_Schedule_Screen.png" width="180">
  <img src="screenshots/14_Light_Business_Profile.png" width="180">
  <img src="screenshots/20_Dark_Schedule_Screen.png" width="180">
</p>
</details>

## Known limitations

- **Roles are a UI concern, not a security boundary.** The `customer` / `owner`
  role is written by the client at sign up and decides which screens are shown.
  Access is enforced by the security rules through `ownerId` and `userId`, not by
  the role field.
- **Old booking data.** Bookings created before the slot block change use the old
  format and are not protected against overlaps.
- **Storage security rules are not versioned** in this repo; only the Firestore
  rules are.
- **Integration tests are not in CI** because they need an Android emulator.
- **Fixed working hours.** 09:00–18:00 is a constant, not configurable per business.

# AppointFlow: Advanced Appointment Management System
### *Clean Architecture | Jetpack Compose | MVVM | Dagger Hilt | Firebase*

---

### Project Overview
**AppointFlow** is a professional-grade Android application built as a generic, multi-industry appointment management solution. Leveraging **Clean Architecture** and **Jetpack Compose**, the app features a **Dynamic UI Engine** that adapts its theme and logic for businesses such as **Dental Clinics**, **Legal Firms**, and **Barber Shops** in real-time.

### Technical Highlights
- **Clean Architecture:** Strict separation of concerns across **Data**, **Domain**, and **UI** layers for maximum scalability and testability.
- **Jetpack Compose:** A fully declarative, modern UI with **Dynamic Theming** support.
- **Dependency Injection:** Optimized resource management using **Dagger Hilt**.
- **Real-Time Core:** Seamless data synchronization powered by **Firebase**.
- **Modern Tech:** Kotlin Coroutines, Flow, and professional State Management.

### Tech Stack
- **Languages:** Kotlin & Java
- **UI Framework:** Jetpack Compose (Modern Android UI)
- **Architecture:** MVVM (Model-View-ViewModel) + Clean Architecture
- **Dependency Injection:** Dagger Hilt
- **Backend / BaaS:** Firebase (Authentication, Realtime Database, Firestore)
- **Asynchronous Flow:** Kotlin Coroutines & Flow

---

### Proje Özeti
**AppointFlow**, genel amaçlı bir randevu yönetim çözümü olarak tasarlanmış, **Clean Architecture** ve **Jetpack Compose** mimarisi üzerine kurulu profesyonel bir Android uygulamasıdır. "Tek Çekirdek, Sonsuz Sektör" felsefesiyle geliştirilen uygulama; Diş Kliniklerinden Hukuk Bürolarına kadar her işletmeye otomatik uyum sağlayan **Dinamik bir UI Motoruna** sahiptir.

### Teknik Öne Çıkanlar
- **Clean Architecture:** Maksimum ölçeklenebilirlik için **Data**, **Domain** ve **UI** katmanlarının profesyonelce ayrıştırılması.
- **Jetpack Compose:** Tamamen deklaratif arayüz ve sektör bazlı **Dinamik Temalandırma** desteği.
- **Dependency Injection:** **Dagger Hilt** ile optimize edilmiş bağımlılık yönetimi.
- **Real-Time Sync:** **Firebase** ile kesintisiz ve anlık veri senkronizasyonu.
- **Modern Teknoloji:** Kotlin Coroutines, Flow ve profesyonel Durum Yönetimi (State Management).

---

## Project Demo (AppointFlow in Action)

<p align="center">
  <img src="screenshots/appointflow_demo.gif" width="450" alt="AppointFlow Demo">
</p>

---

## Visual Showcase / Uygulama Görselleri

### Industry Adaptability (Sektörel Uyumluluk)
| Personal Care (Barber) | Healthcare (Dental) | Professional (Legal) |
| :---: | :---: | :---: |
| <img src="screenshots/04_Light_Customer_Service_List.png" width="230"> | <img src="screenshots/24_Dentist.png" width="230"> | <img src="screenshots/25_Lawyer.png" width="230"> |

### Dark Mode Experience (Karanlık Mod Deneyimi)
| Customer Login | Service Selection | Booking Slot |
| :---: | :---: | :---: |
| <img src="screenshots/15_Dark_Customer_SignIn.png" width="230"> | <img src="screenshots/16_Dark_Customer_Service_List.png" width="230"> | <img src="screenshots/17_Dark_Booking_Screen.png" width="230"> |

<details>
<summary> <b>Click to view all 27 Screenshots / Tüm Ekran Görüntülerini Gör</b></summary>

### Full Experience Flow
<p align="center">
  <img src="screenshots/01_Light_SplashScreen.png" width="180">
  <img src="screenshots/02_Light_Customer_SignUp_Screen.png" width="180">
  <img src="screenshots/05_Light_Booking_Screen.png" width="180">
  <img src="screenshots/10_Light_Schedule_Screen.png" width="180">
  <img src="screenshots/14_Light_Business_Profile.png" width="180">
  <img src="screenshots/20_Dark_Schedule_Screen.png" width="180">
</p>
</details>

---

## Project Structure / Proje Yapısı (Clean Architecture)

```text
com.stellarforge.composebooking/
├── data/           # Remote & Repository Implementations (Firebase & Repositories)
├── di/             # Dependency Injection Modules (Dagger Hilt)
├── domain/         # Business Logic (Entities, Repository Interfaces & Use Cases)
├── ui/             # Presentation Layer (Compose Screens, Navigation, Theme)
│   ├── components/ # Reusable UI Components
│   ├── navigation/ # App Routing Logic
│   ├── screens/    # Full UI Screens (Booking, Login, Schedule, etc.)
│   └── theme/      # Dynamic Theming & Styling
└── utils/          # Helpers (Constants, Firebase, Validation, AuthManager)

# AppointFlow

[![CI](https://github.com/esrakonya/AppointFlow/actions/workflows/ci.yml/badge.svg)](https://github.com/esrakonya/AppointFlow/actions/workflows/ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF)
![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)

[English](README.md) | Türkçe

Hizmet sektöründeki işletmeler için Kotlin, Jetpack Compose, Clean Architecture ve
Firebase ile geliştirilmiş bir randevu uygulaması. Müşteriler hizmetleri boş saatlere
rezerve eder; işletme sahibi hizmetleri, işletme profilini ve günlük takvimi yönetir.

Her build tek bir işletmeye bağlıdır (`TARGET_BUSINESS_OWNER_ID`). Böylece aynı kod
tabanı bir berber, bir diş kliniği ya da bir hukuk bürosu için ayrı bir uygulama olarak
yayınlanabilir; her işletme kendi profilini ve hizmetlerini tanımlar.

<p align="center">
  <img src="screenshots/appointflow_demo.gif" width="400" alt="AppointFlow demo">
</p>

## Özellikler

**Müşteri**
- E-posta ve şifre ile kayıt olma / giriş yapma
- İşletmenin hizmetlerini görüntüleme
- Tarih ve boş bir saat seçme (çalışma saatleri 09:00–18:00, 15 dakikalık aralıklar,
  en az 30 dakika önceden)
- Yaklaşan randevuları görme ve iptal etme
- Kendi profilini düzenleme

**İşletme sahibi**
- Ayrı işletme sahibi kaydı / girişi
- Hizmet ekleme, düzenleme, silme ve aktif/pasif yapma (ad, açıklama, süre, fiyat)
- İşletme profilini düzenleme ve logo yükleme (Firebase Storage)
- Günlük randevu takvimi

## Çift rezervasyon nasıl önleniyor

Önce uygunluğu kontrol edip sonra rezervasyonu ayrı bir adımda yazmak bir yarış durumu
(race condition) bırakır: iki müşteri aynı saati boş görüp ikisi de rezerve edebilir.
AppointFlow bu açığı üç katmanda kapatır:

1. **Deterministik ID'li sabit zaman blokları.** Her rezervasyon 15 dakikalık
   bloklara bölünür. Her blok, `bookedSlots` koleksiyonunda
   `{ownerId}_{yyyyMMdd}_{HHmm}` ID'li bir dokümandır. Çakışan iki rezervasyon her
   zaman aynı ID'ye sahip en az bir dokümana ihtiyaç duyar.

   ```text
   10:00 rezervasyonu, 45 dk  ->  ..._20261223_1000, ..._1015, ..._1030
   10:30 rezervasyonu, 30 dk  ->  ..._20261223_1030, ..._1045   <- 1030'da çakışır
   ```

2. **Tek transaction.** Randevu ve tüm blokları tek bir Firestore transaction'ı
   içinde yazılır. Transaction önce bütün blokları okur; biri bile varsa
   `SlotAlreadyBookedException` ile iptal olur ve hiçbir şey yazılmaz.

3. **Security rules.** `bookedSlots` dokümanları yalnızca oluşturulabilir, asla
   güncellenemez ve ID'nin blok formatına uyması gerekir. Değiştirilmiş bir istemci
   bile başkasının bloğunun üzerine yazamaz.

Saat, seçildiği an ile onaylandığı an arasında başkası tarafından alınırsa müşteri
"This time was just booked by someone else" mesajını görür ve saat listesi yenilenir.

**Offline.** Dolu saatler her zaman sunucudan okunur (`Source.SERVER`): cache'teki
bir sonuç eski ya da boş olabilir ve dolu saatleri boş gösterir. Bağlantı yoksa
müşteri bunun yerine bir bağlantı mesajı görür. Rezervasyon offline onaylanırsa
seçilen saat korunur, böylece tekrar denenebilir.

## Security rules

Firestore kuralları [`firestore.rules`](firestore.rules) dosyasında versiyonlanır.

| Koleksiyon | Okuma | Yazma |
|---|---|---|
| `users` | Sadece kullanıcının kendisi | Sadece kullanıcının kendisi |
| `businesses` | Giriş yapmış kullanıcılar | Sadece işletme sahibi |
| `services` | Giriş yapmış kullanıcılar | Sadece işletme sahibi |
| `appointments` | Müşteri veya işletme sahibi | Sadece kendi adına oluşturma, kendi randevusunu iptal etme, güncelleme yok |
| `bookedSlots` | Giriş yapmış kullanıcılar | Kendi adına ve geçerli ID ile oluşturma, müşteri veya işletme sahibi tarafından silme, güncelleme yok |

## Testler

| Katman | Kapsam | Sayı | CI'da çalışıyor mu |
|---|---|---|---|
| Unit testler (JUnit, MockK, Turbine, Truth, coroutines-test) | Use case'ler, ViewModel'ler, slot blok mantığı | 150 | Evet |
| Security rules testleri (`@firebase/rules-unit-testing`) | Her koleksiyonu kimin okuyup yazabildiği | 8 | Evet |
| Entegrasyon testleri (instrumented, Firebase emülatörleri) | Eşzamanlı rezervasyonlar, çakışmalar, art arda rezervasyonlar, iptal, kayıt geri alma, eksik profil onarımı | 8 | Hayır, yerelde çalıştırılıyor |

```bash
# Unit testler
./gradlew testDebugUnitTest

# Security rules testleri (Firebase CLI ve Java 21+ gerekir)
firebase emulators:exec --only firestore --project demo-appointflow "npm --prefix firestore-tests test"

# Entegrasyon testleri (çalışan bir Android emülatörü gerekir)
firebase emulators:exec --only auth,firestore --project demo-appointflow "./gradlew connectedDebugAndroidTest"
```

## Teknolojiler

- **Dil:** Kotlin
- **UI:** Jetpack Compose, Material 3, Navigation Compose
- **Mimari:** Clean Architecture (data / domain / ui), MVVM, use case'ler
- **DI:** Hilt
- **Asenkron:** Coroutines, Flow
- **Backend:** Firebase Authentication, Cloud Firestore, Firebase Storage
- **Test:** JUnit, MockK, Turbine, Truth, Firebase Emulator Suite
- **CI:** GitHub Actions

## Proje yapısı

```text
com.stellarforge.composebooking/
├── data/     # Firestore veri kaynakları, repository implementasyonları, modeller
├── di/       # Hilt modülleri
├── domain/   # Use case'ler, repository arayüzleri, domain exception'ları
├── ui/       # Compose ekranları, ViewModel'ler, navigasyon, tema
└── utils/    # Sabitler, doğrulama, yardımcılar
```

## Kurulum

1. Bir Firebase projesi oluşturun ve `com.stellarforge.composebooking` paket adıyla
   bir Android uygulaması ekleyin.
2. `google-services.json` dosyasını `app/` klasörüne indirin. Repoda yalnızca
   `app/google-services.json.example` bulunur.
3. Email/Password authentication, Firestore ve Storage'ı etkinleştirin.
4. Kuralları yayınlayın: `firebase deploy --only firestore:rules --project <proje-id>`
5. `utils/FirebaseConstants.kt` içindeki `TARGET_BUSINESS_OWNER_ID` değerini işletme
   sahibi hesabının UID'si yapın.

## Ekran görüntüleri

### Aynı uygulama, farklı işletmeler
Uygulama ve tema aynıdır; yalnızca işletme profili ve hizmetler farklıdır.

| Berber | Diş kliniği | Hukuk bürosu |
| :---: | :---: | :---: |
| <img src="screenshots/04_Light_Customer_Service_List.png" width="230"> | <img src="screenshots/24_Dentist.png" width="230"> | <img src="screenshots/25_Lawyer.png" width="230"> |

### Karanlık mod
| Giriş | Hizmetler | Rezervasyon |
| :---: | :---: | :---: |
| <img src="screenshots/15_Dark_Customer_SignIn.png" width="230"> | <img src="screenshots/16_Dark_Customer_Service_List.png" width="230"> | <img src="screenshots/17_Dark_Booking_Screen.png" width="230"> |

<details>
<summary><b>Diğer ekran görüntüleri</b></summary>
<p align="center">
  <img src="screenshots/01_Light_SplashScreen.png" width="180">
  <img src="screenshots/02_Light_Customer_SignUp_Screen.png" width="180">
  <img src="screenshots/05_Light_Booking_Screen.png" width="180">
  <img src="screenshots/10_Light_Schedule_Screen.png" width="180">
  <img src="screenshots/14_Light_Business_Profile.png" width="180">
  <img src="screenshots/20_Dark_Schedule_Screen.png" width="180">
</p>
</details>

## Bilinen sınırlamalar

- **Roller bir güvenlik sınırı değil, arayüz içindir.** `customer` / `owner` rolü
  kayıt sırasında istemci tarafından yazılır ve hangi ekranların gösterileceğini
  belirler. Erişim, rol alanıyla değil, security rules içinde `ownerId` ve `userId`
  üzerinden denetlenir.
- **Eski rezervasyon verileri.** Slot blok değişikliğinden önce oluşturulan
  rezervasyonlar eski formattadır ve çakışmaya karşı korunmaz.
- **Storage kuralları** bu repoda versiyonlanmıyor; yalnızca Firestore kuralları
  versiyonlanıyor.
- **Entegrasyon testleri CI'da çalışmıyor**, çünkü bir Android emülatörü gerektiriyor.
- **Sabit çalışma saatleri.** 09:00–18:00 bir sabittir, işletme bazında ayarlanamaz.

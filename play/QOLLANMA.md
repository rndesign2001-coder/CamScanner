# QulayOfis'ni Play Marketga chiqarish

Paket nomi: `uz.qulayofis`. Birinchi yuklashdan keyin uni **hech qachon o‘zgartirib bo‘lmaydi**. Boshqa nom istasangiz, avval `app/build.gradle.kts` faylida almashtiring.

## 1. Hisob ochish

1. https://play.google.com/console saytida dasturchi hisobini oching (bir martalik to‘lov va shaxsni tasdiqlash bor).
2. 2023-yil 13-noyabrdan keyin ochilgan **shaxsiy** hisobda ilova hammaga chiqishidan oldin yopiq sinov shart: kamida 12 kishi, uzluksiz 14 kun. Sinovchilarni oldindan toping.

## 2. Maxfiylik siyosati manzili

1. GitHub repozitoriysida **Settings → Pages** ni oching.
2. **Deploy from a branch**, tarmoq `claude/cool-cannon-dvkin4`, papka `/docs` ni tanlab saqlang.
3. Bir necha daqiqadan keyin manzil ishlaydi: https://rndesign2001-coder.github.io/CamScanner/privacy.html

## 3. Ilova yaratish

1. **Create app**: nomi, tili (o‘zbekcha ro‘yxatda bo‘lmasa, ruscha), turi **App**, **Free**.
2. **Testing → Closed testing** da yangi reliz oching, Play App Signing taklifini qabul qiling va `.aab` faylni yuklang.
3. Sinovchilar emaillarini qo‘shing, havolani ularga yuboring.

## 4. Do‘kon sahifasi

| Maydon | Fayl |
|---|---|
| Nomi va tavsiflari | `listing-uz.md`, `listing-ru.md`, `listing-en.md` |
| Belgisi (512×512) | `icon-512.png` |
| Katta rasm (1024×500) | `feature-uz.png`, `feature-ru.png`, `feature-en.png` |
| Telefon skrinshotlari | `screenshots/` papkasi |

Turkum: **Productivity**. Aloqa uchun email kiritish majburiy va u hammaga ko‘rinadi, shuning uchun alohida email oching.

## 5. App content javoblari

- **Privacy policy:** 2-banddagi manzil.
- **Ads:** No.
- **App access:** hamma imkoniyat kirishsiz ishlaydi (All functionality is available without special access).
- **Target audience:** 18 va undan katta (yoki 13+). Bolalarni tanlamang.
- **Content rating:** Utility/Productivity, zo‘ravonlik va shunga o‘xshash savollarga No.
- **News, Health, Financial, Government:** No.

### Data safety

Hujjat va imzolar telefondan chiqmaydi. Lekin Google ML Kit skaneri texnik ma’lumot yig‘adi, buni yashirmang:

- Does your app collect or share user data: **Yes**
- **App info and performance → Diagnostics** (qurilma modeli, Android va ilova versiyasi, ish tezligi): Collected **Yes**, Shared **No**, maqsadi **Analytics**
- **Device or other IDs:** ML Kit sahifasidagi identifikatorlar qatori `play-services-mlkit-document-scanner` ga tegishli bo‘lsa, buni ham belgilang
- Encrypted in transit: **Yes**
- Users can request deletion: **No**

Yuborishdan oldin Google’ning ro‘yxati bilan solishtiring: https://developers.google.com/ml-kit/android-data-disclosure

### Foreground service permissions (Data sync)

Tavsif uchun matn:

> The user scans or imports pages and the app recognises their text on the device. Recognition of many pages can take several minutes, so it runs as a foreground service with a progress notification and a stop button in the app. It starts only after the user adds pages. If it were interrupted, the user would lose the progress of the current page and would have to restart recognition.

Video: telefonda ekranni yozib oling. Bir nechta sahifa qo‘shing, matnni aniqlash boshlansin, bildirishnomani oching, natija chiqishini ko‘rsating. YouTube’ga “Unlisted” qilib joylang va havolasini bering.

## 6. Hammaga chiqarish

14 kunlik sinovdan keyin **Dashboard → Apply for production** orqali ariza bering. Google sinov qanday o‘tganini so‘raydi, sinovchilar fikrini yozib boring.

## 7. Yangi versiya chiqarish

1. GitHub’da ikkita sirni bir marta kiriting (**Settings → Secrets and variables → Actions**): `PLAY_STORE_PASSWORD` va `PLAY_KEYSTORE_BASE64`.
2. **Actions → Play Market AAB → Run workflow** ni bosing.
3. Chiqqan `.aab` faylni Play Console’ga yangi reliz qilib yuklang.

## Bilib qo‘ying

- Play nusxasi GitHub’dagi APK’dan alohida ilova bo‘lib o‘rnatiladi. Hujjatlarni ko‘chirish: eski ilovada **Sozlamalar → Zaxira nusxa olish**, yangisida **Zaxiradan tiklash**.
- Play nusxasida “barcha fayllarga ruxsat” yo‘q. Android 11 va yangisida foydalanuvchi papkani bir marta tanlaydi. Bu ruxsatni keyin Google’dan alohida so‘rash mumkin.

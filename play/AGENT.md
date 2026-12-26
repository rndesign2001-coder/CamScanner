# QulayOfis: ilova pasporti va Play Console topshirig‘i

Bu hujjat ilovani Play Console’ga joylashda yordam beradigan agent uchun. 1-qism vazifani, 2-qism aniq javoblarni, 3-qism do‘kon matnlarini, 4-qism ilovaning to‘liq imkoniyatlarini beradi.

---

# 1-QISM. AGENTGA TOPSHIRIQ

**Maqsad:** `uz.qulayofis` ilovasini Play Console’da yaratish, **yopiq sinovga (Closed testing)** chiqarish va barcha shakllarni to‘ldirish.

## Kerakli fayllar

Ularni egasi beradi:

| Fayl | Nima uchun |
|---|---|
| `QulayOfis-play-1.1.5.aab` | Yuklanadigan imzolangan paket |
| `QulayOfis-dokon.zip` | `icon-512.png`, `feature-*.png`, `screenshots/` |

`QulayOfis-MAXFIY-kalit.zip` bu ish uchun **kerak emas**. Egasidan uni ham, parolni ham so‘ramang.

## Qoidalar

1. Quyidagilarni faqat egasi bajaradi yoki aniq ruxsat beradi: to‘lov, shaxsni tasdiqlash, parol va kod kiritish, shartnoma va deklaratsiyalarni qabul qilish, relizni tekshiruvga yuborish, production’ga chiqarish.
2. Bu hujjatda javobi yo‘q savol chiqsa, taxmin qilmang, egasidan so‘rang.
3. Tavsifga hujjatda yo‘q imkoniyat, reyting yoki “eng yaxshi”, “№1” kabi so‘z qo‘shmang.
4. Boshqa brendlarni (CamScanner, WPS, Microsoft) ilova nomiga qo‘shmang.
5. Paket nomi birinchi yuklashdan keyin o‘zgarmaydi. Yuklashdan oldin egasidan `uz.qulayofis` ni tasdiqlatib oling.
6. Play Console oynalari o‘zgargan bo‘lishi mumkin. Tugma nomi boshqacha bo‘lsa, ma’nosiga qarang.

## Boshlashdan oldin egasidan so‘rang

- [ ] Hisob ochilganmi va shaxs tasdiqlanganmi? Hisob shaxsiymi yoki tashkilotnikimi?
- [ ] Do‘konda hammaga ko‘rinadigan aloqa emaili qaysi?
- [ ] Ilova qaysi mamlakatlarda chiqadi? (Taklif: O‘zbekiston, keyin boshqalar)
- [ ] Kamida 12 sinovchining Google emaillari bormi?
- [ ] Matnni aniqlash jarayonining videosi olinganmi? (2.6-bandga qarang)
- [ ] GitHub Pages yoqilganmi? (2.2-bandga qarang)

## Ish tartibi

1. **Create app:** nomi 3-qismdan, turi **App**, narxi **Free**. Tilini tanlashda o‘zbekcha bo‘lmasa, ruschani asosiy qiling va inglizchani qo‘shing.
2. **App content:** 2-qismdagi javoblar bilan to‘ldiring.
3. **Main store listing:** matn va rasmlarni joylang.
4. **Store settings:** turkum **Productivity**, aloqa emaili.
5. **Testing → Closed testing:** yangi reliz, Play App Signing yoqilgan, AAB yuklanadi, sinovchilar ro‘yxati va mamlakatlar qo‘shiladi.
6. Xato va ogohlantirishlarni egasiga aynan ko‘chirib ko‘rsating. Tekshiruvga yuborishdan oldin ruxsat oling.
7. Sinov havolasini egasiga bering. Sinovchilar havola orqali qo‘shilishi (opt-in) shart.
8. 2023-yil 13-noyabrdan keyin ochilgan shaxsiy hisobda kamida 12 sinovchi uzluksiz 14 kun qo‘shilgan bo‘lib turishi kerak. Shundan keyin **Dashboard → Apply for production** ochiladi. Manba: https://support.google.com/googleplay/android-developer/answer/14151465

## Yuklangandan keyin solishtiring

| Ko‘rsatkich | Qiymat |
|---|---|
| Paket nomi | `uz.qulayofis` |
| Versiya | 1.1.5 (kod 105) |
| Eng past Android | 7.0 (API 24) |
| Maqsad Android | 16 (API 36) |
| AAB SHA-256 | `41afb5cf98e09e75e6d4d743be7a9360f4e8f64f4b5a8871f4a96cbac0dadc48` |
| Yuklash kaliti SHA-256 | `3B:AF:5D:79:E7:0C:95:6E:63:97:02:D3:2C:57:D1:BC:22:15:A8:1C:E0:AA:AA:37:EE:FA:D2:AE:DA:3A:FE:BC` |

Play Console boshqa versiya yoki paketni ko‘rsatsa, to‘xtang va egasiga ayting.

---

# 2-QISM. APP CONTENT JAVOBLARI

## 2.1. Qisqa javoblar

| Bo‘lim | Javob |
|---|---|
| Ads | No, reklama yo‘q |
| App access | All functionality is available without special access |
| Advertising ID | No. `AD_ID` ruxsati so‘ralmaydi |
| Target audience | 18 va undan katta. Bolalar yoshini belgilamang |
| News, Health, Financial features, Government | No |
| In-app purchases | Hozircha yo‘q |
| Account creation | Ilovada hisob yaratilmaydi |

## 2.2. Privacy policy

Manzil: egasi `privacy.html` faylini o‘z hostingiga joylaydi. **Uning aniq havolasini egasidan so‘rang** va shaklga kiritishdan oldin brauzerda ochilishini tekshiring. Manzilni o‘zingizdan to‘qimang.

## 2.3. Content rating

Turi: **Utility, Productivity, Communication, or Other**. Zo‘ravonlik, jinsiy mazmun, so‘kinish, giyohvand moddalar va qimor bo‘yicha javob: No. Foydalanuvchilar bir-biri bilan yozishmaydi, joylashuv ulashilmaydi, raqamli xarid yo‘q.

## 2.4. Data safety

Hujjat, rasm va imzolar telefondan ishlab chiquvchiga yuborilmaydi. Ammo “Aqlli skaner” uchun ishlatilgan Google ML Kit texnik ma’lumot yig‘adi, shuning uchun umumiy javob **Yes**.

| Savol | Javob |
|---|---|
| Collects or shares required user data | **Yes** |
| All data encrypted in transit | **Yes** |
| Users can request that data is deleted | **No** |
| App info and performance → **Diagnostics** | Collected, not shared. Maqsad: **Analytics** |
| **Device or other IDs** | Pastdagi tekshiruvga qarab |
| Files and docs, Photos, Personal info, Location | Belgilanmaydi |

**Majburiy tekshiruv.** https://developers.google.com/ml-kit/android-data-disclosure sahifasini oching. Ilovada bitta ML Kit kutubxonasi bor: `play-services-mlkit-document-scanner`. Sahifadagi identifikatorlar qatori (“Device or other identifiers”) shu kutubxonaga ham tegishli bo‘lsa, **Device or other IDs** ni Collected, not shared, Analytics deb belgilang. Sahifa boshqa turlarni ham ko‘rsatsa, ularni ham qo‘shing. Bu hujjatni tuzishda o‘sha qatorni to‘liq o‘qib bo‘lmagan.

## 2.5. Ruxsatlar

| Ruxsat | Sababi |
|---|---|
| CAMERA | Hujjat, imzo va QR-kodni suratga olish |
| READ/WRITE_EXTERNAL_STORAGE | Eski Android versiyalarida hujjatlarni ochish va saqlash |
| POST_NOTIFICATIONS | Matnni aniqlash jarayonini ko‘rsatish |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC | Ko‘p sahifali matnni aniqlash uzilib qolmasligi |
| WAKE_LOCK, RECEIVE_BOOT_COMPLETED | Fon ishini boshqaruvchi Android kutubxonasi (WorkManager) |
| INTERNET, ACCESS_NETWORK_STATE | Google ML Kit va WorkManager kutubxonalari |

`MANAGE_EXTERNAL_STORAGE` (barcha fayllarga ruxsat) bu paketda **yo‘q**. Uning deklaratsiyasini to‘ldirmang.

## 2.6. Foreground service: Data sync

Tavsif (inglizcha kiriting):

> The user scans or imports pages and the app recognises their text on the device. Recognition of many pages can take several minutes, so it runs as a foreground service with a progress notification, and the user can stop it in the app. It starts only after the user adds pages or asks for recognition. If it were interrupted, the user would lose the progress of the current page and would have to restart recognition.

Video ssenariysi (egasi telefonda yozib oladi, YouTube’ga Unlisted qilib joylaydi):

1. Ilovani ochish va bir nechta sahifani skanerlash.
2. Matnni aniqlash boshlanishi.
3. Bosh ekranga chiqib, bildirishnomadagi jarayonni ko‘rsatish.
4. Ilovaga qaytib, tayyor matnni ko‘rsatish.

---

# 3-QISM. DO‘KON SAHIFASI

| Rasm | Fayl |
|---|---|
| App icon, 512×512 | `icon-512.png` |
| Feature graphic, 1024×500 | `feature-uz.png`, `feature-ru.png`, `feature-en.png` |
| Phone screenshots, 1080×2160 | `screenshots/` ichidagi 7 ta fayl, raqam tartibida |

Skrinshotlar ilovaning o‘zbekcha ko‘rinishidan olingan. Ruscha va inglizcha sahifaga ham shularni qo‘yish mumkin.

## O‘zbekcha

**App name:**

```
QulayOfis: skaner va hujjatlar
```

**Short description:**

```
Hujjatlarni skanerlang, Word, Excel va PDF fayllarni oching, imzo qo‘ying.
```

**Full description:**

```
QulayOfis telefoningizdagi hujjatlar bilan ishlash uchun: skanerlaydi, ochadi, tahrirlaydi va imzolaydi. Ro‘yxatdan o‘tish va reklama yo‘q. Hujjatlaringiz telefoningizda qoladi.

SKANER
• Varaq chetlarini topib, ortiqcha joyni kesadi
• Kitob sahifalarini avtokadr bilan suratga oladi
• Guvohnomaning ikki tomonini bitta A4 varaqqa joylaydi
• QR-kodni o‘qiydi va yaratadi

MATNNI ANIQLASH
• O‘zbek (lotin va kirill), rus va ingliz tillarida
• Internetsiz ishlaydi
• Natijani Word, PDF yoki matn qilib saqlaydi

HUJJATLAR
• DOCX, XLSX va PPTX fayllarni ochadi va tahrirlaydi
• PDF, ODT, RTF, CSV, TXT va EPUB fayllarni o‘qiydi
• Ariza, shartnoma, rezyume va byudjet shablonlari bor
• Hujjatni ovoz chiqarib o‘qiydi

IMZO VA MUHR
• Qog‘ozdagi imzoni suratdan ajratib oladi
• Uni PDF, Word yoki rasmga qo‘yib, PDF qilib saqlaydi
• Matnli yoki logoli suv belgisi qo‘shadi

PDF
• Birlashtirish, ajratish, sahifalarni burish, hajmini kichraytirish
• Rasmlardan PDF yaratish

XAVFSIZLIK
• Ilovani telefon PIN kodi yoki barmoq izi bilan qulflash
• Hujjat va imzolar zaxirasini ZIP faylga olish

Rasmdan qo‘yilgan imzo tasvir hisoblanadi, u elektron raqamli imzo (ERI) o‘rnini bosmaydi.
```

## Ruscha (ru-RU)

**App name:**

```
QulayOfis: сканер и документы
```

**Short description:**

```
Сканируйте документы, открывайте Word, Excel и PDF, ставьте подпись.
```

**Full description:**

```
QulayOfis работает с документами на вашем телефоне: сканирует, открывает, редактирует и подписывает. Без регистрации и рекламы. Ваши документы остаются на телефоне.

СКАНЕР
• Находит края листа и обрезает лишнее
• Снимает страницы книги с автоспуском
• Размещает две стороны удостоверения на одном листе A4
• Читает и создаёт QR-коды

РАСПОЗНАВАНИЕ ТЕКСТА
• Узбекский (латиница и кириллица), русский и английский
• Работает без интернета
• Сохраняет результат в Word, PDF или текст

ДОКУМЕНТЫ
• Открывает и редактирует DOCX, XLSX и PPTX
• Читает PDF, ODT, RTF, CSV, TXT и EPUB
• Есть шаблоны заявления, договора, резюме и бюджета
• Читает документ вслух

ПОДПИСЬ И ПЕЧАТЬ
• Выделяет подпись с фотографии бумаги
• Ставит её на PDF, Word или изображение и сохраняет в PDF
• Добавляет водяной знак с текстом или логотипом

PDF
• Объединение, разделение, поворот страниц, уменьшение размера
• PDF из изображений

БЕЗОПАСНОСТЬ
• Блокировка приложения PIN-кодом телефона или отпечатком
• Резервная копия документов и подписей в ZIP-файл

Подпись с фотографии является изображением и не заменяет электронную цифровую подпись.
```

## Inglizcha (en-US)

**App name:**

```
QulayOfis: Scanner & Documents
```

**Short description:**

```
Scan documents, open Word, Excel and PDF files, and add your signature.
```

**Full description:**

```
QulayOfis works with documents on your phone: it scans, opens, edits and signs them. No sign-up and no ads. Your documents stay on your phone.

SCANNER
• Finds the sheet edges and crops the rest
• Captures book pages automatically
• Puts both sides of an ID card on one A4 page
• Reads and creates QR codes

TEXT RECOGNITION
• Uzbek (Latin and Cyrillic), Russian and English
• Works offline
• Saves the result as Word, PDF or text

DOCUMENTS
• Opens and edits DOCX, XLSX and PPTX files
• Reads PDF, ODT, RTF, CSV, TXT and EPUB files
• Includes templates for applications, contracts, resumes and budgets
• Reads documents aloud

SIGNATURE AND STAMP
• Extracts your signature from a photo of paper
• Places it on a PDF, Word file or image and saves a PDF
• Adds a text or logo watermark

PDF
• Merge, split, rotate pages and reduce file size
• Create a PDF from images

SECURITY
• Lock the app with your phone PIN or fingerprint
• Back up documents and signatures to a ZIP file

A signature taken from a photo is an image. It does not replace a certified digital signature.
```

## Release notes

```
<uz>
• Skaner yangilandi: varaq chetlari aniqroq kesiladi, filtr hamma sahifaga birdan qo‘llanadi
• Skan endi darhol PDF bo‘ladi, matn olish — xohishga ko‘ra
• Excel, Word, PowerPoint va PDF ni ikki barmoq bilan uzoqlashtirish
</uz>
<ru-RU>
• Новый сканер: точнее обрезка краёв, фильтр сразу для всех страниц
• Скан сразу сохраняется в PDF, распознавание текста — по желанию
• Уменьшение масштаба двумя пальцами в Excel, Word, PowerPoint и PDF
</ru-RU>
<en-US>
• New scanner: more accurate edge cropping, filters for all pages at once
• Scans go straight to PDF, text recognition is optional
• Pinch to zoom out in Excel, Word, PowerPoint and PDF
</en-US>
```

Do‘konga qo‘shilmagan tilning blokini olib tashlang.

---

# 4-QISM. ILOVANING TO‘LIQ IMKONIYATLARI

QulayOfis telefondagi hujjatlarni skanerlaydi, ochadi, tahrirlaydi va imzolaydi. Ilova tili: o‘zbek, rus, ingliz. Ro‘yxatdan o‘tish, reklama va ishlab chiquvchi serveri yo‘q.

## Skanerlash

- Bir betli va ikki betli (yoyilma) rejim, kitob uchun avtokadr
- Varaq chetlarini avtomatik topish, burchaklarni qo‘lda to‘g‘rilash
- Filtrlar: asl rasm, rangli skan, kulrang, oq-qora — bitta, tanlangan yoki hamma sahifaga birdan; yorqinlik va kontrast
- Asl surat saqlanadi: kesish va filtrni istalgan payt bekor qilish mumkin
- Teskari olingan sahifani matniga qarab to‘g‘rilash
- Standart natija — oddiy skan PDF; matn olish faqat foydalanuvchi tanlaganda
- Guvohnomaning ikki tomonini bitta A4 varaqqa joylash
- QR-kodni o‘qish va yaratish
- Galereyadan rasm olish
- “Aqlli skaner” (Google ML Kit, Google Play xizmatlari kerak)

## Matnni aniqlash (OCR)

- O‘zbek lotin, o‘zbek kirill, rus va ingliz tillari
- Telefonning o‘zida, internetsiz ishlaydi
- Qalin matnni aniqlash, kolontitul va sahifa raqamlarini olib tashlash
- Natija: qayta sahifalangan kitob PDF, qidiriladigan PDF, oddiy PDF, DOCX, XLSX, TXT, JPG

## Ochiladigan formatlar

| Turi | Formatlar |
|---|---|
| Ochish va tahrirlash | DOCX, XLSX, PPTX, PPSX |
| Faqat ko‘rish | DOC, XLS, PPT, ODT, ODS, ODP, RTF, CSV, TXT, HTML, EPUB |
| PDF | Ko‘rish, belgilash, sahifalar bilan ishlash. Ichidagi matn to‘g‘ridan-to‘g‘ri tahrirlanmaydi |

300 MB dan katta fayl va parolli Word, Excel, PowerPoint fayllari ochilmaydi. Parolli PDF parol kiritilsa ochiladi.

## Word

- Shrift, o‘lcham, rang, ro‘yxatlar, chekinish, qator oralig‘i
- Jadval, rasm, imzo va sahifa uzilishi qo‘yish
- Qidirish va almashtirish, so‘zlar soni, mundarija
- Sahifa o‘lchami, yo‘nalishi va hoshiyalari
- Shablonlar: ariza, rasmiy xat, rezyume, shartnoma

## Excel

- 80 dan ortiq funksiya, jumladan SUM, IF, VLOOKUP, XLOOKUP, SUMIFS, INDEX, MATCH
- Son formatlari, chegaralar, kataklarni birlashtirish
- Saralash, filtr, qator va ustunni muzlatish, bir nechta varaq
- Shablonlar: kirim-chiqim, hisob-faktura, davomat jadvali

## PowerPoint

- Slayd qo‘shish, nusxalash, o‘chirish va tartibini o‘zgartirish
- Matn qutisi, rasm va shakllar
- Maketlar; 16:9, 4:3 va A4 o‘lchamlar

## PDF

- Birlashtirish, ajratish, sahifalarni burish, o‘chirish va tartiblash
- Hajmini kichraytirish, sahifa raqamlari, parol qo‘yish
- Belgilash, chizish, matn va izoh qo‘shish
- Rasmlardan PDF yaratish
- PDF’dan Word, Excel, JPG va matnga o‘tkazish

## Imzo, muhr va suv belgisi

- Imzoni barmoq bilan chizish yoki qog‘oz suratidan ajratib olish
- Rangini o‘zgartirish, dog‘larni tozalash, o‘chirg‘ich
- PDF, Word yoki rasmga qo‘yish: o‘lcham, burish, shaffoflik, barcha sahifalar, sana va matn
- Matnli yoki logoli suv belgisi

Bu imzo tasvir hisoblanadi. U elektron raqamli imzo (ERI) emas va do‘konda bunday deb yozilmaydi.

## Fayllar

- So‘nggi va tanlangan fayllar, turi bo‘yicha saralash, qidirish
- Nomini o‘zgartirish, ko‘chirish, nusxalash, o‘chirish, ulashish
- Android 11 va yangisida foydalanuvchi papkani bir marta tanlaydi, keyin u ilovada ko‘rinib turadi
- Boshqa ilovalardan “Ochish” va “Ulashish” orqali fayl qabul qilish

## O‘qish va sozlamalar

- Ovoz chiqarib o‘qish (telefondagi TTS ovozi kerak; o‘zbekcha ovoz bo‘lmasa, boshqasi ishlatiladi)
- A4 yoki mobil ko‘rinish, tungi rejim, 6 ta rang mavzusi
- Ilovani telefon PIN kodi yoki barmoq izi bilan qulflash, skrinshotni taqiqlash
- Hujjat, skan va imzolarni ZIP faylga zaxiralash va tiklash

## Cheklovlar va holati

- Internet orqali sinxronlash yo‘q
- Pullik obuna yo‘q
- Avtomatik testlar o‘tgan. Haqiqiy telefonlarda to‘liq sinov yopiq test davomida qilinadi

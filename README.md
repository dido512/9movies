# 7Movies — CloudStream Extension

إضافة (Provider) لـ CloudStream بتشتغل على موقع **7movies.mn** — أفلام ومسلسلات.

---

## المحتويات

| الملف | الوظيفة |
|---|---|
| `SevenMovies.cs3` | ملف الإضافة الجاهز للتثبيت داخل CloudStream |
| `site/repo.json` | ملف المستودع اللي بيتضاف جوه التطبيق |
| `site/plugins.json` | قائمة الإضافات داخل المستودع |
| `site/index.html` | صفحة تعريفية فيها رابط المستودع وزر تحميل |
| `SevenMovies/` | كود المصدر (Kotlin) |

---

## التثبيت

### الطريقة ١ — من ملف مباشرة
1. حمّل `SevenMovies.cs3` على الموبايل.
2. افتح CloudStream ← **Settings ← Extensions ← Install from file**.
3. اختار الملف، وبعد التثبيت هتلاقي **7Movies** في الصفحة الرئيسية.

### الطريقة ٢ — مستودع (Repo)
1. ارفع محتويات مجلد `site/` على أي استضافة تدعم ملفات ثابتة (GitHub Pages مثلًا).
2. خد لينك `repo.json` النهائي.
3. في CloudStream: **Settings ← Extensions ← Add repository** ← الصق اللينك ← ثبّت **7Movies**.

> لو رفعت على GitHub Pages: اعمل مجلد `docs/` وحط فيه ملفات `site/`، وفعّل Pages من Settings ← Pages ← Branch: main / folder: /docs. اللينك هيبقى:
> `https://<username>.github.io/<repo>/repo.json`

---

## المميزات

- تصفح: أفلام، مسلسلات، وكذا تصنيف (أكشن / كوميدي / رعب / أنيميشن / غموض).
- بحث عربي وإنجليزي (عنوان الفيلم أو المسلسل).
- صفحة تفاصيل كاملة: بوستر، قصة، تقييم، سنة، النوع.
- مسلسلات: كل المواسم والحلقات تلقائيًا مع اسم الحلقة ووصفها.
- روابط تشغيل متعددة لكل عنوان (جودات من 480p لحد 4K، وكذا نسخة H.264/HEVC).
- دعم التحميل من جوه التطبيق (Download support).

---

## إعادة البناء من المصدر

محتاج: JDK 17 + Android SDK (platform 35 + build-tools).

```bash
# ضع مسار الـ SDK في local.properties
echo "sdk.dir=/path/to/android-sdk" > local.properties

./gradlew make        # أو: gradle make
# الناتج: SevenMovies/build/SevenMovies.cs3
```

الملف الناتج هو اللي بيتثبت في CloudStream.

---

## ملاحظات تقنية

- الموقع بيعتمد على IDs تبع TMDB، فالصفحات ثابتة: `/movie/{id}` و `/tv/{id}`.
- الإضافة بتستخدم الـ endpoints بتاعة الموقع نفسه:
  - `/api/discover?type=movie|tv&page=N[&genre=ID]`
  - `/api/search?q=...`
  - `/api/tv/{id}/season/{number}`
  - `/api/downloads?...` ← `/api/downloads/file?t=...` (ترجع رابط فيديو مباشر)
- لو الموقع غيّر الدومين، عدّل `mainUrl` في `SevenMoviesProvider.kt` وأعد البناء.
- بعض الملفات القديمة مستضافة على جوجل ومش بتدعم seek؛ الأحدث على R2 وبيشتغل seek عادي.

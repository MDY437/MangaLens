# MangaLens — مترجم المانجا والمانهوا المحلي 100% (Offline On-Device)

تطبيق أندرويد مفتوح المصدر (Kotlin + Jetpack Compose + Material 3 + ONNX Runtime) مبني خصيصاً لترجمة صفحات **المانجا والمانهوا والمانهوا الصينية** (الكتابة العمودية اليابانية/الكورية/الصينية) إلى **العربية (RTL) أو الإنجليزية (LTR) الأفقية** داخل حدود الفقاعة الأصلية دون طمس الرسم، مع حفظ الألوان والظلال والرموز التعبيرية.

> **ضمان الخصوصية:** كل مراحل المعالجة والترجمة والمسح تعمل **100% على الجهاز بلا إنترنت وبلا اشتراكات**. إذن `android.permission.INTERNET` يُستخدم فقط عند ضغط زر «تحميل» الاختياري داخل قسم «النماذج» لتنزيل حزم ONNX من Hugging Face مع التحقق التلقائي من SHA-256.

---

## المعمارية: خط الأنابيب مزدوج المسار (Dual-Track Zero-Error Pipeline)

```mermaid
flowchart TD
    A["الصورة الأصلية (Manga / Manhwa)"] --> B["1. Pre-Processing: إزالة الضوضاء الحافظة للحواف + pHash Cache"]
    B -->|Cache Hit| G["استعادة فورية للترجمة والطبقات"]
    B -->|Cache Miss| C["2. Dual-Track Detection: فقاعات + أعمدة عمودية R←L"]
    C --> D["3. Offline OCR: دمج الأعمدة + Per-Block Lang ID + عزل الإيموجي"]
    D --> E["4. Offline Translation: قاموس ثابت + قفل الشخصيات + [EMO_1]"]
    E --> F["5. Style Extraction & Inpainting: Median RGB + Stroke/Shadow + Mask"]
    F --> H["6. Adaptive RTL/LTR Typesetting: Binary Search Fit + 4 Layers"]
    H --> I["حفظ الصورة النهائية + ملف مشروع .mangalens.json"]
```

## المزايا الرئيسية المنفّذة
1. **المرحلة 1 — التطبيع و pHash Cache:**
   - إزالة الضوضاء الحافظة للحواف (`edgePreservingDenoise`) لحماية حدة الكانجي والهانغول.
   - بصمة **64-bit DCT Perceptual Hash** (`PHashEngine`) لاستعادة اللوحات المتكررة فوراً.
2. **المرحلة 2 — المسار المزدوج:**
   - كشف الفقاعات البيضاء والملوّنة عبر Flood-Fill مع مضلع محيط (Polygon).
   - تجميع الأعمدة العمودية اليابانية/الصينية بترتيب **من اليمين لليسار ومن الأعلى للأسفل**.
   - فصل الرموز التعبيرية والمؤثرات (`♥`, `!?`, `💢`, `♪`) كطبقات مستقلة.
3. **المرحلة 3 — OCR محلي قابل للترقية (ONNX Runtime):**
   - دعم تحميل حزم `manga_ocr_fp16.onnx` و `comic_text_detector_int8.onnx` بالتناوب (Sequential Lazy Loading).
   - كشف لغة كل كتلة بشكل مستقل (`PerBlockLangId`: ياباني / كوري / صيني / عربي / إنجليزي).
4. **المرحلة 4 — الترجمة المحلية وقفل الشخصيات:**
   - محرك ترجمة محلي فوري مدمج (JA/KO/ZH/EN ← AR/EN) مع خيار تشكيل عربي خفيف.
   - **Glossary + Character Lock** لتثبيت أسماء الشخصيات والألقاب (`Senpai` → `سينباي`, `Guild` → `النقابة`).
   - حماية الإيموجي باستخدام Tokens مؤقتة `[EMO_1]` وإعادتها في مكانها المنطقي في RTL/LTR.
5. **المرحلة 5 — استخراج الستايل والمسح النظيف:**
   - حساب **Median RGB** من داخل الحروف لتفادي بكسلات الحواف المضادة للتشويش.
   - تصنيف الخلفية تلقائياً (`SOLID_BUBBLE` / `GRADIENT` / `RAW_ART_SFX`) ومسح بقناع موسّع (2–4 px).
   - دعم فتحة نموذج `lama_inpaint_int8.onnx` للمسح المتقدم فوق الرسم والـ SFX.
6. **المرحلة 6 — إعادة الصياغة الأفقية (0% Overflow):**
   - ربط صحيح للحروف العربية عبر `StaticLayout` مع `TextDirectionHeuristics.RTL`.
   - تقسيم متوازن للأسطر + **Binary Search على `fontSize`** + **Smart Bubble Expand** داخل حدود الفقاعة البيضاء فقط.
   - رسم 4 طبقات: الخلفية الممسوحة ← Stroke/Shadow ← النص ← طبقة الرموز التعبيرية.
7. **واجهة استوديو عربية/إنجليزية متكاملة (Jetpack Compose):**
   - **صفحة مانجا عمودية تجريبية مدمجة** لاختبار كل المراحل فوراً بضغطة واحدة.
   - **مقارنة قبل/بعد (Split Slider)** تفاعلية مع إمكانية النقر على أي فقاعة لتعديل النص/الحجم/اللون/Stroke **دون إعادة الترجمة**.
   - **معالجة دفعات (Batch Queue)** مع شريط تقدم، زر إلغاء، ومراقب RAM حي.
   - **إدارة النماذج المحلية (ONNX)** مع الاستيراد عبر SAF والتحقق من SHA-256.
   - **خطة تحقق وجودة آلية (QA Diagnostics)** تختبر الاحتواء (0%)، التباين على 100 عينة، واستقرار الذاكرة على 50 صفحة متتالية.

---

## التحميل والتثبيت من GitHub
1. ارفع هذا المشروع إلى مستودع GitHub جديد (انظر أوامر الرفع بالأسفل).
2. سيعمل ملف GitHub Actions [build-apk.yml](.github/workflows/build-apk.yml) تلقائياً لبناء نسختي:
   - `MangaLens-release-apk`
   - `MangaLens-debug-apk`
3. حمّل الـ APK مباشرة من تبويب **Actions → Build MangaLens Android APK → Artifacts** أو أنشئ Tag إصدار مثل `v1.0.0` ليظهر تلقائياً في **Releases**:
   ```bash
   git init
   git add .
   git commit -m "Initial MangaLens offline Android app"
   git branch -M main
   git remote add origin https://github.com/<USERNAME>/<REPO>.git
   git push -u origin main
   git tag v1.0.0
   git push origin v1.0.0
   ```

---

## استيراد حزم نماذج ONNX الاختيارية (للترجمة والـ OCR العصبي)
من داخل التطبيق ← تبويب **النماذج**:
| الفتحة | اسم الملف المقترح | الصيغة |
|---|---|---|
| كاشف الفقاعات | `comic_text_detector_int8.onnx` | ONNX INT8 |
| OCR العمودي | `manga_ocr_fp16.onnx` | ONNX FP16 |
| المترجم المحلي | `nllb_200_int8.onnx` | ONNX INT8 |
| ماسح الخلفيات | `lama_inpaint_int8.onnx` | ONNX INT8 |

> النماذج تُحمّل بالتناوب (`Sequential Loading`) وتُغلق تلقائياً عند انخفاض الذاكرة لمنع أخطاء OOM على الهواتف المتوسطة.

## البناء المحلي عبر سطر الأوامر
```bash
./gradlew testDebugUnitTest assembleDebug
```
يُنتج الملف الجاهز للتثبيت في:
```
app/build/outputs/apk/debug/app-debug.apk
```

## الرخصة
MIT License — راجع ملف [LICENSE](LICENSE).

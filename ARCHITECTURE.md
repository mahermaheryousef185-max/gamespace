# Game Space – الهيكل المعماري (بدون روت)

## هيكل المشروع
```
GameSpace/
├── .github/workflows/blank.yml      // بناء APK على GitHub Actions
├── settings.gradle.kts / build.gradle.kts / gradle.properties
└── app/
    ├── build.gradle.kts             // Compose + AndroidX فقط (لا مكتبات روت)
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/                     // الثيم والأيقونة
        └── java/com/example/gamespace/
            ├── GameSpaceApp.kt          // Application فارغ
            ├── MainActivity.kt          // الشاشة الرئيسية (ألعاب، وضع الأداء، تنظيف، Crosshair)
            ├── boost/GameBooster.kt     // كشف الألعاب، تشغيلها، تنظيف الرام، معدل التحديث
            ├── state/OverlayState.kt    // الحالة المشتركة + SharedPreferences
            ├── overlay/OverlayService.kt// الخدمة + اللوحة العائمة + نافذة نقطة التصويب
            └── ui/                      // Theme / Components / CrosshairControls / GamePickerDialog
```

## تدفق العمل
1. `MainActivity` تطلب صلاحية «العرض فوق التطبيقات» والإشعارات.
2. زر «تشغيل الشريط العائم» يشغّل `OverlayService` (Foreground Service من نوع specialUse).
3. الخدمة تضيف نافذتين فوق كل التطبيقات:
   - **اللوحة العائمة**: أيقونة GS قابلة للسحب تتوسع إلى لوحة تحكم (الأوضاع، تنظيف الرام، Crosshair).
   - **نافذة Crosshair**: غير قابلة للّمس (`FLAG_NOT_TOUCHABLE`) في منتصف الشاشة فلا تعيق اللعب.
4. عند إيقاف الخدمة يُعاد معدل التحديث الأصلي ويرجع الوضع إلى «متوازن».

## ما الذي يعمل بدون روت
- **تنظيف الرام:** `ActivityManager.killBackgroundProcesses` لتطبيقات المستخدم فقط، مع حماية اللعبة والمشغّل والكيبورد والاتصال والرسائل.
- **معدل التحديث:** كتابة `peak_refresh_rate` / `min_refresh_rate` (تحتاج صلاحية «تعديل إعدادات النظام») مع حفظ القيمة الأصلية واستعادتها.
- **الألعاب:** كل نسخ ببجي المعروفة + أي تطبيق مثبت تضيفه من زر «+ إضافة لعبة».

## ما لا يمكن بدون روت
- تغيير معالج CPU/GPU أو حدود الحرارة، وقراءة FPS الحقيقي. لذلك وضع «الوحش» = 120Hz + تنظيف رام فقط.
- أندرويد قد يعيد تشغيل بعض التطبيقات بعد قتلها (خصوصًا مع «التشغيل التلقائي» في شاومي).

## تنبيه
ألعاب الأونلاين قد تعتبر أي نافذة عائمة فوقها (نقطة التصويب) تدخلاً وتعرّض الحساب للحظر. المسؤولية على المستخدم.

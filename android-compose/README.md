# تطبيق إدارة الشبكة المحلية (Android Kotlin + Jetpack Compose)

## الطريقة الأسهل بدون تثبيت Android Studio (عبر GitHub السحابي)
يتضمن هذا المجلد ملف `.github/workflows/build-apk.yml` لبناء ملف **APK** مجاناً على خوادم GitHub دون الحاجة لتثبيت Android Studio على جهازك:

1. أنشئ مستودعاً جديداً على حسابك المجاني في **GitHub** (من المتصفح على الهاتف أو الكمبيوتر).
2. ارفع محتويات مجلد `LanManager-Android-Compose` إليه (تأكد من وجود مجلد `.github/workflows/build-apk.yml`).
3. *(اختياري لعرض الخريطة)*: من إعدادات المستودع `Settings -> Secrets and variables -> Actions` أضف سراً باسم `MAPS_API_KEY` وضع فيه مفتاح **Maps SDK for Android**.
4. انتقل إلى تبويب **Actions** واضغط **Build Android APK -> Run workflow**.
5. بعد دقيقتين ستجد ملف جاهزاً للتحميل باسم **LanManager-Debug-APK** — حمّله على هاتفك وثبّته مباشرة!

## الطريقة الثانية: عبر Android Studio على الكمبيوتر
1. افتح هذا المجلد داخل **Android Studio** (`File -> Open`).
2. أضف مفتاح **Maps SDK for Android** في ملف `local.properties`:
   ```properties
   MAPS_API_KEY=ضع_مفتاح_خرائط_جوجل_هنا
   ```
3. اختر **Build -> Build Bundle(s) / APK(s) -> Build APK(s)** لإنتاج ملف APK.

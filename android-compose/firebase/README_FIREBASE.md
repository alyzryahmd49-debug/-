# إعدادات Firebase لمشروع `lanmanager-community` الحالي

هذا المجلد يكمّل **مشروع Firebase الموجود مسبقاً** (`lanmanager-community`) دون إنشاء مشروع أو قاعدة بيانات جديدة أو تغيير `google-services.json`.

## خطوات التفعيل المطلوبة منك داخل Firebase Console

1. **تفعيل تسجيل الدخول المجهول (Anonymous Auth):**
   - افتح `Firebase Console -> Authentication -> Sign-in method`.
   - فعّل خيار **Anonymous** حتى يحصل كل مستخدم على `request.auth.uid` حقيقي تعمل به قواعد الأمان ودوال الخادم دون تغيير شاشة تسجيل الدخول.

2. **التأكد من تفعيل Firebase Cloud Messaging (FCM):**
   - يكون مفعّلاً افتراضياً مع `google-services.json` الحالي، فقط تأكد أن **Cloud Messaging API (V1)** مفعّل في إعدادات المشروع (`Project Settings -> Cloud Messaging`).

3. **ضبط متغيرات كود التفعيل على الخادم (بدون وضع المعادلة داخل APK):**
   - أنشئ ملف `android-compose/firebase/functions/.env` (ولا ترفعه إلى GitHub!) وضع فيه القيم التي تعتمدها حالياً للحفاظ على توافق أكواد العملاء السابقين:
     ```env
     LICENSE_MULT=3
     LICENSE_OFFSET=1234
     ```
   - أو استخدم مجموعة `license_codes` في Firestore لإصدار أكواد تفعيل فردية تُستخدم لمرة واحدة (الحقول: `used: false`, اختياري `phoneNumber`, `boundDeviceId`).

4. **نشر قواعد الأمان والدوال إلى المشروع الحالي:**
   *(يتطلب نشر Cloud Functions أن يكون المشروع على باقة Blaze مع توفر حد مجاني شهري كبير.)*
   ```bash
   cd android-compose/firebase
   npm --prefix functions install
   firebase use lanmanager-community
   firebase deploy --only firestore:rules,functions
   ```

## ملاحظات توافق البيانات الحالية
- جميع المجموعات الحالية (`users`, `community_messages`, `community_posts`, `device_trials`) محفوظة دون حذف أو تغيير.
- الرموز السرية لإشعارات FCM تُحفظ في مجموعة خاصة `user_tokens` لا يمكن لأي مستخدم آخر قراءتها.
- قواعد `device_trials` تمنع أي كتابة مباشرة من تطبيق الهاتف؛ التعديل يتم فقط عبر دوال الخادم الموثوقة بتوقيت الخادم.
- **مهم قبل التبديل الصارم للقواعد:** إذا كان هناك مستخدمون يستخدمون نسخة APK قديمة (قبل هذا التحديث) بدون `ownerUid`/`senderAuthUid`، حدّث التطبيق أولاً على هواتفهم ثم انشر القواعد المشددة.
- بخصوص حدود معرفات Android: يبقى `ANDROID_ID` ثابتاً بعد حذف التطبيق وإعادة تثبيته على نفس الهاتف وبنفس مفتاح التوقيع، لكن إعادة ضبط المصنع أو تغيير مفتاح توقيع APK قد يغيّر المعرف.

# انبار یار — پروژه Android

این مخزن پروژهٔ Android Studio برای اجرای نسخهٔ وب انبار یار در WebView است. HTML و تصویر لانچر در مسیرهای مربوطه قرار دارند. اجرای دوربین زنده نیازمند اجازهٔ دوربین اندروید است؛ برای کدخوانی/عکس، انتخاب فایل نیز مسیر جایگزین دارد.

## ساخت در GitHub

1. فایل `anbaryar_ready_for_github.zip` را از حالت فشرده خارج کنید.
2. محتویات پوشهٔ `anbaryar_final_project` را در ریشهٔ یک مخزن جدید GitHub قرار دهید و commit/push کنید (مطمئن شوید `.github/workflows/main.yml` هم آپلود شده باشد).
3. در GitHub به زبانهٔ **Actions** بروید و workflow با نام **Android CI** را باز کنید. پس از push یا اجرای دستی workflow، خروجی APK را از قسمت **Artifacts** دانلود کنید.
4. فایل `app-debug.apk` را روی گوشی نصب کنید. برای دوربین، اجازهٔ Camera را در اولین درخواست تأیید کنید.

## ساخت محلی

با JDK 17 و Android SDK نصب‌شده، از ریشهٔ پروژه اجرا کنید:

```bash
gradle assembleDebug
```

APK در `app/build/outputs/apk/debug/app-debug.apk` ساخته می‌شود. این پروژه عمداً Gradle Wrapper/JAR ندارد؛ CI، Gradle 8.11.1 را از action رسمی نصب می‌کند و `gradle assembleDebug` را مستقیم اجرا می‌کند. اعتبارسنجی wrapper نیز غیرفعال است تا خطای JAR خراب wrapper رخ ندهد.

## یادداشت مجوز دوربین

در `MainActivity.kt` درخواست `WebChromeClient.onPermissionRequest` به مجوزهای runtime دوربین/میکروفون اندروید متصل شده است. برای دسترسی به `getUserMedia`، WebView از JavaScript و DOM storage پشتیبانی می‌کند. امکان و کیفیت اسکن به نسخهٔ WebView/Android و BarcodeDetector دستگاه وابسته است؛ مسیر عکس/فایل و ورود دستی بارکد جایگزین هستند.


Android scan update: uses WebViewAssetLoader secure local origin, native offline ZXing decoding for selected photos and live camera frames, and image-aware file selection. Build/test is still required on a physical Android device.

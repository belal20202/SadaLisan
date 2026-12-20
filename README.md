# صدى لسان — Sada Lisan

ترجمة فورية هادئة لما تسمعه على هاتفك (أندرويد 10+). يلتقط صوت التشغيل الداخلي، يحوّله إلى نص، يترجمه، ويعرضه فوق أي تطبيق. كل المعالجة على الجهاز.

## بناء APK عبر GitHub
1. أنشئ مستودعاً جديداً على GitHub وارفع كل محتويات هذا المجلد (مع مجلد .github).
2. افتح تبويب Actions ← Build APK ← Run workflow (أو يعمل تلقائياً عند أي push).
3. بعد انتهاء البناء نزّل APK من قسم Artifacts ← SadaLisan-apk.

## ملاحظات
- غيّر البريد في سياسة الخصوصية (Strings.kt: your-email@example.com).
- روابط نماذج Vosk في Languages.kt؛ إن تغيّر رابط راجع https://alphacephei.com/vosk/models
- النسخة الناتجة Debug للتجربة. للنشر في Google Play تحتاج توقيع Release وإعلان خدمة MediaProjection في Play Console.

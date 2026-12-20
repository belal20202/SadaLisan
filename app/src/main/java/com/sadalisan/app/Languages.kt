package com.sadalisan.app

data class VoskLang(val code: String, val url: String, val mb: Int)

object Langs {
    private const val B = "https://alphacephei.com/vosk/models/"

    // لو تغيّر رابط أي نموذج راجع: https://alphacephei.com/vosk/models
    val vosk = listOf(
        VoskLang("en", B + "vosk-model-small-en-us-0.15.zip", 40),
        VoskLang("ar", B + "vosk-model-ar-mgb2-0.4.zip", 318),
        VoskLang("fr", B + "vosk-model-small-fr-0.22.zip", 41),
        VoskLang("de", B + "vosk-model-small-de-0.15.zip", 45),
        VoskLang("es", B + "vosk-model-small-es-0.42.zip", 39),
        VoskLang("pt", B + "vosk-model-small-pt-0.3.zip", 31),
        VoskLang("ru", B + "vosk-model-small-ru-0.22.zip", 45),
        VoskLang("tr", B + "vosk-model-small-tr-0.3.zip", 35),
        VoskLang("it", B + "vosk-model-small-it-0.22.zip", 48),
        VoskLang("hi", B + "vosk-model-small-hi-0.22.zip", 42),
        VoskLang("ja", B + "vosk-model-small-ja-0.22.zip", 48),
        VoskLang("ko", B + "vosk-model-small-ko-0.22.zip", 82),
        VoskLang("zh", B + "vosk-model-small-cn-0.22.zip", 42),
        VoskLang("nl", B + "vosk-model-small-nl-0.22.zip", 39),
        VoskLang("fa", B + "vosk-model-small-fa-0.42.zip", 47)
    )

    fun voskFor(code: String): VoskLang? = vosk.firstOrNull { it.code == code }

    val mlkit = listOf(
        "ar", "en", "fr", "de", "es", "pt", "ru", "tr", "it", "hi", "ja", "ko", "zh", "nl", "fa",
        "ur", "id", "ms", "bn", "th", "vi", "pl", "uk", "ro", "cs", "sv", "da", "no", "fi", "el",
        "he", "hu", "bg", "hr", "sk", "sl", "lt", "lv", "et", "ca", "gl", "af", "sq", "sw", "tl",
        "ta", "te", "kn", "mr", "gu", "ka", "mk", "mt", "be", "is", "ga", "cy", "eo", "ht"
    )
}

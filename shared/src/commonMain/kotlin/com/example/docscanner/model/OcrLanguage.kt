package com.example.docscanner.model

enum class OcrLanguage(
    val displayName: String,
    val nativeName: String,
    val badge: String,
    val flagEmoji: String = "🌐"
) {
    LATIN("English / Latin", "English, Spanish, French, German, etc.", "EN/LATIN", "🌐"),
    DEVANAGARI("Hindi / Devanagari", "हिन्दी, मराठी, संस्कृत", "HI/DEV", "🇮🇳"),
    CHINESE("Chinese", "中文 (简体 / 繁體)", "ZH/CN", "🇨🇳"),
    JAPANESE("Japanese", "日本語 (漢字 / かな)", "JA/JP", "🇯🇵"),
    KOREAN("Korean", "한국어 (한글)", "KO/KR", "🇰🇷");

    companion object {
        fun fromString(value: String): OcrLanguage {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LATIN
        }
    }
}

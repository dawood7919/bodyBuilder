package com.myform.ai.domain.i18n

/**
 * The app ships two languages, so every user-facing text is written inline in both:
 * `tr("Save", "حفظ")`. That keeps each sentence next to the code that builds it (including
 * interpolated numbers), and lets the pure-Kotlin engines explain themselves in the user's language
 * without Android resources. The language is chosen once at start-up; changing it restarts the app.
 */
enum class AppLanguage(val tag: String, val label: String) {
    ARABIC("ar", "العربية"),
    ENGLISH("en", "English"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: ARABIC
    }
}

object I18n {
    /** English by default so tests and tools are deterministic; the app sets this at start-up. */
    @Volatile
    var language: AppLanguage = AppLanguage.ENGLISH

    val isArabic: Boolean get() = language == AppLanguage.ARABIC
}

/** Returns the text for the current language. */
fun tr(en: String, ar: String): String = if (I18n.isArabic) ar else en

/**
 * Arabic count phrases: 1 → singular, 2 → dual, 3–10 → plural, 11+ → singular accusative form.
 * [one], [two], [few], [many] are complete phrases without the number for 1 and 2 (e.g. "مجموعة",
 * "مجموعتان") and the noun alone for the others ("مجموعات", "مجموعة").
 */
fun trCount(n: Int, en1: String, enN: String, one: String, two: String, few: String, many: String): String =
    if (!I18n.isArabic) "$n ${if (n == 1) en1 else enN}"
    else when {
        n == 1 -> one
        n == 2 -> two
        n % 100 in 3..10 -> "$n $few"
        else -> "$n $many"
    }

/** Converts Arabic-Indic and Persian digits and the Arabic decimal separator to ASCII. */
fun String.normalizeDigits(): String = buildString(length) {
    for (ch in this@normalizeDigits) append(
        when (ch) {
            in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
            in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
            '\u066B' -> '.'
            '\u066C' -> ','
            else -> ch
        },
    )
}

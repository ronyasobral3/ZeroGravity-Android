package com.zerogravity.android

/**
 * Runtime localization store (PT-BR <-> English) persisted in SharedPreferences.
 */
object AppStrings {
    @Volatile
    var isEnglish: Boolean = false

    fun tr(pt: String, en: String): String = if (isEnglish) en else pt
}

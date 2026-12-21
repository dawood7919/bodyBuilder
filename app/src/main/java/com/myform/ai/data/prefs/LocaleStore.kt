package com.myform.ai.data.prefs

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import com.myform.ai.domain.i18n.AppLanguage
import com.myform.ai.domain.i18n.I18n
import java.util.Locale
import kotlin.system.exitProcess

/**
 * The app language, kept in plain SharedPreferences because it is needed synchronously in
 * attachBaseContext, before Hilt or DataStore exist. Arabic is the default. Numbers use Latin
 * digits in both languages (`ar-u-nu-latn`), so weights typed and shown always look the same.
 */
object LocaleStore {
    private const val FILE = "locale"
    private const val KEY = "language"

    fun language(context: Context): AppLanguage =
        AppLanguage.fromTag(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))

    fun locale(lang: AppLanguage): Locale = when (lang) {
        AppLanguage.ARABIC -> Locale.forLanguageTag("ar-u-nu-latn")
        AppLanguage.ENGLISH -> Locale.forLanguageTag("en")
    }

    /** Applies the stored language to the process and returns [base] with a matching configuration. */
    fun wrap(base: Context): Context {
        val lang = language(base)
        I18n.language = lang
        val locale = locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        return base.createConfigurationContext(config)
    }

    /** Saves [lang] and restarts the app so every screen, notification and worker uses it. */
    fun change(activity: Activity, lang: AppLanguage) {
        activity.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, lang.tag).commit()
        val restart = activity.packageManager.getLaunchIntentForPackage(activity.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(restart)
        activity.finishAffinity()
        exitProcess(0)
    }
}

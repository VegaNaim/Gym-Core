package com.gymcore.app.utils

import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.gymcore.app.R
import java.util.Locale

object LocaleHelper {
    const val LANG_ES = "es"
    const val LANG_EN = "en"

    @JvmStatic
    fun getCurrentLanguageTag(context: Context): String {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            val primary = appLocales[0]
            return if (primary != null && LANG_EN.equals(primary.language, ignoreCase = true)) {
                LANG_EN
            } else {
                LANG_ES
            }
        }
        val configLocale = context.resources.configuration.locales[0]
        return if (configLocale != null && LANG_EN.equals(configLocale.language, ignoreCase = true)) {
            LANG_EN
        } else {
            LANG_ES
        }
    }

    @JvmStatic
    fun isEnglish(context: Context): Boolean = LANG_EN == getCurrentLanguageTag(context)

    @JvmStatic
    fun getShortLabel(context: Context): String =
        if (isEnglish(context)) context.getString(R.string.language_code_en)
        else context.getString(R.string.language_code_es)

    @JvmStatic
    fun getDisplayLanguage(context: Context): String =
        if (isEnglish(context)) context.getString(R.string.language_english)
        else context.getString(R.string.language_spanish)

    @JvmStatic
    fun setAppLanguage(langTag: String) {
        val normalized = if (LANG_EN.equals(langTag, ignoreCase = true)) LANG_EN else LANG_ES
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    @JvmStatic
    fun localizedContext(base: Context): Context {
        val langTag = getCurrentLanguageTag(base)
        val locale = Locale.forLanguageTag(langTag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    @JvmStatic
    fun showLanguageSelectorDialog(context: Context) {
        val checkedIndex = if (isEnglish(context)) 1 else 0
        val options = arrayOf(
            context.getString(R.string.language_spanish),
            context.getString(R.string.language_english)
        )

        AlertDialog.Builder(context)
            .setTitle(R.string.language_title)
            .setSingleChoiceItems(options, checkedIndex) { dialog, which ->
                UiHelper.vibrateClick(context)
                dialog.dismiss()
                val targetLang = if (which == 1) LANG_EN else LANG_ES
                if (targetLang != getCurrentLanguageTag(context)) {
                    setAppLanguage(targetLang)
                }
            }
            .setNegativeButton(R.string.common_cancel) { _, _ -> UiHelper.vibrateClick(context) }
            .show()
    }
}

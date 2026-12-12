package com.gymcore.app.utils;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.os.LocaleList;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.gymcore.app.R;

import java.util.Locale;

public final class LocaleHelper {
    public static final String LANG_ES = "es";
    public static final String LANG_EN = "en";

    private LocaleHelper() {
    }

    @NonNull
    public static String getCurrentLanguageTag(@NonNull Context context) {
        LocaleListCompat appLocales = AppCompatDelegate.getApplicationLocales();
        if (!appLocales.isEmpty()) {
            Locale primary = appLocales.get(0);
            if (primary != null && LANG_EN.equalsIgnoreCase(primary.getLanguage())) {
                return LANG_EN;
            }
            return LANG_ES;
        }
        Locale configLocale = context.getResources().getConfiguration().getLocales().get(0);
        if (configLocale != null && LANG_EN.equalsIgnoreCase(configLocale.getLanguage())) {
            return LANG_EN;
        }
        return LANG_ES;
    }

    public static boolean isEnglish(@NonNull Context context) {
        return LANG_EN.equals(getCurrentLanguageTag(context));
    }

    @NonNull
    public static String getShortLabel(@NonNull Context context) {
        return isEnglish(context)
                ? context.getString(R.string.language_code_en)
                : context.getString(R.string.language_code_es);
    }

    @NonNull
    public static String getDisplayLanguage(@NonNull Context context) {
        return isEnglish(context)
                ? context.getString(R.string.language_english)
                : context.getString(R.string.language_spanish);
    }

    public static void setAppLanguage(@NonNull String langTag) {
        String normalized = LANG_EN.equalsIgnoreCase(langTag) ? LANG_EN : LANG_ES;
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized));
    }

    @NonNull
    public static Context localizedContext(@NonNull Context base) {
        String langTag = getCurrentLanguageTag(base);
        Locale locale = Locale.forLanguageTag(langTag);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocales(new LocaleList(locale));
        return base.createConfigurationContext(config);
    }

    public static void showLanguageSelectorDialog(@NonNull Context context) {
        boolean currentlyEnglish = isEnglish(context);
        int checkedIndex = currentlyEnglish ? 1 : 0;
        String[] options = {
                context.getString(R.string.language_spanish),
                context.getString(R.string.language_english)
        };

        new AlertDialog.Builder(context)
                .setTitle(R.string.language_title)
                .setSingleChoiceItems(options, checkedIndex, (dialog, which) -> {
                    UiHelper.vibrateClick(context);
                    dialog.dismiss();
                    String targetLang = which == 1 ? LANG_EN : LANG_ES;
                    if (!targetLang.equals(getCurrentLanguageTag(context))) {
                        setAppLanguage(targetLang);
                    }
                })
                .setNegativeButton(R.string.common_cancel, (d, w) -> UiHelper.vibrateClick(context))
                .show();
    }
}

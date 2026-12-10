package com.example.basekotlin.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

public class SystemUtil {

    public static void saveLocale(Context context, String lang) {
        setPreLanguage(context, lang);
    }

    public static Locale resolveLocale(Context context) {
        String language = getPreLanguage(context);
        if (language.equals("")) {
            return Locale.getDefault();
        }
        String[] localeParts = language.split("-");
        if (localeParts.length > 1) {
            return new Locale(localeParts[0], localeParts[1]);
        }
        return new Locale(language);
    }

    public static void setLocale(Context context) {
        Locale locale = resolveLocale(context);
        Locale.setDefault(locale);

        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);
        context.getResources().updateConfiguration(config, context.getResources().getDisplayMetrics());
    }

    public static void changeLang(Context context, String lang) {
        if (lang.equalsIgnoreCase("")) return;
        setPreLanguage(context, lang);
        setLocale(context);
    }

    // Dùng trong attachBaseContext / applyOverrideConfiguration
    public static Context wrapContext(Context context) {
        Locale locale = resolveLocale(context);
        Locale.setDefault(locale);

        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);
        return context.createConfigurationContext(config);
    }

    public static String getPreLanguage(Context mContext) {
        SharedPreferences preferences = mContext.getSharedPreferences("data", Context.MODE_PRIVATE);
        return preferences.getString("KEY_LANGUAGE", "");
    }

    public static void setPreLanguage(Context context, String language) {
        if (language == null || language.equals("")) return;
        SharedPreferences preferences = context.getSharedPreferences("data", Context.MODE_PRIVATE);
        preferences.edit().putString("KEY_LANGUAGE", language).apply();
    }
}
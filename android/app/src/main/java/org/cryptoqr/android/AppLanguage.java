package org.cryptoqr.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.os.LocaleList;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The manifest's locale configuration supplies the same choices to Android and the app. */
final class AppLanguage {
    private static final String SYSTEM = "";
    private static final String KEY = "language_tag";

    private AppLanguage() { }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("app_language", Context.MODE_PRIVATE);
    }

    private static String selection(Context context) {
        if (Build.VERSION.SDK_INT < 33) return preferences(context).getString(KEY, SYSTEM);
        LocaleManager manager = context.getSystemService(LocaleManager.class);
        LocaleList chosen = manager.getApplicationLocales();
        SharedPreferences old = preferences(context);
        if (old.contains(KEY)) {
            // Adopt an existing Android 8–12 choice once when the device upgrades.
            LocaleList migrated = LocaleList.forLanguageTags(old.getString(KEY, SYSTEM));
            if (chosen.isEmpty() && !migrated.isEmpty()) {
                manager.setApplicationLocales(migrated);
                chosen = migrated;
            }
            old.edit().remove(KEY).apply();
        }
        return chosen.isEmpty() ? SYSTEM : chosen.get(0).toLanguageTag();
    }

    private static List<String> supportedTags(Context context) {
        List<String> tags = new ArrayList<>();
        try (XmlResourceParser xml = context.getResources().getXml(R.xml.locale_config)) {
            for (int event = xml.next(); event != XmlResourceParser.END_DOCUMENT; event = xml.next()) {
                if (event == XmlResourceParser.START_TAG && "locale".equals(xml.getName())) {
                    tags.add(xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name"));
                }
            }
        } catch (IOException | XmlPullParserException invalid) {
            throw new IllegalStateException("Invalid locale_config", invalid);
        }
        return tags;
    }

    static Context attach(Context base) {
        String tag = selection(base);
        if (tag.isEmpty()) {
            List<String> supported = supportedTags(base);
            String preferred = base.getResources().getConfiguration().getLocales().toLanguageTags();
            tag = Locale.lookupTag(Locale.LanguageRange.parse(preferred), supported);
            if (tag == null) tag = supported.get(0);
        }
        // Keep the unqualified German resources selectable even on a multilingual device.
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(tag));
        return base.createConfigurationContext(config);
    }

    private static String displayName(Context context, String tag) {
        if (tag.isEmpty()) return context.getString(R.string.language_system);
        Locale locale = Locale.forLanguageTag(tag);
        return locale.getDisplayName(locale);
    }

    static String label(Context context) {
        return context.getString(R.string.language_current, displayName(context, selection(context)));
    }

    static void choose(Activity activity, Runnable refresh) {
        List<String> tags = supportedTags(activity);
        tags.add(0, SYSTEM);
        String[] names = new String[tags.size()];
        for (int i = 0; i < tags.size(); i++) names[i] = displayName(activity, tags.get(i));
        String current = selection(activity);
        new AlertDialog.Builder(activity).setTitle(R.string.language)
                .setSingleChoiceItems(names, tags.indexOf(current), (dialog, index) -> {
                    dialog.dismiss();
                    String next = tags.get(index);
                    if (next.equals(current)) return;
                    if (Build.VERSION.SDK_INT >= 33) {
                        activity.getSystemService(LocaleManager.class)
                                .setApplicationLocales(LocaleList.forLanguageTags(next));
                        refresh.run();
                    } else {
                        preferences(activity).edit().putString(KEY, next).apply();
                        activity.recreate();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}

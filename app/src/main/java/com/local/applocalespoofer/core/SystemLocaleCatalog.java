package com.local.applocalespoofer.core;

import android.content.res.Resources;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SystemLocaleCatalog {

    public static final class LocaleEntry {
        public final String tag;
        public final String displayZh;
        public final String displayNative;
        public final boolean pinned;

        public LocaleEntry(String tag, String displayZh, String displayNative, boolean pinned) {
            this.tag = tag;
            this.displayZh = displayZh;
            this.displayNative = displayNative;
            this.pinned = pinned;
        }
    }

    private static final List<String> PINNED_TAGS = Arrays.asList(
            "en-US",
            "en-GB",
            "ja-JP",
            "ko-KR",
            "zh-TW",
            "zh-HK",
            "zh-CN",
            "de-DE",
            "fr-FR",
            "es-ES"
    );

    private SystemLocaleCatalog() {}

    public static List<LocaleEntry> loadAvailableLocales() {
        Map<String, Locale> map = new LinkedHashMap<>();

        for (String tag : PINNED_TAGS) {
            addIfValid(map, Locale.forLanguageTag(tag));
        }

        try {
            String[] assetLocales = Resources.getSystem().getAssets().getLocales();
            if (assetLocales != null) {
                for (String raw : assetLocales) {
                    Locale parsed = parseFlexibleTag(raw);
                    addIfValid(map, parsed);
                }
            }
        } catch (Throwable ignored) {
        }

        Locale[] available = Locale.getAvailableLocales();
        if (available != null) {
            for (Locale loc : available) {
                addIfValid(map, loc);
            }
        }

        Locale uiLocale = Locale.getDefault();
        List<LocaleEntry> pinned = new ArrayList<>();
        List<LocaleEntry> others = new ArrayList<>();

        for (String tag : PINNED_TAGS) {
            Locale loc = map.remove(tag);
            if (loc != null) {
                pinned.add(toEntry(tag, loc, uiLocale, true));
            }
        }

        for (Map.Entry<String, Locale> entry : map.entrySet()) {
            others.add(toEntry(entry.getKey(), entry.getValue(), uiLocale, false));
        }

        Collections.sort(others, new Comparator<LocaleEntry>() {
            @Override
            public int compare(LocaleEntry a, LocaleEntry b) {
                return a.tag.compareToIgnoreCase(b.tag);
            }
        });

        List<LocaleEntry> result = new ArrayList<>(pinned.size() + others.size());
        result.addAll(pinned);
        result.addAll(others);
        return result;
    }

    public static String describeTag(String tag) {
        if (tag == null || tag.trim().isEmpty()) {
            return "跟随系统";
        }
        Locale loc = Locale.forLanguageTag(tag.trim());
        String zh = loc.getDisplayName(Locale.getDefault());
        if (zh == null || zh.isEmpty()) {
            return tag;
        }
        return zh + " (" + loc.toLanguageTag() + ")";
    }

    private static Locale parseFlexibleTag(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.contains("-r") && trimmed.length() >= 6) {
            trimmed = trimmed.replace("-r", "-");
        }
        trimmed = trimmed.replace('_', '-');
        return Locale.forLanguageTag(trimmed);
    }

    private static void addIfValid(Map<String, Locale> map, Locale loc) {
        if (loc == null) {
            return;
        }
        String lang = loc.getLanguage();
        if (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang)) {
            return;
        }
        String tag = loc.toLanguageTag();
        if (tag == null || tag.isEmpty() || "und".equalsIgnoreCase(tag)) {
            return;
        }
        if (!map.containsKey(tag)) {
            map.put(tag, loc);
        }
    }

    private static LocaleEntry toEntry(String tag, Locale loc, Locale uiLocale, boolean pinned) {
        String zhName = loc.getDisplayName(uiLocale);
        if (zhName == null || zhName.isEmpty()) {
            zhName = tag;
        }
        String nativeName = loc.getDisplayName(loc);
        if (nativeName == null || nativeName.isEmpty()) {
            nativeName = zhName;
        }
        return new LocaleEntry(tag, zhName, nativeName, pinned);
    }
}

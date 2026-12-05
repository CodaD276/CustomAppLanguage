package com.local.applocalespoofer.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

public final class PrefsStore {
    private final SharedPreferences prefs;
    private final boolean worldReadableActive;

    @SuppressWarnings("deprecation")
    public PrefsStore(Context context) {
        SharedPreferences resolved;
        boolean worldReadable = false;
        try {
            resolved = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_WORLD_READABLE);
            worldReadable = true;
            migratePrivatePrefsIfNeeded(context, resolved);
        } catch (SecurityException ignored) {
            resolved = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE);
        }
        this.prefs = resolved;
        this.worldReadableActive = worldReadable;
    }

    private void migratePrivatePrefsIfNeeded(Context context, SharedPreferences target) {
        try {
            SharedPreferences fallback = context.getSharedPreferences(AppConstants.PREFS_NAME, Context.MODE_PRIVATE);
            if (fallback == target) {
                return;
            }
            Map<String, ?> all = fallback.getAll();
            if (all == null || all.isEmpty()) {
                return;
            }
            SharedPreferences.Editor editor = target.edit();
            boolean changed = false;
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                String key = entry.getKey();
                if (!target.contains(key)) {
                    Object val = entry.getValue();
                    if (val instanceof String) {
                        editor.putString(key, (String) val);
                        changed = true;
                    } else if (val instanceof Boolean) {
                        editor.putBoolean(key, (Boolean) val);
                        changed = true;
                    }
                }
            }
            if (changed) {
                editor.apply();
            }
        } catch (Throwable ignored) {
        }
    }

    public boolean isWorldReadableActive() {
        return worldReadableActive;
    }

    public RuleConfig getRule(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return null;
        }
        String tag = prefs.getString(AppConstants.KEY_LOCALE_PREFIX + pkg, null);
        if (tag == null || tag.trim().isEmpty()) {
            return null;
        }
        boolean spoofSys = prefs.getBoolean(AppConstants.KEY_SPOOF_SYSTEM_PREFIX + pkg, true);
        boolean spoofRes = prefs.getBoolean(AppConstants.KEY_SPOOF_RES_PREFIX + pkg, true);
        return new RuleConfig(pkg, tag.trim(), spoofSys, spoofRes);
    }

    public Map<String, RuleConfig> getAllRules() {
        Map<String, RuleConfig> out = new HashMap<>();
        Map<String, ?> all = prefs.getAll();
        if (all == null) {
            return out;
        }
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(AppConstants.KEY_LOCALE_PREFIX)) {
                String pkg = key.substring(AppConstants.KEY_LOCALE_PREFIX.length());
                RuleConfig rule = getRule(pkg);
                if (rule != null) {
                    out.put(pkg, rule);
                }
            }
        }
        return out;
    }

    public void saveRule(String pkg, String localeTag, boolean spoofSystem, boolean spoofResources) {
        if (pkg == null || pkg.isEmpty()) {
            return;
        }
        if (localeTag == null || localeTag.trim().isEmpty()) {
            clearRule(pkg);
            return;
        }
        prefs.edit()
                .putString(AppConstants.KEY_LOCALE_PREFIX + pkg, localeTag.trim())
                .putBoolean(AppConstants.KEY_SPOOF_SYSTEM_PREFIX + pkg, spoofSystem)
                .putBoolean(AppConstants.KEY_SPOOF_RES_PREFIX + pkg, spoofResources)
                .apply();
    }

    public void clearRule(String pkg) {
        if (pkg == null || pkg.isEmpty()) {
            return;
        }
        prefs.edit()
                .remove(AppConstants.KEY_LOCALE_PREFIX + pkg)
                .remove(AppConstants.KEY_SPOOF_SYSTEM_PREFIX + pkg)
                .remove(AppConstants.KEY_SPOOF_RES_PREFIX + pkg)
                .apply();
    }
}

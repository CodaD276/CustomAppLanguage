package com.local.applocalespoofer.xposed;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.icu.util.ULocale;
import android.os.Build;
import android.os.LocaleList;
import android.view.ContextThemeWrapper;

import com.local.applocalespoofer.core.AppConstants;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class LocaleSpoofHook implements IXposedHookLoadPackage {

    private static final String TAG = "[AppLocaleSpoofer] ";
    private static final ThreadLocal<Boolean> REENTRANT = new ThreadLocal<Boolean>() {
        @Override
        protected Boolean initialValue() {
            return Boolean.FALSE;
        }
    };
    private static final Set<Resources> REFRESHED_RESOURCES =
            Collections.newSetFromMap(new WeakHashMap<Resources, Boolean>());
    private static final WeakHashMap<Resources, CachedConfig> CONFIG_CACHE = new WeakHashMap<>();
    private static final AtomicBoolean ASSET_HOOK_LOGGED = new AtomicBoolean(false);

    private static final class CachedConfig {
        final Configuration rawSnapshot;
        final Configuration spoofed;

        CachedConfig(Configuration rawSnapshot, Configuration spoofed) {
            this.rawSnapshot = rawSnapshot;
            this.spoofed = spoofed;
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (lpparam == null || lpparam.packageName == null) {
            return;
        }
        final String pkg = lpparam.packageName;

        if (AppConstants.MODULE_PACKAGE.equals(pkg)) {
            hookSelfStatus(lpparam.classLoader);
            return;
        }

        if ("android".equals(pkg)) {
            return;
        }

        XSharedPreferences prefs = new XSharedPreferences(AppConstants.MODULE_PACKAGE, AppConstants.PREFS_NAME);
        File prefsFile = prefs.getFile();
        if (prefsFile == null || !prefsFile.canRead()) {
            return;
        }
        prefs.reload();

        String rawTag = prefs.getString(AppConstants.KEY_LOCALE_PREFIX + pkg, null);
        if (rawTag == null || rawTag.trim().isEmpty()) {
            return;
        }

        final Locale targetLocale = Locale.forLanguageTag(rawTag.trim());
        final String lang = targetLocale.getLanguage();
        if (lang == null || lang.isEmpty() || "und".equalsIgnoreCase(lang)) {
            XposedBridge.log(TAG + "Invalid locale tag for " + pkg + ": " + rawTag);
            return;
        }

        final boolean spoofSystem = prefs.getBoolean(AppConstants.KEY_SPOOF_SYSTEM_PREFIX + pkg, true);
        final boolean spoofResources = prefs.getBoolean(AppConstants.KEY_SPOOF_RES_PREFIX + pkg, true);
        final LocaleList targetLocaleList = new LocaleList(targetLocale);
        final ULocale targetULocale = ULocale.forLocale(targetLocale);
        final String normalizedTag = targetLocale.toLanguageTag();
        final String country = targetLocale.getCountry();
        final String[] targetLocalesArray = normalizedTag.equals(lang)
                ? new String[]{normalizedTag}
                : new String[]{normalizedTag, lang};

        XposedBridge.log(TAG + "Active for " + pkg
                + " (proc=" + lpparam.processName + ")"
                + ": tag=" + normalizedTag
                + ", spoofSystem=" + spoofSystem
                + ", spoofRes=" + spoofResources);

        applyProcessDefaults(targetLocale, targetLocaleList);
        if (spoofSystem) {
            try {
                forceApplyResourcesLocale(Resources.getSystem(), targetLocaleList);
            } catch (Throwable t) {
                logHookError("initSystemResources", t);
            }
        }

        hookJavaLocale(targetLocale);
        hookLocaleList(targetLocaleList);
        hookULocale(targetULocale);
        hookResourcesAndConfig(
                lpparam.classLoader,
                targetLocale,
                targetLocaleList,
                normalizedTag,
                targetLocalesArray,
                spoofSystem,
                spoofResources);
        hookLocaleManager(pkg, targetLocaleList, spoofSystem, spoofResources);
        if (spoofSystem) {
            hookSystemProperties(lpparam.classLoader, lang, country, normalizedTag);
            hookJavaSystemProperties(lang, country, normalizedTag);
        }
    }

    private static void hookSelfStatus(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                    "com.local.applocalespoofer.core.ModuleStatus",
                    classLoader,
                    "isSelfHookActive",
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            param.setResult(Boolean.TRUE);
                        }
                    });
            XposedBridge.log(TAG + "Self-check hooked");
        } catch (Throwable t) {
            logHookError("hookSelfStatus", t);
        }
    }

    private static void applyProcessDefaults(
            Locale targetLocale,
            LocaleList targetLocaleList) {
        if (Boolean.TRUE.equals(REENTRANT.get())) {
            return;
        }
        REENTRANT.set(Boolean.TRUE);
        try {
            Locale.setDefault(targetLocale);
            Locale.setDefault(Locale.Category.DISPLAY, targetLocale);
            Locale.setDefault(Locale.Category.FORMAT, targetLocale);
            LocaleList.setDefault(targetLocaleList);
        } catch (Throwable t) {
            logHookError("applyProcessDefaults", t);
        } finally {
            REENTRANT.set(Boolean.FALSE);
        }
    }

    private static void hookJavaLocale(final Locale targetLocale) {
        try {
            XposedHelpers.findAndHookMethod(Locale.class, "getDefault", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(targetLocale);
                }
            });
            XposedHelpers.findAndHookMethod(Locale.class, "getDefault", Locale.Category.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(targetLocale);
                }
            });
            XposedHelpers.findAndHookMethod(Locale.class, "setDefault", Locale.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(REENTRANT.get())) {
                        param.args[0] = targetLocale;
                    }
                }
            });
            XposedHelpers.findAndHookMethod(Locale.class, "setDefault", Locale.Category.class, Locale.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(REENTRANT.get())) {
                        param.args[1] = targetLocale;
                    }
                }
            });
        } catch (Throwable t) {
            logHookError("hookJavaLocale", t);
        }
    }

    private static void hookLocaleList(final LocaleList targetLocaleList) {
        try {
            XposedHelpers.findAndHookMethod(LocaleList.class, "getDefault", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(targetLocaleList);
                }
            });
            XposedHelpers.findAndHookMethod(LocaleList.class, "getAdjustedDefault", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(targetLocaleList);
                }
            });
            XposedHelpers.findAndHookMethod(LocaleList.class, "setDefault", LocaleList.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(REENTRANT.get())) {
                        param.args[0] = targetLocaleList;
                    }
                }
            });
            XposedHelpers.findAndHookMethod(LocaleList.class, "setDefault", LocaleList.class, int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(REENTRANT.get())) {
                        param.args[0] = targetLocaleList;
                        param.args[1] = 0;
                    }
                }
            });
        } catch (Throwable t) {
            logHookError("hookLocaleList", t);
        }
    }

    private static void hookULocale(final ULocale targetULocale) {
        try {
            XposedHelpers.findAndHookMethod(ULocale.class, "getDefault", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(targetULocale);
                }
            });
            XposedHelpers.findAndHookMethod(ULocale.class, "getDefault", ULocale.Category.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    param.setResult(targetULocale);
                }
            });
            XposedBridge.hookAllMethods(ULocale.class, "setDefault", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(REENTRANT.get()) && param.args != null) {
                        for (int i = 0; i < param.args.length; i++) {
                            if (param.args[i] instanceof ULocale) {
                                param.args[i] = targetULocale;
                            }
                        }
                    }
                }
            });
        } catch (Throwable t) {
            logHookError("hookULocale", t);
        }
    }

    private static void hookResourcesAndConfig(
            ClassLoader classLoader,
            final Locale targetLocale,
            final LocaleList targetLocaleList,
            final String normalizedTag,
            final String[] targetLocalesArray,
            final boolean spoofSystem,
            final boolean spoofResources) {
        final Resources sysRes = safeGetSystemResources();
        final AssetManager sysAssets = (sysRes != null) ? sysRes.getAssets() : null;
        final Object sysResImpl = safeGetResourcesImpl(sysRes);

        if (spoofSystem || spoofResources) {
            try {
                XposedHelpers.findAndHookMethod(Resources.class, "getConfiguration", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(REENTRANT.get())) {
                            return;
                        }
                        boolean isSystemRes = (sysRes != null && param.thisObject == sysRes);
                        if (isSystemRes && !spoofSystem) {
                            return;
                        }
                        if (!isSystemRes && !spoofResources) {
                            return;
                        }
                        Object res = param.getResult();
                        if (res instanceof Configuration && param.thisObject instanceof Resources) {
                            Configuration cfg = (Configuration) res;
                            Locale primary = getPrimaryLocale(cfg);
                            if (!targetLocale.equals(primary)) {
                                param.setResult(resolveSpoofedConfig(
                                        (Resources) param.thisObject, cfg, targetLocaleList));
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                logHookError("Resources.getConfiguration", t);
            }

            try {
                XC_MethodHook assetCfgHook = new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        boolean isSysAsset = (sysAssets != null && param.thisObject == sysAssets);
                        if (isSysAsset && !spoofSystem) {
                            return;
                        }
                        if (!isSysAsset && !spoofResources) {
                            return;
                        }
                        Object[] args = param.args;
                        if (args != null && args.length >= 14) {
                            if (args[0] instanceof Integer && args[1] instanceof Integer
                                    && (args[2] == null || args[2] instanceof String)) {
                                args[2] = normalizedTag;
                            }
                            for (int i = 3; i < args.length; i++) {
                                if (args[i] instanceof String[]) {
                                    args[i] = targetLocalesArray;
                                }
                            }
                            if (ASSET_HOOK_LOGGED.compareAndSet(false, true)) {
                                XposedBridge.log(TAG + "AssetManager.setConfiguration intercepted (isSys="
                                        + isSysAsset + ", locale=" + normalizedTag + ")");
                            }
                        }
                    }
                };
                XposedBridge.hookAllMethods(AssetManager.class, "setConfiguration", assetCfgHook);
                XposedBridge.hookAllMethods(AssetManager.class, "setConfigurationInternal", assetCfgHook);
            } catch (Throwable t) {
                logHookError("AssetManager.setConfiguration", t);
            }

            try {
                Class<?> resourcesImplClass = XposedHelpers.findClassIfExists("android.content.res.ResourcesImpl", classLoader);
                if (resourcesImplClass != null) {
                    XposedBridge.hookAllMethods(resourcesImplClass, "updateConfiguration", new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            boolean isSysImpl = (sysResImpl != null && param.thisObject == sysResImpl);
                            if (isSysImpl && !spoofSystem) {
                                return;
                            }
                            if (!isSysImpl && !spoofResources) {
                                return;
                            }
                            patchConfigArgs(param.args, targetLocale, targetLocaleList);
                        }
                    });
                    if (spoofResources) {
                        XposedBridge.hookAllConstructors(resourcesImplClass, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                patchConfigArgs(param.args, targetLocale, targetLocaleList);
                            }
                        });
                    }
                }
            } catch (Throwable t) {
                logHookError("ResourcesImpl.updateConfiguration", t);
            }
        }

        if (spoofResources) {
            XC_MethodHook patchConfigHook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    patchConfigArgs(param.args, targetLocale, targetLocaleList);
                }
            };

            try {
                Class<?> resMgrClass = XposedHelpers.findClassIfExists("android.app.ResourcesManager", classLoader);
                if (resMgrClass != null) {
                    XposedBridge.hookAllMethods(resMgrClass, "applyConfigurationToResources", patchConfigHook);
                    XposedBridge.hookAllMethods(resMgrClass, "applyConfigurationToResourcesLocked", patchConfigHook);
                }
            } catch (Throwable t) {
                logHookError("ResourcesManager", t);
            }

            try {
                Class<?> ctxImplClass = XposedHelpers.findClassIfExists("android.app.ContextImpl", classLoader);
                if (ctxImplClass != null) {
                    XposedHelpers.findAndHookMethod(ctxImplClass, "createConfigurationContext", Configuration.class, patchConfigHook);
                }
            } catch (Throwable t) {
                logHookError("ContextImpl.createConfigurationContext", t);
            }

            try {
                Class<?> cfgControllerClass = XposedHelpers.findClassIfExists("android.app.ConfigurationController", classLoader);
                if (cfgControllerClass != null) {
                    XposedBridge.hookAllMethods(cfgControllerClass, "handleConfigurationChanged", patchConfigHook);
                }
            } catch (Throwable t) {
                logHookError("ConfigurationController", t);
            }

            try {
                Class<?> actThreadClass = XposedHelpers.findClassIfExists("android.app.ActivityThread", classLoader);
                if (actThreadClass != null) {
                    XposedBridge.hookAllMethods(actThreadClass, "handleConfigurationChanged", patchConfigHook);
                }
            } catch (Throwable t) {
                logHookError("ActivityThread.handleConfigurationChanged", t);
            }

            try {
                XposedHelpers.findAndHookMethod(
                        ContextThemeWrapper.class,
                        "applyOverrideConfiguration",
                        Configuration.class,
                        patchConfigHook);
            } catch (Throwable t) {
                logHookError("ContextThemeWrapper.applyOverrideConfiguration", t);
            }

            try {
                XposedHelpers.findAndHookMethod(Activity.class, "attachBaseContext", Context.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.thisObject instanceof Activity) {
                            try {
                                forceApplyResourcesLocale(
                                        ((Activity) param.thisObject).getResources(),
                                        targetLocaleList);
                            } catch (Throwable t) {
                                logHookError("Activity.attachBaseContext.res", t);
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                logHookError("Activity.attachBaseContext", t);
            }
        }

        try {
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    applyProcessDefaults(targetLocale, targetLocaleList);
                    if (spoofResources && param.thisObject instanceof Application) {
                        try {
                            Resources appRes = ((Application) param.thisObject).getResources();
                            forceApplyResourcesLocale(appRes, targetLocaleList);
                        } catch (Throwable t) {
                            logHookError("Application.attach.appRes", t);
                        }
                    }
                    if (spoofSystem) {
                        try {
                            forceApplyResourcesLocale(Resources.getSystem(), targetLocaleList);
                        } catch (Throwable t) {
                            logHookError("Application.attach.sysRes", t);
                        }
                    }
                }
            });
        } catch (Throwable t) {
            logHookError("Application.attach", t);
        }
    }

    private static void hookLocaleManager(
            final String pkg,
            final LocaleList targetLocaleList,
            final boolean spoofSystem,
            final boolean spoofResources) {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            Class<?> lmClass = XposedHelpers.findClassIfExists("android.app.LocaleManager", null);
            if (lmClass == null) {
                return;
            }
            if (spoofSystem) {
                XposedHelpers.findAndHookMethod(lmClass, "getSystemLocales", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        param.setResult(targetLocaleList);
                    }
                });
            }
            if (spoofResources) {
                XposedHelpers.findAndHookMethod(lmClass, "getApplicationLocales", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        param.setResult(targetLocaleList);
                    }
                });
                XposedHelpers.findAndHookMethod(lmClass, "getApplicationLocales", String.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (pkg.equals(param.args[0])) {
                            param.setResult(targetLocaleList);
                        }
                    }
                });
            }
        } catch (Throwable t) {
            logHookError("hookLocaleManager", t);
        }
    }

    private static void hookSystemProperties(
            ClassLoader classLoader,
            final String lang,
            final String country,
            final String normalizedTag) {
        try {
            Class<?> spClass = XposedHelpers.findClassIfExists("android.os.SystemProperties", classLoader);
            if (spClass == null) {
                return;
            }
            XposedHelpers.findAndHookMethod(spClass, "get", String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String val = resolveSysPropValue((String) param.args[0], lang, country, normalizedTag);
                    if (val != null) {
                        param.setResult(val);
                    }
                }
            });
            XposedHelpers.findAndHookMethod(spClass, "get", String.class, String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String val = resolveSysPropValue((String) param.args[0], lang, country, normalizedTag);
                    if (val != null) {
                        param.setResult(val);
                    }
                }
            });
        } catch (Throwable t) {
            logHookError("hookSystemProperties", t);
        }
    }

    private static void hookJavaSystemProperties(
            final String lang,
            final String country,
            final String normalizedTag) {
        try {
            XposedHelpers.findAndHookMethod(System.class, "getProperty", String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String val = resolveJavaPropValue((String) param.args[0], lang, country, normalizedTag);
                    if (val != null) {
                        param.setResult(val);
                    }
                }
            });
            XposedHelpers.findAndHookMethod(System.class, "getProperty", String.class, String.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String val = resolveJavaPropValue((String) param.args[0], lang, country, normalizedTag);
                    if (val != null) {
                        param.setResult(val);
                    }
                }
            });
        } catch (Throwable t) {
            logHookError("hookJavaSystemProperties", t);
        }
    }

    private static String resolveSysPropValue(String key, String lang, String country, String normalizedTag) {
        if (key == null) {
            return null;
        }
        switch (key) {
            case "persist.sys.locale":
            case "ro.product.locale":
            case "sys.locale":
                return normalizedTag;
            case "persist.sys.language":
            case "persist.sys.language_persisted":
            case "ro.product.locale.language":
                return lang;
            case "persist.sys.country":
            case "ro.product.locale.region":
                return country != null ? country : "";
            default:
                return null;
        }
    }

    private static String resolveJavaPropValue(String key, String lang, String country, String normalizedTag) {
        if (key == null) {
            return null;
        }
        switch (key) {
            case "user.language":
                return lang;
            case "user.region":
            case "user.country":
                return country != null ? country : "";
            case "user.locale":
                return normalizedTag;
            default:
                return null;
        }
    }

    private static void patchConfigArgs(Object[] args, Locale targetLocale, LocaleList targetLocaleList) {
        if (args == null || Boolean.TRUE.equals(REENTRANT.get())) {
            return;
        }
        REENTRANT.set(Boolean.TRUE);
        try {
            for (int i = 0; i < args.length; i++) {
                if (args[i] instanceof Configuration) {
                    Configuration cfg = (Configuration) args[i];
                    Locale primary = getPrimaryLocale(cfg);
                    if (!targetLocale.equals(primary)) {
                        Configuration copy = new Configuration(cfg);
                        copy.setLocales(targetLocaleList);
                        args[i] = copy;
                    }
                }
            }
        } finally {
            REENTRANT.set(Boolean.FALSE);
        }
    }

    @SuppressWarnings("deprecation")
    private static void forceApplyResourcesLocale(Resources res, LocaleList targetLocaleList) {
        if (res == null || Boolean.TRUE.equals(REENTRANT.get())) {
            return;
        }
        synchronized (REFRESHED_RESOURCES) {
            if (REFRESHED_RESOURCES.contains(res)) {
                return;
            }
        }
        REENTRANT.set(Boolean.TRUE);
        try {
            Configuration current = res.getConfiguration();
            Configuration copy = new Configuration(current);
            copy.setLocales(targetLocaleList);
            res.updateConfiguration(copy, res.getDisplayMetrics());
            synchronized (REFRESHED_RESOURCES) {
                REFRESHED_RESOURCES.add(res);
            }
        } finally {
            REENTRANT.set(Boolean.FALSE);
        }
    }

    private static Configuration resolveSpoofedConfig(
            Resources res, Configuration cfg, LocaleList targetLocaleList) {
        synchronized (CONFIG_CACHE) {
            CachedConfig entry = CONFIG_CACHE.get(res);
            if (entry != null && cfg.diff(entry.rawSnapshot) == 0
                    && targetLocaleList.get(0).equals(getPrimaryLocale(entry.spoofed))) {
                return entry.spoofed;
            }
            Configuration rawCopy = new Configuration(cfg);
            Configuration spoofed = new Configuration(cfg);
            spoofed.setLocales(targetLocaleList);
            CONFIG_CACHE.put(res, new CachedConfig(rawCopy, spoofed));
            return spoofed;
        }
    }

    private static Locale getPrimaryLocale(Configuration cfg) {
        if (cfg == null) {
            return null;
        }
        LocaleList list = cfg.getLocales();
        if (list != null && !list.isEmpty()) {
            return list.get(0);
        }
        return cfg.locale;
    }

    private static Resources safeGetSystemResources() {
        try {
            return Resources.getSystem();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object safeGetResourcesImpl(Resources res) {
        if (res == null) {
            return null;
        }
        try {
            Field f = Resources.class.getDeclaredField("mResourcesImpl");
            f.setAccessible(true);
            return f.get(res);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void logHookError(String where, Throwable t) {
        XposedBridge.log(TAG + "Error in " + where + ": " + t);
        XposedBridge.log(t);
    }
}

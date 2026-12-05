<div align="center">

<img src="docs/icon.svg" width="104" alt="CustomAppLanguage icon" />

# CustomAppLanguage

Let a specific app think your phone runs another system language — without changing your real system language.

<p>
  <img src="https://img.shields.io/badge/OS-Android%2010--17-34C759?style=flat&logo=android&logoColor=white" alt="Android 10-17" />
  <img src="https://img.shields.io/badge/Env-Root%20%7C%20Zygisk-FF9500?style=flat&logo=linux&logoColor=white" alt="Root and Zygisk" />
  <img src="https://img.shields.io/badge/Framework-LSPosed%20(API%20%E2%89%A5%2093)-5856D6?style=flat" alt="LSPosed API 93+" />
  <a href="https://github.com/CodaD276/CustomAppLanguage/releases">
    <img src="https://img.shields.io/badge/Package-APK%20(~116%20KB)-007AFF?style=flat" alt="APK Package" />
  </a>
</p>

<p>
  <a href="https://github.com/CodaD276/CustomAppLanguage/releases">
    <img src="https://img.shields.io/github/v/release/CodaD276/CustomAppLanguage?style=flat&color=0A84FF&label=Release" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Built%20with-Vibe%20Coding%20%C2%B7%20AI-AF52DE?style=flat" alt="Built with AI Vibe Coding" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-PolyForm%20Noncommercial%201.0.0-8E8E93?style=flat" alt="PolyForm Noncommercial License" />
  </a>
</p>

<p>
  <b>English</b> · <a href="README.zh-CN.md">简体中文</a> ·
  <a href="https://github.com/CodaD276/CustomAppLanguage/releases">Download APK</a> ·
  <a href="#compatibility">Compatibility</a> ·
  <a href="#build-from-source">Build</a>
</p>

</div>

---

> [!NOTE]
> This is an **AI-built (vibe coding)** personal tool shared for non-commercial open-source use under the [PolyForm Noncommercial License 1.0.0](LICENSE).

## What problem does it solve?

Android 13 added a native per-app language picker, but it only swaps an app's own UI strings. Many apps still check what language **the whole phone** is set to — and hide or disable certain features unless the global system language matches.

**CustomAppLanguage** isolates system-level locale APIs inside the target app's process only. Everything else on your phone stays in your native language, while the selected app sees whatever system language you assign to it.

## Switches per app

Each app can be given any locale your system knows about, plus two independent toggles:

| Switch | What it changes inside the target app | Typical use |
| --- | --- | --- |
| **Spoof system locale** | `Locale.getDefault()`, `LocaleList`, ICU `ULocale`, `Resources.getSystem()`, `LocaleManager.getSystemLocales()`, `SystemProperties` (`persist.sys.locale`, `ro.product.locale`, etc.), and `System.getProperty("user.language" / "user.region")` | Unlock features gated by the phone's system language |
| **Switch app UI language** | The app's own `Resources`, `Configuration`, and `AssetManager.setConfiguration` locale stack | Switch the app UI text too — or leave OFF to keep your native UI |

- Unconfigured apps are skipped immediately at load time.
- `system_server` (`android`) is never hooked.
- Lightweight APK (~116 KB): pure Android SDK views, no AndroidX, no third-party dependencies, no internet permission.

## Requirements & compatibility

| Requirement | Details |
| --- | --- |
| **Android** | Android 10 – 17 (API 29 – 37) |
| **Root** | Magisk / KernelSU / APatch with Zygisk enabled |
| **Hook Framework** | **LSPosed** (or compatible fork), Xposed API ≥ 93 with `xposedsharedprefs` |
| **One-tap restart** | Optional root shell (`am force-stop`); falls back to opening App Info if root is denied |

<a id="compatibility"></a>

| Environment | Status | Notes |
| --- | --- | --- |
| Android 17 + LSPosed 2.x | ✅ Tested | Confirmed working on real device |
| Other Android 10+ ROMs with LSPosed (AOSP, Pixel, HyperOS, One UI, etc.) | 🟡 Expected to work | Hooks only standard Java / AOSP framework APIs; each hook fails safely if a method is missing |
| EdXposed / legacy Xposed | ❌ Unsupported | Lacks `xposedsharedprefs` support |
| LSPatch (non-root) | 🟡 Untested | Preference sharing and one-tap force-stop may not work |

> [!TIP]
> Tried it on another device or ROM? Feel free to open an issue with your Android version, ROM, and LSPosed version.

## Install & usage

1. Download the APK from [Releases](https://github.com/CodaD276/CustomAppLanguage/releases) and install it.
2. Open **LSPosed Manager → Modules → Per-App System Locale**, enable the module, and check the target apps in its **Scope** (keep the module itself checked so the status indicator works).
3. Open **Per-App System Locale**, tap an app, pick a locale (e.g. `English (United States)`), adjust the two switches if needed, and tap **Save & Relaunch App**.
4. To remove a rule later, open the app again and choose **Follow System**.

> [!IMPORTANT]
> Changes apply on the next cold start of the target app. Keep in mind that server-side checks, account region locks, SIM country codes, time zones, and IP addresses are outside the scope of locale spoofing. Some apps also cache translations on disk, so clearing the target app's cache may be needed after changing its language.

<details>
<summary><b>How it works under the hood</b></summary>

1. In `handleLoadPackage`, the module reads per-package preferences via `XSharedPreferences` (`MODE_WORLD_READABLE` backed by `xposedsharedprefs`). If no rule exists (or if the package is `android`), it returns immediately.
2. It updates process-local defaults (`Locale`, `LocaleList`) and hooks getters/setters on `Locale`, `LocaleList`, and ICU `ULocale` so the app cannot reset them back to the real system locale.
3. In `Resources.getConfiguration()`, it returns a cloned `Configuration` with the target `LocaleList` (without mutating the internal instance in-place), patches updates across `ResourcesImpl`, `ResourcesManager`, `ContextImpl`, `ConfigurationController`, `ActivityThread`, and `ContextThemeWrapper`, and rewrites `AssetManager.setConfiguration` locale args so Android loads the matching resource split.
4. For `LocaleManager`, `android.os.SystemProperties`, and `java.lang.System`, it intercepts locale-related queries inside the hooked app process only.

</details>

<a id="build-from-source"></a>

<details>
<summary><b>Build from source (no Gradle required)</b></summary>

Prerequisites:
- **JDK 17+** (`JAVA_HOME` set, or `javac` on `PATH`)
- **Android SDK** with `platforms;android-36` and `build-tools;36.0.0` (`ANDROID_HOME` or `ANDROID_SDK_ROOT`)
- **Python 3.8+**

```bash
python build.py
# -> dist/AppLocaleSpoofer-v<version>.apk
```

Optional environment variables (or `jdk.dir` / `sdk.dir` in a gitignored `local.properties`):
- `ANDROID_PLATFORM` (default `android-36`)
- `ANDROID_BUILD_TOOLS` (default: newest installed)
- `ALS_KEYSTORE`, `ALS_KEYSTORE_PASS`, `ALS_KEY_ALIAS`, `ALS_KEY_PASS` for release signing (otherwise a debug keystore is created in `build/`)

`stubs/` contains compile-only stubs of the classic Xposed API. `build.py` verifies with `dexdump` that zero stub definitions are packaged into `classes.dex`.

</details>

<details>
<summary><b>Project layout</b></summary>

```text
app/src/main/
├── AndroidManifest.xml
├── assets/xposed_init                 # Module entry point
├── java/com/local/applocalespoofer/
│   ├── core/                          # Preferences, rules, system locale catalog
│   ├── ui/                            # Settings-style UI & locale sheet
│   └── xposed/LocaleSpoofHook.java    # Hook implementation
└── res/                               # Icons, strings (EN / ZH), styles
stubs/                                 # Compile-only Xposed API stubs
build.py                               # Minimal APK build & verification script
```

</details>

## Acknowledgements

- [LSPosed](https://github.com/LSPosed/LSPosed) & the classic Xposed API — runtime hook injection and `xposedsharedprefs` support.
- [Apple Human Interface Guidelines](https://developer.apple.com/design/human-interface-guidelines/) — visual and interaction reference for the grouped settings UI.
- [PolyForm Project](https://polyformproject.org/) — PolyForm Noncommercial License 1.0.0.

## Disclaimer & License

- **Disclaimer**: This tool is intended for personal experimentation and learning. Modifying app behavior may conflict with an app's terms of service; use it at your own discretion. Not affiliated with Google, Apple, or the LSPosed team.
- **License**: Released under the [PolyForm Noncommercial License 1.0.0](LICENSE) — free for personal, educational, and research use; commercial use is not permitted.

Required Notice: `Copyright (c) 2026 CodaD276`

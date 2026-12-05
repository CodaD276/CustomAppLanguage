<div align="center">

<img src="docs/icon.svg" width="104" alt="独立系统语言图标" />

# 独立系统语言 (CustomAppLanguage)

让指定应用以为整台手机正在使用另一种系统语言——而手机本身的全局语言保持不变。

<p>
  <img src="https://img.shields.io/badge/系统-Android%2010--17-34C759?style=flat&logo=android&logoColor=white" alt="Android 10-17" />
  <img src="https://img.shields.io/badge/环境-Root%20%7C%20Zygisk-FF9500?style=flat&logo=linux&logoColor=white" alt="Root 与 Zygisk" />
  <img src="https://img.shields.io/badge/框架-LSPosed%20(API%20%E2%89%A5%2093)-5856D6?style=flat" alt="LSPosed API 93+" />
  <a href="https://github.com/CodaD276/CustomAppLanguage/releases">
    <img src="https://img.shields.io/badge/安装包-APK%20(~116%20KB)-007AFF?style=flat" alt="APK 安装包" />
  </a>
</p>

<p>
  <a href="https://github.com/CodaD276/CustomAppLanguage/releases">
    <img src="https://img.shields.io/github/v/release/CodaD276/CustomAppLanguage?style=flat&color=0A84FF&label=Release" alt="最新版本" />
  </a>
  <img src="https://img.shields.io/badge/开发方式-Vibe%20Coding%20%C2%B7%20AI-AF52DE?style=flat" alt="AI Vibe Coding" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/协议-PolyForm%20非商用%201.0.0-8E8E93?style=flat" alt="PolyForm 非商用协议" />
  </a>
</p>

<p>
  <a href="README.md">English</a> · <b>简体中文</b> ·
  <a href="https://github.com/CodaD276/CustomAppLanguage/releases">下载 APK</a> ·
  <a href="#兼容性">兼容性</a> ·
  <a href="#从源码编译">编译</a>
</p>

</div>

---

> [!NOTE]
> 这是一个通过 **Vibe Coding（AI 辅助编程）** 完成的个人工具项目，采用 [PolyForm Noncommercial License 1.0.0](LICENSE) 开源，仅限非商业用途。

## 解决什么问题？

从 Android 13 开始系统自带了「应用语言」设置，但它只替换应用自己的界面文字资源。很多海外或跨区应用还会直接读取**手机整体的系统语言**——只要系统是中文，某些功能就会被隐藏或关闭。

**独立系统语言**只会在你指定的目标应用进程内伪装系统级语言环境：目标应用看到的系统语言是英语（或你指定的任何语言），而手机其余所有界面与应用依然保持原本的语言。

## 每个应用的两个独立开关

选中任意已安装应用后，可选择手机支持的任意语言，并单独开关两项能力：

| 开关 | 在目标应用进程内的作用 | 常见用法 |
| --- | --- | --- |
| **伪装系统语言环境** | 拦截 `Locale.getDefault()`、`LocaleList`、ICU `ULocale`、`Resources.getSystem()`、`LocaleManager.getSystemLocales()`、`SystemProperties`（`persist.sys.locale`、`ro.product.locale` 等）及 `System.getProperty("user.language" / "user.region")` | 解锁依赖「手机系统语言」才开放的功能 |
| **同步切换应用界面语言** | 修改目标应用自身的 `Resources`、`Configuration` 与 `AssetManager.setConfiguration` 语言栈 | 连带切换应用界面文字；关闭则保留原界面语言，只解锁系统语言功能 |

- 未配置规则的应用在加载阶段立即跳过，零额外开销；永不 Hook `system_server`（`android`）。
- 安装包约 116 KB：纯原生 Android SDK 绘制，无 AndroidX、无第三方库、不申请联网权限。

## 运行要求与兼容性

| 项目 | 要求 |
| --- | --- |
| **系统版本** | Android 10 – 17（API 29 – 37） |
| **Root 环境** | Magisk / KernelSU / APatch，并开启 Zygisk |
| **Hook 框架** | **LSPosed**（或兼容分支），需 Xposed API ≥ 93 且支持 `xposedsharedprefs` |
| **一键重启** | 可选 Root（执行 `am force-stop`）；未授权时会改为跳转到系统「应用信息」页手动停止 |

<a id="兼容性"></a>

| 环境 | 状态 | 说明 |
| --- | --- | --- |
| Android 17 + LSPosed 2.x | ✅ 已实测 | 真机测试可用 |
| 其他 Android 10+ ROM 搭配 LSPosed（类原生 / Pixel / HyperOS / One UI 等） | 🟡 理论兼容 | 仅 Hook 标准 Java 与 AOSP 框架 API，单个方法不存在时会安全跳过 |
| EdXposed / 原版 Xposed | ❌ 不支持 | 缺少 `xposedsharedprefs`，目标进程读不到配置 |
| LSPatch（免 Root） | 🟡 未测试 | 规则同步与自动强行停止可能不可用 |

> [!TIP]
> 如果你在其他设备或系统上测试过，欢迎提 Issue 附上 Android 版本、ROM 和框架版本。

## 安装与使用

1. 前往 [Releases](https://github.com/CodaD276/CustomAppLanguage/releases) 下载最新 APK 并安装。
2. 打开 **LSPosed 管理器 → 模块 → 独立系统语言**，启用模块，并在**作用域**里勾选目标应用（同时保留勾选模块自身，方便主页显示激活状态）。
3. 打开 **独立系统语言**，点击目标应用，选好目标语言（例如 `英语（美国）`）和两个开关后，点 **保存并重启应用**。
4. 想恢复默认时，再次点开该应用并选择 **跟随系统** 即可。

> [!IMPORTANT]
> 修改配置后必须重启目标应用才会生效。另外，语言伪装只负责本机语言信号，无法绕过账号归属地、服务器开关、IP 地区、SIM 卡国家码或时区校验；若目标应用本身缓存过语言或动态下载译文，建议清理一次该应用缓存再试。

<details>
<summary><b>实现原理（展开查看）</b></summary>

1. 在 `handleLoadPackage` 中通过 `XSharedPreferences`（`MODE_WORLD_READABLE` + `xposedsharedprefs`）读取当前包名配置；未命中规则或包名为 `android` 时直接返回。
2. 初始化进程级 `Locale` / `LocaleList` 默认值，并 Hook `Locale`、`LocaleList`、ICU `ULocale` 的读写方法，防止框架或应用重置回真实系统语言。
3. 在 `Resources.getConfiguration()` 中返回包含目标语言的 `Configuration` 克隆副本（不原地篡改内部对象，保证资源变化能被正确感知），同步拦截 `ResourcesImpl`、`ResourcesManager`、`ContextImpl`、`ConfigurationController`、`ActivityThread`、`ContextThemeWrapper` 与 `AssetManager.setConfiguration`，确保加载到正确的语言分包资源。
4. 按需拦截 `LocaleManager`、`android.os.SystemProperties` 与 `java.lang.System` 中的系统语言属性查询。

</details>

<a id="从源码编译"></a>

<details>
<summary><b>从源码编译（无需 Gradle）</b></summary>

准备环境：
- **JDK 17+**（配置 `JAVA_HOME` 或让 `javac` 位于 `PATH`）
- **Android SDK**（已安装 `platforms;android-36` 与 `build-tools;36.0.0`，配置 `ANDROID_HOME` 或 `ANDROID_SDK_ROOT`）
- **Python 3.8+**

```bash
python build.py
# 输出 dist/AppLocaleSpoofer-v<版本号>.apk
```

可选配置（支持环境变量，也可在已忽略的 `local.properties` 中填写 `jdk.dir` / `sdk.dir`）：
- `ANDROID_PLATFORM`（默认 `android-36`）
- `ANDROID_BUILD_TOOLS`（默认使用已安装的最新版本）
- `ALS_KEYSTORE`、`ALS_KEYSTORE_PASS`、`ALS_KEY_ALIAS`、`ALS_KEY_PASS`：用于正式签名；未设置时会在 `build/` 下生成本地调试签名。

`stubs/` 为经典 Xposed API 的仅编译期存根，`build.py` 会用 `dexdump` 检查并确保 `classes.dex` 中没有任何存根类定义。

</details>

<details>
<summary><b>目录结构</b></summary>

```text
app/src/main/
├── AndroidManifest.xml
├── assets/xposed_init                 # 模块入口类声明
├── java/com/local/applocalespoofer/
│   ├── core/                          # 规则读取、SharedPreferences 封装、系统语言目录
│   ├── ui/                            # 设置风格界面与底部语言选择弹窗
│   └── xposed/LocaleSpoofHook.java    # Hook 核心逻辑
└── res/                               # 图标、中英双语字符串、样式
stubs/                                 # 仅编译期 Xposed API 存根
build.py                               # 轻量构建与校验脚本
```

</details>

## 致谢

- [LSPosed](https://github.com/LSPosed/LSPosed) 与经典 Xposed API：提供运行时 Hook 注入与 `xposedsharedprefs` 跨进程配置支持。
- [Apple Human Interface Guidelines](https://developer.apple.com/design/human-interface-guidelines/)：设置界面的分组列表排版与交互参考。
- [PolyForm Project](https://polyformproject.org/)：提供 PolyForm Noncommercial License 1.0.0 非商用开源协议。

## 免责声明与开源协议

- **免责声明**：本项目仅供个人学习与折腾使用，修改应用运行环境可能与其服务条款冲突，使用后果需自行承担。本项目与 Google、Apple 及 LSPosed 开发团队无任何关联。
- **开源协议**：采用 [PolyForm Noncommercial License 1.0.0](LICENSE) 发布——允许个人、学习与研究等非商业用途免费使用，禁止商业使用。

Required Notice: `Copyright (c) 2026 CodaD276`

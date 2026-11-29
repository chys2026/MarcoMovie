<div align="center">
  <h1>Marco Movie · Android 手机 / 平板版</h1>
  <p>原生 Java 实现的 Android 手机 / 平板播放器（最低 API 23，编打 <code>armeabi-v7a</code> + <code>arm64-v8a</code>）。</p>
  <p>本仓库仅保留 Android 手机 / 平板端（<code>android-mobile/</code>）及其构建依赖，其他平台（Android TV、Lite、Flutter、macOS、tvOS、HarmonyOS）已移除。</p>
</div>

> **本产品仅为播放与内容管理工具，不内置、不提供、不托管、不售卖任何影视资源，也不提供影视资源配置地址、账号或会员权益。内容及配置需由用户自行合法获取，并确保拥有相应访问和使用权。**

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `android-mobile/` | Android 手机 / 平板独立工程（源码、资源、测试、依赖清单） |
| `scripts/` | 构建脚本（`build_android_mobile.py` 及其依赖闭包） |
| `shared/` | 跨端公共层（`java/`、`catpaw/`、`script-host/`、`ui-spec/`） |
| `.github/workflows/build-android-mobile.yml` | 云端编译工作流 |

## 云端编译（GitHub Actions）

仓库内置 `.github/workflows/build-android-mobile.yml`，推送或在 Actions 页面手动触发（`workflow_dispatch`）即可在 GitHub 云端自动构建手机 / 平板 APK：

1. 准备 JDK 17、Android SDK（build-tools 35.0.0、NDK 28.2.13676358）与 Python 3.12。
2. 运行 `python -X utf8 scripts/build_android_mobile.py` 编译、对齐、签名并校验 APK。
3. 产物（APK + `.sha256` + `build-validation.json`）作为 artifact `MarcoMovie-android-mobile` 上传，保留 30 天。

> 默认使用本地自动生成的开发签名密钥（口令 `android`），适合自测。若要发布签名，请在仓库 Secrets 配置 `MARCOMOVIE_SIGNING_KEY`、`MARCOMOVIE_KEY_PASSWORD`（及可选 `MARCOMOVIE_EXPECTED_SIGNER_SHA256`），并以 `release=true` 触发工作流。

## 本地构建

需要 Python 3、JDK 17、Android SDK Build Tools（建议 35.0.0）与 NDK 28.2.13676358：

```bash
export MARCOMOVIE_BUILD_TOOLS=/path/to/android-sdk/build-tools/35.0.0
export ANDROID_NDK_HOME=/path/to/android-sdk/ndk/28.2.13676358
python -X utf8 scripts/build_android_mobile.py
```

编译库默认由 `scripts/prepare_android_platform.py` 从 Android 官方地址下载 Android 35 平台包（核对 SHA-1 与 android.jar 的 SHA-256）；也可用 `MARCOMOVIE_ANDROID_JAR` 指定自己的 `android.jar`。依赖来自 `android-mobile/*.json` 清单，每项固定版本与 SHA-256，缓存于 `tools/`。

输出：`dist/MarcoMovie-<version>-android-mobile.apk`（及兼容别名 `MarcoMovie-<version>-mobile.apk`）与对应 `.sha256`；构建记录位于 `android-mobile/build/build-validation.json`。

## 签名

默认在 `android-mobile/private/development.p12` 生成本地开发密钥（开发口令 `android`），不适合作为共享生产密钥。`MARCOMOVIE_SIGNING_KEY` 可指定已有同格式密钥，`MARCOMOVIE_KEY_PASSWORD` 提供其口令。不要把密钥、口令或账号令牌提交到仓库。

## 许可证

见 [LICENSE](LICENSE)、[NOTICE](NOTICE) 与 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
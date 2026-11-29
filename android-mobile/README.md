# Android 手机 / 平板独立工程 (`android-mobile/`)

原生 Java 实现，最低 API 23，仅面向 Android 手机 / 平板（`armeabi-v7a` + `arm64-v8a`）。

- 构建命令：`python -X utf8 scripts/build_android_mobile.py`
- 版本清单：`android-mobile/edition-versions.json`
- 更新通道：`android-mobile`（应用包名保持 `com.pilipala.marcomovie`，通过 `EDITION=mobile` 标识）
- 云端编译：仓库根 `.github/workflows/build-android-mobile.yml`（GitHub Actions）。
- 本地构建与签名说明见根 [README.md](../README.md)。

应用没有默认配置地址或内置内容列表。`src/main/assets` 包含运行库、拼音词典及对应许可，不含影视资源或第三方内容插件载荷。

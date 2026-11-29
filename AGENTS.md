# Marco Movie 仓库开发规范（Android 手机 / 平板单端）

本仓库仅保留 Android 手机 / 平板端（`android-mobile/`）及其构建依赖。其他平台（Android TV、Lite、Flutter、macOS、tvOS、HarmonyOS）已移除。

## 目录边界

- **Android 手机 / 平板端**：仅修改 `android-mobile/`，版本清单位于 `android-mobile/edition-versions.json`，构建脚本为 `scripts/build_android_mobile.py`（编打 `armeabi-v7a` + `arm64-v8a`），测试位于 `android-mobile/tests/`。
- **包名与签名**：保持包名 `com.pilipala.marcomovie`，通过 `AndroidManifest.xml` 中的 `com.pilipala.marcomovie.EDITION=mobile` 标识。
- **公共层**：`shared/`（`java/`、`catpaw/`、`script-host/`、`ui-spec/`）为构建所需公共代码；改动 `shared/java/` 时保持 API 23+ 兼容。

## 构建与验证命令

- 构建手机端：`python -X utf8 scripts/build_android_mobile.py`
- 云端编译：`.github/workflows/build-android-mobile.yml`（GitHub Actions，手动或推送触发）
- 手机端测试：`python -X utf8 android-mobile/tests/run_*.py`

## 依赖与签名安全

- 依赖来自 `android-mobile/*.json` 清单，每项固定版本与 SHA-256，缓存于 `tools/`。
- 不要把密钥、口令或账号令牌提交到仓库。发布签名通过仓库 Secrets 注入。
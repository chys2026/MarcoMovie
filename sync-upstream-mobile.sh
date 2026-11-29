#!/usr/bin/env bash
#
# sync-upstream-mobile.sh — 同步上游【整个】手机安卓版（含 src/），并自动重放本地功能注入。
#
# 与 update-android-data.sh 的区别：
#   - update-android-data.sh 只同步 JSON 数据、绝不碰 src/。
#   - 本脚本同步 android-mobile/ 整棵子树（代码 + 资源 + 数据），
#     然后把"内嵌小窗滑动快进快退"功能重新注入回上游的 MobileInlinePlayer。
#
# 原理（方案4 隔离）：
#   - 功能核心在独立文件 InlineSwipeSeekHelper.java（上游没有此文件 → 全目录同步不会删它）。
#   - MobileInlinePlayer.java 被上游覆盖后，用 patches/mobile-host-injection.patch
#     重新注入那 ~10 行"注入点"。
#   - 若上游也改了 MobileInlinePlayer 导致 patch 上下文漂移，git apply 会失败，
#     脚本会提示你手动补（并列出 4 个注入点位置），而不是静默丢功能。
#
# 用法:
#   bash sync-upstream-mobile.sh                 # 同步 + 重放 + 本地提交（不 push）
#   GITHUB_TOKEN=ghp_... bash sync-upstream-mobile.sh --push
#   bash sync-upstream-mobile.sh --build         # 额外触发云端编译验证
#
set -uo pipefail

UPSTREAM="Pilipala9919/MarcoMovie"
REPO="chys2026/MarcoMovie"
PUSH=0; BUILD=0
for arg in "$@"; do case "$arg" in
  --push)  PUSH=1;;
  --build) BUILD=1;;
esac; done

cd "$(git rev-parse --show-toplevel)"

echo "== 0. 备份当前功能（防误覆盖）=="
cp -f android-mobile/src/main/java/com/pilipala/marcomovie/InlineSwipeSeekHelper.java \
      patches/InlineSwipeSeekHelper.java.bak 2>/dev/null || echo "  (helper 备份跳过)"
echo "  helper 已备份到 patches/InlineSwipeSeekHelper.java.bak"

echo "== 1. 拉取上游 =="
git fetch upstream main || { echo "  拉取失败(网络?)"; exit 1; }

echo "== 2. 全目录覆盖 android-mobile/（helper 因上游无此文件而被保留）=="
git checkout upstream/main -- android-mobile/
[ -f android-mobile/src/main/java/com/pilipala/marcomovie/InlineSwipeSeekHelper.java ] \
  || { echo "  ⚠️ helper 丢失, 从备份恢复:"; cp patches/InlineSwipeSeekHelper.java.bak \
       android-mobile/src/main/java/com/pilipala/marcomovie/InlineSwipeSeekHelper.java; }

echo "== 3. 重放 host 注入点 =="
if git apply --check patches/mobile-host-injection.patch 2>/dev/null; then
  git apply patches/mobile-host-injection.patch
  echo "  ✓ 已自动重放注入点"
else
  echo "  ✗ patch 上下文漂移（上游也改了 MobileInlinePlayer）。请手动补 4 处后重新生成 patch："
  echo "    a) class 声明:  final class MobileInlinePlayer implements InlineSwipeSeekHelper.Host {"
  echo "    b) 字段:        private final InlineSwipeSeekHelper swipeHelper;"
  echo "    c) 构造(加 surfaceView 后): swipeHelper = new InlineSwipeSeekHelper(this); swipeHelper.installVideo(videoArea);"
  echo "       构造(加 playPauseBtn 后): swipeHelper.installBottom(bottomBar);"
  echo "    d) syncPlayPauseVisual 末尾: swipeHelper.sync(prepared, isLive());"
  echo "    e) 包级可见: togglePlayPause() / updateInlineTimeLabels();  + 实现 Host 的 a()/player()/isPrepared()/isClosed()/isLive()/seekBar()/applyUserSeek()"
  echo "  参考: patches/mobile-host-injection.patch 与 patches/InlineSwipeSeekHelper.java.bak"
  echo "  (本次不提交, 请手动完成 host 注入后再跑)"
  exit 2
fi

echo "== 4. 提交 =="
git add -A
git commit -q -m "Sync entire android-mobile from upstream@main; re-apply inline swipe-seek host injection"
echo "  已提交。版本: $(grep -m1 versionName android-mobile/edition-versions.json | tr -d ' ,')"

if [ "$PUSH" = 1 ]; then
  if [ -n "${GITHUB_TOKEN:-}" ]; then
    git push "https://x-access-token:${GITHUB_TOKEN}@github.com/${REPO}.git" main
    echo "  已推送 origin。"
  else
    echo "  GITHUB_TOKEN 未设置, 跳过推送。"
  fi
fi

if [ "$BUILD" = 1 ]; then
  echo "== 5. 触发云端编译验证 =="
  curl -s -X POST -H "Authorization: Bearer ${GITHUB_TOKEN:-}" \
       -H "Accept: application/vnd.github+json" \
       https://api.github.com/repos/${REPO}/actions/workflows/build-android-mobile.yml/dispatches \
       -d '{}' >/dev/null && echo "  已触发 build-android-mobile.yml" || echo "  (需 GITHUB_TOKEN 才能触发)"
fi

echo "== 完成 =="
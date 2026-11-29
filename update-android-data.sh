#!/usr/bin/env bash
#
# update-android-data.sh — 同步上游手机版数据 + 递增版本号，绝不触碰 src/ 代码。
#
# 设计目标（方案4）：把"更新上游数据"与"保留本地功能改动"彻底解耦。
#   - 只拉取 android-mobile/ 下的 JSON 数据/依赖清单（上游更新），绝不覆盖 src/ 里
#     的 .java（包括 InlineSwipeSeekHelper 与 MobileInlinePlayer 的本地功能改动）。
#   - 自动递增 edition-versions.json 的版本号。
#   - 功能代码改动已隔离在 InlineSwipeSeekHelper.java（独立文件），且另存一份
#     patches/inline-swipe.patch 备份，将来即便误覆盖也可 git apply 重放。
#
# 用法:
#   bash update-android-data.sh                 # 同步数据 + 版本号，仅本地（不 push）
#   GITHUB_TOKEN=ghp_... bash update-android-data.sh --push   # 同步并推送 origin
#
set -euo pipefail

REPO="chys2026/MarcoMovie"                       # 上游（你的 fork）
UPSTREAM="Pilipala9919/MarcoMovie"               # 真正的上游
UPSTREAM_BRANCH="${UPSTREAM_BRANCH:-main}"
PUSH="${*:-}"
PUSH="${PUSH/--push/1}"; PUSH="${PUSH/--push/yes}"

cd "$(git rev-parse --show-toplevel)"

# 只同步这些 JSON 数据文件 —— 永远不碰 src/
declare -a DATA_FILES=(
  "android-mobile/decoder-dependencies.json"
  "android-mobile/dependencies.json"
  "android-mobile/media-dependencies.json"
  "android-mobile/torrent-dependencies.json"
  "android-mobile/edition-versions.json"
)

echo "== 1. 拉取上游 JSON 数据（仅数据，不含 src/） =="
for f in "${DATA_FILES[@]}"; do
  base="$(basename "$f")"
  tmp="$(mktemp)"
  if curl -fsS --max-time 30 \
      "https://raw.githubusercontent.com/${UPSTREAM}/${UPSTREAM_BRANCH}/${f}" -o "$tmp"; then
    # 仅当内容有差异才覆盖
    if diff -q "$tmp" "$f" >/dev/null 2>&1; then
      echo "  未变: $base"
      rm -f "$tmp"; continue
    fi
    cp "$tmp" "$f"
    echo "  已更新: $base"
  else
    echo "  跳过(下载失败): $base"
  fi
  rm -f "$tmp"
done

echo "== 2. 递增 edition-versions.json 版本号 =="
python3 - <<'PY'
import json, re
p = "android-mobile/edition-versions.json"
d = json.load(open(p))
m = d["android-mobile"]
vn = m.get("versionName", "0.0.0")
a, b, c = vn.split(".")
# patch 位 +1
m["versionName"] = f"{a}.{b}.{int(c)+1}"
# versionCode：保持与 versionName 同步递增（原 0.7.7=107）
m["versionCode"] = int(a)*100 + int(b)*10 + (int(c)+1)
json.dump(d, open(p, "w"), indent=2)
print(f"  版本 {vn} -> {m['versionName']} (versionCode {m['versionCode']})")
PY

echo "== 3. 功能完整性自检（src/ 未被本次脚本触碰） =="
git status --porcelain android-mobile/src >/dev/null
if git status --porcelain -- android-mobile/src | grep -q .; then
  echo "  ⚠️  src/ 有未提交改动（非本脚本造成，属你之前的功能改动，保留）"
else
  echo "  正常：src/ 由你的功能改动负责，本脚本未改动数据外的代码"
fi

git add android-mobile/*.json
git commit -q -m "chore: sync android-mobile data from ${UPSTREAM}@${UPSTREAM_BRANCH} & bump version"
echo "   已提交数据同步。"

# 可选：推送到 origin
case "$PUSH" in
  1|yes|true)
    if [ -n "${GITHUB_TOKEN:-}" ]; then
      git push "https://x-access-token:${GITHUB_TOKEN}@github.com/${REPO}.git" main
      echo "   已推送到 origin（${REPO}）。"
    else
      echo "   GITHUB_TOKEN 未设置，跳过推送（数据已本地提交）。"
    fi
    ;;
  *)
    echo "   未加 --push：仅本地提交，未推送。"
    ;;
esac

echo "== 完成 =="
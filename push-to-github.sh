#!/bin/bash
set -euo pipefail

# =============================================================================
# MarcoMovie 一键推送脚本
# 作用：将本地修改提交并推送到 GitHub 仓库，触发 GitHub Actions 云编译
# 用法：./push-to-github.sh [仓库URL] [提交信息]
# 示例：./push-to-github.sh https://github.com/你的用户名/MarcoMovie.git "feat: update"
# =============================================================================

REPO_URL="${1:-}"
COMMIT_MSG="${2:-chore: auto sync via minis-push}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

cd "$REPO_ROOT"

echo "=== MarcoMovie 一键推送 ==="
echo "仓库根目录: $REPO_ROOT"

# 1. 检查是否为 git 仓库
if [ ! -d .git ]; then
    echo "[!] 当前目录不是 git 仓库，请先运行 git init 或确认在 MarcoMovie 仓库内"
    exit 1
fi

# 2. 检查工作区状态
echo ""
echo "[1/6] 检查工作区状态..."
git status --porcelain
if [ -z "$(git status --porcelain)" ]; then
    echo "    工作区干净，无需提交。"
else
    echo "    发现未提交的更改。"
fi

# 3. 检查 remote
echo ""
echo "[2/6] 检查远程仓库..."
EXISTING_REMOTE=$(git remote get-url origin 2>/dev/null || true)

if [ -z "$EXISTING_REMOTE" ]; then
    if [ -z "$REPO_URL" ]; then
        echo "    [!] 未检测到 origin remote，且未提供仓库 URL。"
        echo "    请提供 GitHub 仓库地址，例如："
        echo "        https://github.com/你的用户名/MarcoMovie.git"
        read -rp "请输入仓库 URL: " REPO_URL
    fi
    if [ -z "$REPO_URL" ]; then
        echo "    [!] 未提供仓库 URL，终止。"
        exit 1
    fi
    git remote add origin "$REPO_URL"
    echo "    已添加 remote origin: $REPO_URL"
else
    echo "    当前 origin: $EXISTING_REMOTE"
fi

# 4. 检查 .gitignore 是否排除敏感文件
echo ""
echo "[3/6] 检查敏感文件排除..."
SENSITIVE_FILES=("local.properties" "keys/" "*.p12" "*.key" "*.hex" "*.b64" ".env")
IGNORE_FILE=".gitignore"
HAS_GITIGNORE=0
if [ -f "$IGNORE_FILE" ]; then
    HAS_GITIGNORE=1
    for pat in "${SENSITIVE_FILES[@]}"; do
        if grep -qF "$pat" "$IGNORE_FILE" 2>/dev/null; then
            echo "    [OK] .gitignore 已排除: $pat"
        else
            echo "    [WARN] .gitignore 未排除: $pat （建议手动添加）"
        fi
    done
else
    echo "    [WARN] 未找到 .gitignore，敏感文件可能被误提交！"
fi

# 5. 添加并提交
echo ""
echo "[4/6] 暂存并提交更改..."
git add -A

if [ -z "$(git status --porcelain)" ]; then
    echo "    无变更需要提交，跳过 commit。"
else
    git commit -m "$COMMIT_MSG"
    echo "    已提交: $COMMIT_MSG"
fi

# 6. 推送到 main
echo ""
echo "[5/6] 推送到 main 分支..."
git branch -M main 2>/dev/null || true
git push -u origin main

echo ""
echo "[6/6] 完成！"
echo ""
echo "GitHub Actions 云编译将自动触发（针对 main 分支 push）。"
echo "查看编译进度：https://github.com$(git remote get-url origin | sed 's|https://||;s|git$||')/actions"
echo ""
echo "若需手动触发正式签名构建（release=true），请在 GitHub Actions 页面勾选"
echo "'Mark build as release' 后运行 workflow_dispatch。"
echo ""
echo "提交信息: $COMMIT_MSG"

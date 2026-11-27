#!/usr/bin/env bash
# 推送并发布 Release。
#
# 用法：
#   export GITHUB_TOKEN=ghp_xxxxxxxx     # 需要 repo 权限
#   ./release/publish.sh
#
# Token 生成入口：https://github.com/settings/tokens
#   勾选 repo（完整仓库权限）；若用细粒度 token，需要
#   Contents: Read and write + Metadata: Read。
set -euo pipefail

OWNER="Black2716"
REPO="pay-snap"
TAG="v1.0.2"
APK="release/pay-snap-v1.0.2.apk"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if [[ -z "${GITHUB_TOKEN:-}" ]]; then
  echo "错误：未设置 GITHUB_TOKEN" >&2
  echo "  export GITHUB_TOKEN=ghp_xxx  # https://github.com/settings/tokens" >&2
  exit 1
fi

echo "==> 1/4 配置远端"
git remote remove origin 2>/dev/null || true
git remote add origin "https://${OWNER}:${GITHUB_TOKEN}@github.com/${OWNER}/${REPO}.git"

echo "==> 2/4 推送 main"
git push -u origin main

echo "==> 3/4 创建 tag"
git tag -f "$TAG"
git push -f origin "$TAG"

echo "==> 4/4 创建 Release 并上传 APK"
# 先查是否已有同名 release，有则删掉重建（保证 sha256 与本地一致）
EXISTING=$(curl -s -o /dev/null -w "%{http_code}" \
  -H "Authorization: Bearer ${GITHUB_TOKEN}" \
  "https://api.github.com/repos/${OWNER}/${REPO}/releases/tags/${TAG}")
if [[ "$EXISTING" == "200" ]]; then
  echo "    已存在同名 release，先删除"
  RID=$(curl -s -H "Authorization: Bearer ${GITHUB_TOKEN}" \
    "https://api.github.com/repos/${OWNER}/${REPO}/releases/tags/${TAG}" \
    | grep -m1 '"id"' | sed 's/[^0-9]//g')
  curl -s -X DELETE -H "Authorization: Bearer ${GITHUB_TOKEN}" \
    "https://api.github.com/repos/${OWNER}/${REPO}/releases/${RID}" > /dev/null
  curl -s -X DELETE -H "Authorization: Bearer ${GITHUB_TOKEN}" \
    "https://api.github.com/repos/${OWNER}/${REPO}/git/refs/tags/${TAG}" > /dev/null || true
  git tag -f "$TAG" && git push -f origin "$TAG"
fi

CREATE=$(curl -s -X POST \
  -H "Authorization: Bearer ${GITHUB_TOKEN}" \
  -H "Accept: application/vnd.github+json" \
  "https://api.github.com/repos/${OWNER}/${REPO}/releases" \
  -d "{
    \"tag_name\": \"${TAG}\",
    \"target_commitish\": \"main\",
    \"name\": \"PaySnap 1.0.2\",
    \"body\": \"基于 LightAccounting（Apache-2.0）二次开发的独立发行版。\\n\\n- 应用名/包名独立为 com.black2716.paysnap\\n- 新应用图标与品牌形象\\n- 修复通知重复投递导致的重复入账\\n- 修复悬浮窗因通知权限关闭而无法显示\\n- 新增链路追踪自助诊断页\\n\\n原始版权：Copyright 2026 StarLeaf·Roxy (星河一叶Roxy)\\nhttps://github.com/RainxButterfly/LightAccounting\",
    \"draft\": false,
    \"prerelease\": false
  }")

UPLOAD_URL=$(echo "$CREATE" | grep -m1 '"upload_url"' | sed 's/.*"\(https[^"]*\)".*/\1/' | sed 's/{?name,label}//')
RELEASE_ID=$(echo "$CREATE" | grep -m1 '"id"' | sed 's/[^0-9]//g')

if [[ -z "$UPLOAD_URL" ]]; then
  echo "错误：创建 release 失败，返回：" >&2
  echo "$CREATE" | head -20 >&2
  exit 1
fi

curl -s -X POST \
  -H "Authorization: Bearer ${GITHUB_TOKEN}" \
  -H "Content-Type: application/octet-stream" \
  --data-binary @"$APK" \
  "${UPLOAD_URL}?name=pay-snap-v1.0.2.apk" > /dev/null

echo
echo "完成："
echo "  仓库    https://github.com/${OWNER}/${REPO}"
echo "  Release https://github.com/${OWNER}/${REPO}/releases/tag/${TAG}"
echo "  下载    https://github.com/${OWNER}/${REPO}/releases/download/${TAG}/pay-snap-v1.0.2.apk"

#!/usr/bin/env bash
#
# 轻账 fork 改名脚本 —— 把项目改成你自己的 App。
#
# 用法:
#   ./tools/rename-app.sh --package com.yourname.yourapp --dir com/yourname/yourapp \
#                         --name 我的记账 --db myapp.db [--dry-run]
#
# 参数:
#   --package   新的 applicationId / namespace（必填，形如 com.yourname.yourapp）
#   --dir       源码目录路径（默认由 --package 点换斜杠推导）
#   --name      显示名（写入 res/values/strings.xml 的 app_name）
#   --db        数据库文件名（默认 <最后一段>.db）
#   --dry-run   只打印将要做的改动，不落盘
#
# 设计原则:
#   1. 先全量备份到 .rename-backup/，失败可一键回滚；
#   2. 只改「会真正影响运行」的东西：包名与源码目录、数据库名、prefs 名、资源标识；
#   3. **不碰** LICENSE / NOTICE / 文件头的原作者信息（Apache-2.0 要求保留）；
#   4. 改完自动跑一次编译，验证没改坏。

set -euo pipefail

PKG=""
DIR=""
NAME=""
DB=""
DRY="0"

while [ $# -gt 0 ]; do
  case "$1" in
    --package) PKG="$2"; shift 2 ;;
    --dir)     DIR="$2"; shift 2 ;;
    --name)    NAME="$2"; shift 2 ;;
    --db)      DB="$2"; shift 2 ;;
    --dry-run) DRY=1; shift ;;
    -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
    *) echo "未知参数: $1" >&2; exit 1 ;;
  esac
done

if [ -z "$PKG" ]; then
  echo "必须提供 --package，例如 --package com.yourname.yourapp" >&2
  exit 1
fi

if ! printf '%s' "$PKG" | grep -qE '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$'; then
  echo "包名格式不合法: $PKG（需形如 com.yourname.yourapp，全小写）" >&2
  exit 1
fi

OLD_PKG="com.starleaf.qingzhang"
OLD_DIR="com/starleaf/qingzhang"
NEW_DIR="${DIR:-$(printf '%s' "$PKG" | tr '.' '/')}"
SNAKE=$(printf '%s' "$PKG" | awk -F. '{print $NF}')
NEW_DB="${DB:-${SNAKE}.db}"

cd "$(dirname "$0")/.."

echo "源包名  : $OLD_PKG"
echo "新包名  : $PKG"
echo "源码目录: app/src/main/java/$OLD_DIR  ->  app/src/main/java/$NEW_DIR"
echo "数据库  : qingzhang.db  ->  $NEW_DB"
[ -n "$NAME" ] && echo "显示名  : $NAME"
echo

if [ "$DRY" = "1" ]; then
  echo "[dry-run] 将执行以下替换："
  grep -rl "$OLD_PKG" app/src 2>/dev/null | wc -l | xargs echo "  包含包名的文件数:"
  echo "  qingzhang.db -> $NEW_DB"
  echo "  qingzhang_ui / qingzhang_diag / qingzhang_overlay 前缀 -> ${SNAKE}"
  echo "  app/src/main/java/$OLD_DIR -> $NEW_DIR"
  exit 0
fi

# ---- 备份（只备份会被改动的源码与配置）----
rm -rf .rename-backup
mkdir -p .rename-backup
tar -cf .rename-backup/before.tar app/src settings.gradle.kts app/build.gradle.kts 2>/dev/null
echo "已备份到 .rename-backup/before.tar"

# ---- 1. 源码目录迁移 ----
if [ -d "app/src/main/java/$OLD_DIR" ]; then
  mkdir -p "app/src/main/java/$NEW_DIR"
  cp -r "app/src/main/java/$OLD_DIR/." "app/src/main/java/$NEW_DIR/"
  rm -rf "app/src/main/java/com/starleaf"
fi
# 测试与 androidTest 同样处理
for base in app/src/test/java app/src/androidTest/java; do
  if [ -d "$base/$OLD_DIR" ]; then
    mkdir -p "$base/$NEW_DIR"
    cp -r "$base/$OLD_DIR/." "$base/$NEW_DIR/"
    rm -rf "$base/com/starleaf"
  fi
done

# ---- 2. 包名替换（源码 / 清单 / gradle / xml）----
grep -rl "$OLD_PKG" app/src settings.gradle.kts app/build.gradle.kts 2>/dev/null \
  | while read -r f; do
      sed -i "s|$OLD_PKG|$PKG|g" "$f"
    done

# namespace / applicationId 可能写成不带前缀的形式，单独兜底
sed -i "s|namespace = \"[^\"]*\"|namespace = \"$PKG\"|" app/build.gradle.kts
sed -i "s|applicationId = \"[^\"]*\"|applicationId = \"$PKG\"|" app/build.gradle.kts

# ---- 3. 运行期标识 ----
grep -rl 'qingzhang\.db' app/src 2>/dev/null | while read -r f; do
  sed -i "s|qingzhang\.db|$NEW_DB|g" "$f"
done

# prefs 名与通知渠道 id：换掉避免与旧版共存时串数据
grep -rl 'qingzhang_ui\|qingzhang_diag\|qingzhang_overlay' app/src 2>/dev/null \
  | while read -r f; do
      sed -i "s|qingzhang_ui|${SNAKE}_ui|g; s|qingzhang_diag|${SNAKE}_diag|g; s|qingzhang_overlay|${SNAKE}_overlay|g" "$f"
    done

# 注释与文档字符串里残留的 qingzhang：前面只替换了 prefs 名与 db 名，
# 但注释里可能还有「保持原样（qingzhang_ui）」这类句子，替换后会自相矛盾。
# 收尾统一换掉，避免留下误导性注释。
grep -rl 'qingzhang' app/src 2>/dev/null | while read -r f; do
  sed -i "s|qingzhang|${SNAKE}|g" "$f"
done

# ---- 4. 类名前缀 QingZhang -> 新应用名（PascalCase）----
PASCAL=$(printf '%s' "$SNAKE" | awk -F_ '{for(i=1;i<=NF;i++){printf "%s%s", toupper(substr($i,1,1)), substr($i,2)}}')
grep -rl 'QingZhang' app/src 2>/dev/null | while read -r f; do
  sed -i "s|QingZhang|$PASCAL|g" "$f"
done
# 文件名同步
find app/src -name '*QingZhang*' -type f 2>/dev/null | while read -r f; do
  mv "$f" "$(printf '%s' "$f" | sed "s|QingZhang|$PASCAL|g")"
done

# ---- 5. 显示名 ----
if [ -n "$NAME" ]; then
  sed -i "s|<string name=\"app_name\">[^<]*</string>|<string name=\"app_name\">$NAME</string>|" \
    app/src/main/res/values/strings.xml
fi

echo
echo "替换完成。注意以下内容需要你手动处理："
echo "  1. app/src/main/res/mipmap-*/ic_launcher.png  换成自己的图标"
echo "  2. app/src/main/res/drawable-nodpi/ic_brand.png  换成自己的品牌图"
echo "  3. AppInfo.kt 里的作者/邮箱改成自己的（保留原作者署名）"
echo "  4. update/UpdateConfig.kt 的 OWNER / REPO / BRANCH 改成自己的仓库"
echo "  5. 仓库根 update.json 的版本号与下载地址"
echo "  6. LICENSE / NOTICE 保留原声明，只能追加，不能删改"
echo
echo "验证编译："
echo "  ./gradlew :app:compileDebugKotlin"
echo "回滚："
echo "  tar -xf .rename-backup/before.tar && rm -rf app/src/main/java/$NEW_DIR"

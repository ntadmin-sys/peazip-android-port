#!/bin/bash
# 从 PeaZip 官方源码提取图标资源 -> Android res（多密度 PNG）
# 来源：
#   res/share/themes/main.theme.7z  (main 主题 16px 操作图标 / 96px 文件类型图标)
#   res/share/icons/peazip*.png     (256px 官方格式图标与应用 logo)
set -e

SRC="${1:?peazip-sources dir required}"
THEME="${2:?main theme extracted dir required}"
RES="${3:?android res dir required}"

DENS=(mdpi hdpi xhdpi xxhdpi xxxhdpi)
SIZES=(24 36 48 72 96)

mkdir -p "$RES"/drawable-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}

# 16px 主题图标 -> 多密度（放大，Lanczos）
gen16() {
  local src="$1" name="$2"
  for i in 0 1 2 3 4; do
    convert "$src" -filter Lanczos -resize "${SIZES[$i]}x${SIZES[$i]}" \
      -unsharp 0x0.6+0.4+0.02 -strip "$RES/drawable-${DENS[$i]}/$name.png"
  done
}

# 96/256px 图标 -> 多密度（缩小）
genbig() {
  local src="$1" name="$2"
  for i in 0 1 2 3 4; do
    convert "$src" -background none -filter Lanczos -resize "${SIZES[$i]}x${SIZES[$i]}" \
      -strip "$RES/drawable-${DENS[$i]}/$name.png"
  done
}

# ---- 操作图标（主题 16px）
gen16 "$THEME/16/16-navigation-back.png"        ic_back
gen16 "$THEME/16/16-navigation-refresh.png"     ic_refresh
gen16 "$THEME/16/16-archive-add.png"            ic_add
gen16 "$THEME/16/16-folder.png"                 ic_newfolder
gen16 "$THEME/16/16-archive-extract.png"        ic_extract
gen16 "$THEME/16/16-archive-extract-tonew.png"  ic_extract_new
gen16 "$THEME/16/16-test.png"                   ic_test
gen16 "$THEME/16/16-delete.png"                 ic_delete
gen16 "$THEME/16/16-options.png"                ic_settings
gen16 "$THEME/16/16-listf.png"                  ic_sort
gen16 "$THEME/16/16-keyfile.png"                ic_lock

# ---- 文件类型图标
genbig "$SRC/res/share/icons/peazip_archive.png"  ic_archive
genbig "$SRC/res/share/icons/peazip_package.png"  ic_type_other
genbig "$SRC/res/share/icons/peazip_7z.png"       ic_type_7z
genbig "$SRC/res/share/icons/peazip_zip.png"      ic_type_zip
genbig "$SRC/res/share/icons/peazip_rar.png"      ic_type_rar
genbig "$THEME/96/96-folder.png"                  ic_folder

# ---- 通用文件图标：基于 PeaZip 的 96-file-library 页面轮廓（去掉齿轮、补文档横线）
TMP=$(mktemp -d)
convert "$THEME/96/96-file-library.png" -filter Lanczos -resize 384x384 "$TMP/page.png"
convert "$TMP/page.png" -fill white -draw "rectangle 95,92 285,300" \
  -fill "#9aa0a6" \
  -draw "roundrectangle 120,140 268,154 7,7" \
  -draw "roundrectangle 120,180 268,194 7,7" \
  -draw "roundrectangle 120,220 215,234 7,7" "$TMP/page2.png"
for i in 0 1 2 3 4; do
  convert "$TMP/page2.png" -filter Lanczos -resize "${SIZES[$i]}x${SIZES[$i]}" -strip \
    "$RES/drawable-${DENS[$i]}/ic_file.png"
done
rm -rf "$TMP"

# ---- 启动图标（PeaZip 官方 logo）
LOGO="$SRC/res/share/icons/peazip.png"
mk_launcher() {
  local dir="$1" size="$2"
  mkdir -p "$RES/$dir"
  convert "$LOGO" -filter Lanczos -resize "${size}x${size}" -strip "$RES/$dir/ic_launcher.png"
  convert "$LOGO" -filter Lanczos -resize "${size}x${size}" -strip "$RES/$dir/ic_launcher_round.png"
}
mk_launcher mipmap-mdpi 48
mk_launcher mipmap-hdpi 72
mk_launcher mipmap-xhdpi 96
mk_launcher mipmap-xxhdpi 144
mk_launcher mipmap-xxxhdpi 192

echo "icons generated into $RES"

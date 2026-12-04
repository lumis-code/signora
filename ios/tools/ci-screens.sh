#!/bin/bash
# Скриншоты экранов в CI (macOS): запускает приложение в режиме просмотра (-uiPreview, данные только в памяти)
# на нескольких iPhone, в светлой и тёмной теме, на двух языках. Картинки печатаются в лог (base64 JPEG),
# чтобы их можно было посмотреть без скачивания артефактов. Использование: ci-screens.sh path/to/Signify.app
set -u
APP="$1"
BUNDLE=com.signora.app

udid_of() {
  xcrun simctl list devices available -j | python3 -c "
import json,sys
want=sys.argv[1]
d=json.load(sys.stdin)['devices']
print(next((x['udid'] for k,v in d.items() if 'iOS' in k for x in v if x['name']==want), ''))" "$1"
}

shot() { # device-udid name args...
  local udid=$1 name=$2; shift 2
  xcrun simctl terminate "$udid" $BUNDLE >/dev/null 2>&1
  xcrun simctl launch "$udid" $BUNDLE -uiPreview YES "$@" >/dev/null || { echo "launch failed: $name"; return; }
  sleep 4
  xcrun simctl io "$udid" screenshot --type=png "/tmp/$name.png" >/dev/null 2>&1
  sips -s format jpeg -s formatOptions 55 --resampleWidth 360 "/tmp/$name.png" --out "/tmp/$name.jpg" >/dev/null
  echo "=====SHOT $name"
  base64 -i "/tmp/$name.jpg" | tr -d '\n'
  echo
  echo "=====END $name"
}

run_device() { # device-name prefix routes...
  local dev=$1 prefix=$2; shift 2
  local udid; udid=$(udid_of "$dev")
  if [ -z "$udid" ]; then echo "no simulator: $dev"; return; fi
  xcrun simctl boot "$udid" 2>/dev/null; xcrun simctl bootstatus "$udid" -b >/dev/null
  xcrun simctl install "$udid" "$APP"
  for spec in "$@"; do
    IFS=, read -r route theme locale <<<"$spec"
    shot "$udid" "${prefix}-${route//[^a-z0-9]/_}-$theme-$locale" -route "$route" -theme "$theme" -locale "$locale" -seedLevels 3
  done
  xcrun simctl shutdown "$udid"
}

run_device "iPhone 16 Pro" p16 \
  home,light,ru course,light,ru level,light,ru lesson:alphabet-04,light,ru shop,light,ru achievements,light,ru progress,light,ru settings,light,ru chapter,light,ru demo,light,ru \
  home,dark,ru course,dark,ru lesson:alphabet-04,dark,ru shop,dark,ru achievements,dark,ru progress,dark,en settings,dark,en home,light,en
run_device "iPhone SE (3rd generation)" se home,light,ru lesson:alphabet-04,light,ru shop,dark,ru
run_device "iPhone 16 Pro Max" max home,light,ru course,dark,ru
exit 0

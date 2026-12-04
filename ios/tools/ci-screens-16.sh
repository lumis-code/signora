#!/bin/bash
# Несколько скриншотов на симуляторе iOS 16 (проверка минимальной версии). Использование: ci-screens-16.sh UDID path/to/Signify.app
set -u
UDID=$1; APP=$2; BUNDLE=com.signora.app
xcrun simctl boot "$UDID" 2>/dev/null; xcrun simctl bootstatus "$UDID" -b >/dev/null
xcrun simctl install "$UDID" "$APP"
for spec in home,light,ru lesson:alphabet-04,light,ru shop,dark,ru progress,light,en; do
  IFS=, read -r route theme locale <<<"$spec"
  name="ios16-${route//[^a-z0-9]/_}-$theme-$locale"
  xcrun simctl terminate "$UDID" $BUNDLE >/dev/null 2>&1
  xcrun simctl launch "$UDID" $BUNDLE -uiPreview YES -route "$route" -theme "$theme" -locale "$locale" -seedLevels 3 >/dev/null || { echo "launch failed: $name"; continue; }
  sleep 5
  xcrun simctl io "$UDID" screenshot --type=png "/tmp/$name.png" >/dev/null 2>&1
  sips -s format jpeg -s formatOptions 55 --resampleWidth 360 "/tmp/$name.png" --out "/tmp/$name.jpg" >/dev/null
  echo "=====SHOT $name"; base64 -i "/tmp/$name.jpg" | tr -d '\n'; echo; echo "=====END $name"
done

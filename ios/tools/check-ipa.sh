#!/usr/bin/env bash
# Проверка собранного приложения для iPhone (arm64), чтобы падала сборка, а не телефон.
#   bash ios/tools/check-ipa.sh Payload/Signify.app [минимальная iOS, по умолчанию 16.2] [корень рантайма iOS 16, необязательно]
# 1. minos (LC_BUILD_VERSION / LC_VERSION_MIN_IPHONEOS) у каждого Mach-O не выше минимума.
# 2. Жёсткие ссылки (LC_LOAD_DYLIB) только на системные библиотеки, которые есть в iOS 16;
#    каждая @rpath-ссылка находит файл в Frameworks/.
# 3. У каждого .framework в Frameworks/ есть Info.plist с CFBundleExecutable, и этот файл на месте.
set -uo pipefail
APP="${1:?путь к Signify.app}"
MIN="${2:-16.2}"
RUNTIME_ROOT="${3:-}"
# Системные библиотеки, которых нет в iOS 16 (появились в iOS 17 и позже).
NEW_IN_17="SwiftData Observation TipKit Symbols Cinematic SensitiveContentAnalysis JournalingSuggestions Translation TranslationUIProvider AccessorySetupKit LockedCameraCapture FoundationModels ImagePlayground DeveloperToolsSupport"
fail=0
err() { echo "::error::$*"; fail=1; }
ver_gt() { [ "$(printf '%s\n%s\n' "$1" "$2" | sort -V | tail -1)" = "$1" ] && [ "$1" != "$2" ]; }

# Все Mach-O внутри приложения.
machos=()
while IFS= read -r f; do
  if file -b "$f" | grep -q "Mach-O"; then machos+=("$f"); fi
done < <(find "$APP" -type f \( -perm -u+x -o -name "*.dylib" \) ! -name "*.sh")

echo "== Mach-O в приложении: ${#machos[@]}"
for f in "${machos[@]}"; do
  rel="${f#$APP/}"
  archs="$(lipo -archs "$f" 2>/dev/null)"
  arch=arm64; [[ " $archs " == *" arm64 "* ]] || arch="${archs%% *}"
  lc="$(otool -arch "$arch" -l "$f")"
  minos="$(echo "$lc" | awk '/cmd LC_BUILD_VERSION/{b=1} b&&/minos/{print $2; exit}')"
  [ -n "$minos" ] || minos="$(echo "$lc" | awk '/cmd LC_VERSION_MIN_IPHONEOS/{b=1} b&&/version/{print $2; exit}')"
  plat="$(echo "$lc" | awk '/cmd LC_BUILD_VERSION/{b=1} b&&/platform/{print $2; exit}')"
  uuid="$(echo "$lc" | awk '/cmd LC_UUID/{b=1} b&&/uuid/{print $2; exit}')"
  echo "-- $rel  archs=[$archs] platform=${plat:-?} minos=${minos:-?} uuid=$uuid"
  if [ -z "$minos" ]; then err "$rel: не найден minos"
  elif ver_gt "$minos" "$MIN"; then err "$rel: minos $minos выше $MIN — на iOS $MIN не запустится"; fi
  [[ " $archs " == *" arm64 "* ]] || err "$rel: нет arm64 (только $archs)"
  [ "${plat:-2}" = "2" ] || [ "${plat}" = "IOS" ] || err "$rel: платформа $plat, а нужна iOS (2) — сборка не для устройства"

  # Жёсткие ссылки на библиотеки.
  while IFS= read -r dep; do
    [ -n "$dep" ] || continue
    case "$dep" in
      /System/Library/Frameworks/*|/System/Library/PrivateFrameworks/*)
        fw="$(basename "${dep%%.framework/*}")"
        for bad in $NEW_IN_17; do [ "$fw" = "$bad" ] && err "$rel: жёстко подключён $fw (нет в iOS 16): $dep"; done
        if [ -n "$RUNTIME_ROOT" ] && [ ! -e "$RUNTIME_ROOT${dep%/*}" ]; then err "$rel: $dep нет в рантайме iOS 16 ($RUNTIME_ROOT)"; fi ;;
      @rpath/*|@executable_path/*|@loader_path/*)
        sub="${dep#*/}"
        if [ ! -e "$APP/Frameworks/$sub" ] && [ ! -e "$APP/$sub" ]; then err "$rel: ссылка $dep, а в Frameworks/ такого файла нет"; fi ;;
    esac
  done < <(echo "$lc" | awk '/cmd LC_LOAD_DYLIB$/{b=1;next} b&&/name /{print $2; b=0}')
  weak="$(echo "$lc" | awk '/cmd LC_LOAD_WEAK_DYLIB$/{b=1;next} b&&/name /{print $2; b=0}' | tr '\n' ' ')"
  [ -z "$weak" ] || echo "   слабые (необязательные) ссылки: $weak"
done

echo "== Frameworks/"
if [ -d "$APP/Frameworks" ]; then
  for fw in "$APP"/Frameworks/*.framework; do
    [ -e "$fw" ] || continue
    name="$(basename "$fw")"
    if [ ! -f "$fw/Info.plist" ]; then err "$name: нет Info.plist — подпись не пройдёт, iOS убьёт приложение"; continue; fi
    exe="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleExecutable' "$fw/Info.plist" 2>/dev/null)"
    if [ -z "$exe" ]; then err "$name: в Info.plist нет CFBundleExecutable"
    elif [ ! -f "$fw/$exe" ]; then err "$name: CFBundleExecutable=$exe, а файла нет"
    else echo "-- $name: Info.plist ок, CFBundleExecutable=$exe"; fi
  done
  ls -1 "$APP/Frameworks"
else
  echo "Frameworks/ нет (все библиотеки статические)"
fi

if [ "$fail" = 0 ]; then echo "ПРОВЕРКА IPA: ок (minos ≤ $MIN, нет библиотек из iOS 17+, фреймворки с Info.plist)"; fi
exit "$fail"

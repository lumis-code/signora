#!/bin/bash
# Скриншоты экранов в CI (macOS): запускает приложение в режиме просмотра (-uiPreview, данные только в памяти)
# на iPhone всех классов ширины и с крупным шрифтом. Картинки печатаются в лог (base64 JPEG),
# чтобы их можно было посмотреть без скачивания артефактов. Перед каждой картинкой — строка
# «Устройство · экран · тема · язык».
#
# Использование: ci-screens.sh path/to/Signify.app [basic|full]
#   full (по умолчанию, ~16 мин, 118 снимков): все экраны на каждом устройстве и 3 снимка с «Уменьшить движение»;
#   basic (~8 мин, 62 снимка): все экраны и задания на iPhone 16 Pro, на остальных размерах — главные экраны.
set -u
APP="$1"
MODE="${2:-full}"
BUNDLE=com.signora.app
# Крупный шрифт: Dynamic Type accessibility2 (AX2).
AX2_CATEGORY=UICTContentSizeCategoryAccessibilityL
AX2_SIMCTL=accessibility-large

# Экраны приложения (маршруты -route, см. AppEnvironment.fromLaunchArguments).
SCREENS="home course chapter level shop achievements progress settings result"
# Урок: каждый тип задания, который собирают уровни глав букв и слов, и панель ошибки.
LESSON="exercise:letter_intro exercise:recognize exercise:choose_sign exercise:practice exercise:match_pairs
exercise:true_false exercise:quick_round exercise:word_intro feedback:recognize"
ALL="$SCREENS $LESSON demo"
# Онбординг (А5): приветствие, вопрос теста уровня и план — на SE с крупным шрифтом и Pro Max (6 снимков, ~45 с).
ONB="onboarding:welcome onboarding:placement_question onboarding:plan"
# Подсказка поверх камеры (Н6, без настоящей камеры): две строки «попытка не потрачена» и одна строка —
# на SE с крупным шрифтом и Pro Max в обоих режимах (4 снимка, ~30 с).
HINT="camerahint:not_counted camerahint:light"

udid_of() {
  xcrun simctl list devices available -j | python3 -c "
import json,sys
want=sys.argv[1]
d=json.load(sys.stdin)['devices']
print(next((x['udid'] for k,v in d.items() if 'iOS' in k for x in v if x['name']==want), ''))" "$1"
}

shot() { # udid label name args...
  local udid=$1 label=$2 name=$3; shift 3
  xcrun simctl terminate "$udid" $BUNDLE >/dev/null 2>&1
  xcrun simctl launch "$udid" $BUNDLE -uiPreview YES "$@" >/dev/null || { echo "launch failed: $label"; return; }
  sleep 4
  xcrun simctl io "$udid" screenshot --type=png "/tmp/$name.png" >/dev/null 2>&1
  sips -s format jpeg -s formatOptions 55 --resampleWidth 360 "/tmp/$name.png" --out "/tmp/$name.jpg" >/dev/null
  echo "$label"
  echo "=====SHOT $name"
  base64 -i "/tmp/$name.jpg" | tr -d '\n'
  echo
  echo "=====END $name"
}

# Список: маршрут или маршрут,тема,язык[,reduce] (по умолчанию light,ru). Крупный шрифт: FONT=ax2.
# reduce — «Уменьшить движение» (-reduceMotion YES): без пружин, конфетти, блика и плавания.
run_specs() { # udid device-name prefix specs...
  local udid=$1 dev=$2 prefix=$3; shift 3
  local spec route theme locale motion extra font_label motion_label name
  for spec in "$@"; do
    IFS=, read -r route theme locale motion <<<"$spec"
    theme=${theme:-light}; locale=${locale:-ru}
    extra=(); font_label=""; motion_label=""
    if [ "${FONT:-}" = ax2 ]; then
      extra=(-UIPreferredContentSizeCategoryName "$AX2_CATEGORY"); font_label=" · шрифт AX2"
    fi
    if [ "${motion:-}" = reduce ]; then
      extra+=(-reduceMotion YES); motion_label=" · меньше движения"
    fi
    name="${prefix}-${route//[^a-z0-9]/_}-$theme-$locale${motion:+-$motion}"
    shot "$udid" "## $dev$font_label · $route · $theme · $locale$motion_label" "$name" \
      -route "$route" -theme "$theme" -locale "$locale" -seedLevels 3 ${extra[@]+"${extra[@]}"}
  done
}

boot() { # device-name → udid (пусто, если симулятора нет)
  local udid; udid=$(udid_of "$1")
  if [ -z "$udid" ]; then echo "no simulator: $1" >&2; return; fi
  xcrun simctl boot "$udid" 2>/dev/null; xcrun simctl bootstatus "$udid" -b >/dev/null
  xcrun simctl install "$udid" "$APP" >/dev/null
  echo "$udid"
}

run_device() { # device-name ширина prefix specs...
  local dev=$1 width=$2 prefix=$3; shift 3
  local udid; udid=$(boot "$dev")
  [ -z "$udid" ] && return
  run_specs "$udid" "$dev $width" "$prefix" "$@"
  xcrun simctl shutdown "$udid"
}

# iPhone SE: обычный шрифт, потом крупный (AX2) на том же симуляторе.
run_se() { # specs-normal -- specs-ax2
  local dev="iPhone SE (3rd generation)"
  local udid; udid=$(boot "$dev")
  [ -z "$udid" ] && return
  local normal=() big=() target=normal spec
  for spec in "$@"; do
    if [ "$spec" = "--" ]; then target=big; continue; fi
    if [ $target = normal ]; then normal+=("$spec"); else big+=("$spec"); fi
  done
  [ ${#normal[@]} -gt 0 ] && run_specs "$udid" "$dev 375pt" se "${normal[@]}"
  # Системная настройка размера текста дублирует аргумент запуска (на неё смотрит и строка вкладок).
  xcrun simctl ui "$udid" content_size "$AX2_SIMCTL" 2>/dev/null
  [ ${#big[@]} -gt 0 ] && FONT=ax2 run_specs "$udid" "$dev 375pt" se_ax2 "${big[@]}"
  xcrun simctl ui "$udid" content_size large 2>/dev/null
  xcrun simctl shutdown "$udid"
}

START=$(date +%s)
# Тёмная тема и английский язык — на 16 Pro в любом режиме.
THEMES="home,dark,ru course,dark,ru exercise:recognize,dark,ru result,dark,ru shop,dark,ru achievements,dark,ru
progress,dark,en settings,dark,en home,light,en exercise:match_pairs,light,en"
# «Уменьшить движение» (А3): главная, панель ответа и итог урока — только в full, 3 снимка (~20 с).
REDUCED="home,light,ru,reduce feedback:recognize,light,ru,reduce result,light,ru,reduce"

if [ "$MODE" = full ]; then
  echo "Режим full: все экраны на каждом устройстве"
  # shellcheck disable=SC2086
  run_se $ALL -- $ALL $ONB $HINT
  # shellcheck disable=SC2086
  run_device "iPhone 16" 393pt p16 $ALL
  # shellcheck disable=SC2086
  run_device "iPhone 16 Pro" 402pt p16pro $ALL $THEMES $REDUCED
  # shellcheck disable=SC2086
  run_device "iPhone 16 Pro Max" 440pt max $ALL $ONB $HINT
else
  echo "Режим basic: все экраны на iPhone 16 Pro, главные на остальных (полный набор — режим full)"
  # shellcheck disable=SC2086
  run_se home course exercise:recognize feedback:recognize result shop -- \
    home course exercise:letter_intro exercise:match_pairs feedback:recognize result shop settings $ONB $HINT
  run_device "iPhone 16" 393pt p16 home course exercise:true_false result
  # shellcheck disable=SC2086
  run_device "iPhone 16 Pro" 402pt p16pro $ALL $THEMES
  # shellcheck disable=SC2086
  run_device "iPhone 16 Pro Max" 440pt max home course exercise:quick_round result progress $ONB $HINT
fi
echo "Скриншоты: $(( ($(date +%s) - START) / 60 )) мин"
exit 0

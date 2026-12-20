#!/usr/bin/env bash
# Зависимости распознавания на iOS: точные версии + проверка SHA-256.
# Кладёт всё в ios/Packages/Recognition (папки в .gitignore):
#   Vendor/TensorFlowLiteC.xcframework           TFLite C 2.17.0 (архив pod TensorFlowLiteC, перепакован как статическая библиотека)
#   Sources/Recognition/Models/*.task            модели MediaPipe (версия 1, как latest на Android)
#   Sources/Recognition/Models/<модель>.*        модели жестов из recognition/src/main/assets/models
#                                                (alphabet_v2 — буквы, words_v2 — слова главы 2; список — SignModels.all)
# MediaPipe Tasks iOS ставится через SPM (Package.swift, ревизия тега v1.2.3), SPM сам проверяет checksum.
#
# Запуск из корня репозитория: bash ios/tools/fetch-recognition-deps.sh
# Пустой хэш ниже = «впервые»: скрипт печатает настоящий хэш и падает, чтобы его закрепили.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PKG="$ROOT/ios/Packages/Recognition"
VENDOR="$PKG/Vendor"
MODELS="$PKG/Sources/Recognition/Models"
CACHE="${RECOGNITION_DEPS_CACHE:-$ROOT/ios/.deps-cache}"
mkdir -p "$VENDOR" "$MODELS" "$CACHE"

TFLITE_VERSION="2.17.0"
TFLITE_URL="https://dl.google.com/tflite-release/ios/prod/tensorflow/lite/release/ios/release/32/20240729-115310/TensorFlowLiteC/2.17.0/0c10b3543e01f547/TensorFlowLiteC-2.17.0.tar.gz"
TFLITE_SHA256="9667b476015f136e5b332ce040e12822c4ac6d5c58947882ddc809cdff0fb99e"

MP_MODELS="https://storage.googleapis.com/mediapipe-models"
HAND_URL="$MP_MODELS/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task"
HAND_SHA256="fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1"
POSE_URL="$MP_MODELS/pose_landmarker/pose_landmarker_full/float16/1/pose_landmarker_full.task"
POSE_SHA256="5134a3aad27a58b93da0088d431f366da362b44e3ccfbe3462b3827a839011b1"

sha() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }

# fetch <url> <sha256> <файл>: скачать (или взять из кэша) и проверить хэш.
fetch() {
  local url="$1" want="$2" dest="$3"
  if [ ! -f "$dest" ] || { [ -n "$want" ] && [ "$(sha "$dest")" != "$want" ]; }; then
    echo "Скачиваю $url"
    curl -sSfL --retry 3 -o "$dest.part" "$url" || { echo "::error::Не скачалось: $url"; return 1; }
    mv "$dest.part" "$dest" || return 1
  fi
  local got; got="$(sha "$dest")"
  if [ -z "$want" ]; then
    echo "::error::Хэш не закреплён: $(basename "$dest") sha256=$got — впишите его в $0"
    return 1
  fi
  if [ "$got" != "$want" ]; then
    rm -f "$dest"
    echo "::error::SHA-256 не совпал для $(basename "$dest"): ждали $want, получили $got"
    return 1
  fi
  echo "OK  $(basename "$dest")  sha256=$got"
}

fetch "$HAND_URL" "$HAND_SHA256" "$CACHE/hand_landmarker.task"
fetch "$POSE_URL" "$POSE_SHA256" "$CACHE/pose_landmarker_full.task"
cp "$CACHE/hand_landmarker.task" "$CACHE/pose_landmarker_full.task" "$MODELS/"

# Модели жестов и их labels.json: из recognition/src/main/assets/models, не копия в git.
# Список совпадает с SignModels.all (RecognitionCore/SignCatalog.swift) и DEFAULT_MODELS на Android.
for model in alphabet_v2 words_v2; do
  cp "$ROOT/recognition/src/main/assets/models/$model.tflite" "$ROOT/recognition/src/main/assets/models/$model.labels.json" "$MODELS/"
done

TFLITE_TGZ="$CACHE/TensorFlowLiteC-$TFLITE_VERSION.tar.gz"
if ! fetch "$TFLITE_URL" "$TFLITE_SHA256" "$TFLITE_TGZ"; then
  [ -f "$TFLITE_TGZ" ] && echo "Содержимое архива (для проверки):" && tar tzf "$TFLITE_TGZ" | grep -vE "/Headers/.+|/Modules/.+" | head -40 || true
  exit 1
fi
rm -rf "$VENDOR/TensorFlowLiteC.xcframework" "$CACHE/tflite-x"
mkdir -p "$CACHE/tflite-x"
tar xzf "$TFLITE_TGZ" -C "$CACHE/tflite-x"
XC="$(find "$CACHE/tflite-x" -type d -name TensorFlowLiteC.xcframework | head -1)"
[ -n "$XC" ] || { echo "::error::В архиве нет TensorFlowLiteC.xcframework"; exit 1; }
# В архиве статическая библиотека, упакованная как .framework без Info.plist. Xcode встраивает такой
# framework в приложение, и симулятор/iPhone отказываются его ставить. Перепаковываем в xcframework
# со статической библиотекой (libTensorFlowLiteC.a + Headers): её Xcode не встраивает, а линкует.
python3 -I - "$XC" "$VENDOR/TensorFlowLiteC.xcframework" <<'PY'
import pathlib, plistlib, re, shutil, subprocess, sys
src, dst = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
info = plistlib.loads((src / "Info.plist").read_bytes())
dst.mkdir(parents=True)
for lib in info["AvailableLibraries"]:
    ident = lib["LibraryIdentifier"]
    fw = src / ident / lib["LibraryPath"]
    binary = fw / lib.get("BinaryPath", fw.stem).split("/")[-1]
    data = binary.read_bytes()
    first = data
    if data[:4] == b"\xca\xfe\xba\xbe":  # «толстый» файл (arm64 + x86_64): смотрим первую часть
        first = data[int.from_bytes(data[16:20], "big"):]
    out = dst / ident
    (out / "Headers").mkdir(parents=True)
    if first[:8] == b"!<arch>\n":
        shutil.copy2(binary, out / "libTensorFlowLiteC.a")
    elif first[:4] == b"\xcf\xfa\xed\xfe" and int.from_bytes(first[12:16], "little") == 1:
        # Один предсобранный объектный файл (MH_OBJECT): заворачиваем в статическую библиотеку.
        if sys.platform != "darwin":
            print(f"{ident}: объектный файл, перепаковка только на Mac — пропускаю (на Linux не нужна)")
            shutil.copy2(binary, out / "libTensorFlowLiteC.a")
        else:
            subprocess.run(["xcrun", "libtool", "-static", "-o", str(out / "libTensorFlowLiteC.a"), str(binary)], check=True)
    else:
        sys.exit(f"::error::{binary}: неизвестный формат (первые байты {first[:16].hex()}), перепаковка не подходит")
    for h in (fw / "Headers").rglob("*"):
        if h.is_file():
            # Заголовки подключают друг друга как <TensorFlowLiteC/x.h>, поэтому кладём их в папку TensorFlowLiteC/.
            t = out / "Headers" / "TensorFlowLiteC" / h.relative_to(fw / "Headers"); t.parent.mkdir(parents=True, exist_ok=True); shutil.copy2(h, t)
    mm = (fw / "Modules" / "module.modulemap").read_text()
    mm = re.sub(r"^\s*framework\s+module", "module", mm, flags=re.M)
    mm = re.sub(r'(header|umbrella)\s+"([^"]+)"', r'\1 "TensorFlowLiteC/\2"', mm)
    (out / "Headers" / "module.modulemap").write_text(mm)
    lib["LibraryPath"] = "libTensorFlowLiteC.a"
    lib["HeadersPath"] = "Headers"
    lib.pop("BinaryPath", None)
    print(f"{ident}: {lib['SupportedArchitectures']} ->", out / "libTensorFlowLiteC.a")
(dst / "Info.plist").write_bytes(plistlib.dumps(info))
print("module.modulemap:\n" + mm)
PY
echo "Готово: $(ls "$VENDOR") ; модели: $(ls "$MODELS" | tr '\n' ' ')"

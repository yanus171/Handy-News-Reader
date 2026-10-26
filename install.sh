#!/data/data/com.termux/files/usr/bin/bash
# Сборка flavor fullDebug проекта Flym и установка через termux-open.

set -euo pipefail

cd "$(dirname "$0")"

GRADLE_BIN="$(ls -d ~/.gradle/wrapper/dists/gradle-*-bin/*/gradle-*/bin/gradle | head -1)"
if [ -z "$GRADLE_BIN" ]; then
    echo "Gradle не найден в ~/.gradle/wrapper/dists" >&2
    exit 1
fi

if ! command -v termux-open >/dev/null 2>&1; then
    echo "Ошибка: termux-open не найден (нужен пакет termux-tools)" >&2
    exit 1
fi

echo "build started"
"$GRADLE_BIN" :FlymFork:assembleFullDebug \
    --build-cache \
    -Pandroid.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2 \
    --console=plain

APK="$(ls "$PWD"/FlymFork/build/outputs/apk/full/debug/*.apk 2>/dev/null | head -1)"
if [ -z "$APK" ]; then
    echo "Ошибка: APK не найден в $PWD/FlymFork/build/outputs/apk/full/debug/" >&2
    exit 1
fi
echo "APK: $APK"

echo "Открываю системный диалог установки. Подтвердите установку в Android."
( termux-open "$APK" >/dev/null 2>&1 & )
sleep 1

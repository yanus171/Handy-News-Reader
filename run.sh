#!/data/data/com.termux/files/usr/bin/bash
# Установка/запуск ранее собранного debug-APK Flym (flavour full) через termux-open.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
if [ ! -f "$SCRIPT_DIR/install.sh" ]; then
    echo "Ошибка: install.sh не найден рядом с run.sh в $SCRIPT_DIR" >&2
    exit 1
fi

if ! command -v termux-open >/dev/null 2>&1; then
    echo "Ошибка: termux-open не найден (нужен пакет termux-tools)" >&2
    exit 1
fi

APK="$(ls "$SCRIPT_DIR"/FlymFork/build/outputs/apk/full/debug/*.apk 2>/dev/null | head -1)"
if [ -z "$APK" ]; then
    echo "Ошибка: APK не найден в $SCRIPT_DIR/FlymFork/build/outputs/apk/full/debug/" >&2
    echo "Сначала запустите install.sh, чтобы собрать APK." >&2
    exit 1
fi
echo "APK: $APK"

echo "Открываю системный диалог установки/запуска. Подтвердите в Android."
( termux-open "$APK" >/dev/null 2>&1 & )
sleep 1

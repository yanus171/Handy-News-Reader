#!/data/data/com.termux/files/usr/bin/bash
# Архивация исходников Flym (7z, с .git) на Samba через rclone.

set -euo pipefail

REMOTE="samba"
REMOTE_PATH="share/Projects/Flym/backups"
LOCAL_PATH="$HOME/Yandex.Disk/Projects/Flym"
LOG_FILE="$HOME/.flym_backup_samba.log"
LOCK_FILE="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/flym_backup_samba.lock"

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $1" | tee -a "$LOG_FILE"; }

if [ "$PWD" != "$LOCAL_PATH" ]; then
    echo "Запускайте backup_samba.sh только из $LOCAL_PATH (текущий: $PWD)" >&2
    exit 1
fi

if ! command -v rclone >/dev/null 2>&1; then
    log "rclone не установлен (pkg install rclone)"; exit 1
fi
if ! command -v 7z >/dev/null 2>&1; then
    log "7z не установлен (pkg install p7zip)"; exit 1
fi

if [ -f "$LOCK_FILE" ]; then
    LOCK_PID=$(cat "$LOCK_FILE" 2>/dev/null)
    if ! kill -0 "$LOCK_PID" 2>/dev/null; then
        log "Lock устарел (PID $LOCK_PID), удаляю"; rm -f "$LOCK_FILE"
    else
        log "Архивация уже выполняется (PID $LOCK_PID)"; exit 1
    fi
fi
echo $$ > "$LOCK_FILE"
trap 'rm -f "$LOCK_FILE"' EXIT INT TERM

TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
ARCHIVE_NAME="Flym_${TIMESTAMP}.7z"
LOCAL_ARCHIVE="$HOME/$ARCHIVE_NAME"
PROJECT_NAME="$(basename "$LOCAL_PATH")"

log "Создание архива: $ARCHIVE_NAME"
cd "$(dirname "$LOCAL_PATH")"
7z a -t7z -mx=9 -m0=LZMA2 -ms=on -mmt=on \
    -xr'!.gradle' -xr'!.idea' \
    -xr'!build' -xr'!local.properties' -xr'!*.iml' \
    -xr'!*.apk' -xr'!*.jar' -xr'!*.class' \
    -xr'!*.log' -xr'!*.tmp' -xr'!*.har' \
    -xr'!*.7z' -xr'!*.exe' -xr'!*.tar.gz' \
    -xr'!*.kate-swp' -xr'!*.swp' \
    -xr'!codewhale-*' -xr'!.codewhale*' \
    -xr'!Temp' -xr'!.kodacli' \
    -xr'!.qa_settings.png' -xr'!logcat.txt' -xr'!replay_pid*.log' \
    -xr'!Backup-codes-*' \
    "$LOCAL_ARCHIVE" "$PROJECT_NAME"
cd "$LOCAL_PATH"
log "Архив создан: $LOCAL_ARCHIVE ($(du -h "$LOCAL_ARCHIVE" | cut -f1))"

log "Отправка на $REMOTE:$REMOTE_PATH"
rclone copy "$LOCAL_ARCHIVE" "$REMOTE:$REMOTE_PATH" --progress

log "Проверка размера"
LOCAL_SIZE=$(stat -c%s "$LOCAL_ARCHIVE")
REMOTE_SIZE=$(rclone size "$REMOTE:$REMOTE_PATH/$ARCHIVE_NAME" --json 2>/dev/null | sed -n 's/.*"bytes":\([0-9]*\).*/\1/p')
if [ "$LOCAL_SIZE" != "$REMOTE_SIZE" ]; then
    log "Размер не совпал: local=$LOCAL_SIZE remote=$REMOTE_SIZE"; exit 1
fi
log "Размер совпал: $LOCAL_SIZE байт"

rm -f "$LOCAL_ARCHIVE"
log "Готово: $REMOTE:$REMOTE_PATH/$ARCHIVE_NAME"

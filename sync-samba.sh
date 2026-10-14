<<<<<<< HEAD
#/data/data/com.termux/files/usr/bin/bash
=======
#!/data/data/com.termux/files/usr/bin/bash
>>>>>>> 68d0cb4c (sync-samba)

# ===== НАСТРОЙКИ =====
REMOTE="samba"
REMOTE_PATH="share/Projects/Flym"
LOCAL_PATH="$HOME/Yandex.Disk/Projects/Flym"
LOG_FILE="$HOME/.flym_sync_samba.log"
LOCK_FILE="${TMPDIR:-/data/data/com.termux/files/usr/tmp}/rclone_sync_samba.lock"
BARE="$HOME/Yandex.Disk/Projects/Flym.bare.git"
REMOTE_BARE="$REMOTE:share/Projects/Flym.bare.git"

# ===== ФУНКЦИИ =====
log() {
    echo "[$(date '+%Y-%m-%d %H:%M:%S')] $1" | tee -a "$LOG_FILE"
}

# ===== ПРОВЕРКА КАТАЛОГА ЗАПУСКА =====
if [ "$PWD" != "$LOCAL_PATH" ]; then
    echo "❌ Запускайте sync только из $LOCAL_PATH (текущий каталог: $PWD)"
    exit 1
fi

# ===== ПРОВЕРКА БЛОКИРОВКИ =====
if [ -f "$LOCK_FILE" ]; then
    LOCK_PID=$(cat "$LOCK_FILE" 2>/dev/null)
    if ! kill -0 "$LOCK_PID" 2>/dev/null; then
        log "🔓 Lock устарел (PID $LOCK_PID не существует), удаляю"
        rm -f "$LOCK_FILE"
    else
        log "⚠️ Синхронизация уже выполняется (PID $LOCK_PID)"
        exit 1
    fi
fi
echo $$ > "$LOCK_FILE"

# ===== АРХИВАЦИЯ .git =====
log "🗜 Архивация .git перед синхронизацией"
GIT_BACKUP_DIR="$HOME/flym_git_backups"
mkdir -p "$GIT_BACKUP_DIR"
GIT_BACKUP_FILE="$GIT_BACKUP_DIR/Flym.git_$(date +%Y%m%d_%H%M%S).tar.gz"

TAR_ERR_FILE="$GIT_BACKUP_DIR/.tar_last.err"
archive_ok=false
for attempt in 1 2; do
    if tar -czf "$GIT_BACKUP_FILE" -C "$LOCAL_PATH" .git 2>"$TAR_ERR_FILE" \
       && ! grep -q "file changed as we read it" "$TAR_ERR_FILE"; then
        archive_ok=true
        break
    fi
    log "⚠️ Попытка $attempt: .git изменялся во время архивации, повторяю..."
    sleep 2
done
rm -f "$TAR_ERR_FILE"

if [ "$archive_ok" = true ]; then
    log "🗜 Архив .git создан: $GIT_BACKUP_FILE"
    ls -1t "$GIT_BACKUP_DIR"/Flym.git_*.tar.gz 2>/dev/null | tail -n +4 | while read -r old; do
        rm -f "$old"
        log "🗑 Удалён старый архив: $old"
    done
else
    log "❌ Не удалось создать архив .git, синхронизация прервана"
    rm -f "$LOCK_FILE"
    rm -f "$GIT_BACKUP_FILE"
    exit 1
fi

# ===== СИНХРОНИЗАЦИЯ .git через bare =====
log "🔄 Синхронизация .git (bare, Samba)"

timeout 120 rclone copy "$REMOTE_BARE/" "$BARE/" --exclude ".DS_Store" >/dev/null 2>&1 || true

if ! git pull --rebase --autostash "$BARE" master; then
    log "❌ git pull --rebase не удался. Разрешите конфликты и запустите sync снова"
    rm -f "$LOCK_FILE"
    exit 1
fi

if ! git push "$BARE" master; then
    log "❌ git push в bare не удался. Проверьте состояние bare"
    rm -f "$LOCK_FILE"
    exit 1
fi

timeout 300 rclone copy "$BARE/" "$REMOTE_BARE/" --exclude ".DS_Store" >/dev/null 2>&1
if [ $? -ne 0 ]; then
    log "⚠️ Не удалось залить bare на Samba (код $?)"
fi

# ===== СИНХРОНИЗАЦИЯ РАБОЧЕЙ ПАПКИ =====
log "🔄 Запуск rclone sync (локально → Samba)"

rclone sync "$LOCAL_PATH" "$REMOTE:$REMOTE_PATH" \
    --verbose \
    --progress \
    --checkers=32 \
<<<<<<< HEAD
    --modify-window=2s \
    --checksum \
=======
>>>>>>> 68d0cb4c (sync-samba)
    --exclude ".DS_Store" \
    --exclude "Thumbs.db" \
    --exclude "*.tmp" \
    --exclude "*.log" \
    --exclude "build/" \
    --exclude ".gradle/" \
    --exclude "**/gradle/" \
    --exclude ".idea/" \
    --exclude "*.iml" \
    --exclude "local.properties" \
    --exclude "*.class" \
    --exclude "*.apk" \
    --exclude "*.jar" \
    --exclude ".git/" \
    --exclude "**/.git/" \
    --log-file="$LOG_FILE"

if [ $? -eq 0 ]; then
    log "✅ Синхронизация рабочей папки успешно завершена"
else
    log "❌ Ошибка синхронизации рабочей папки (код $?)"
    rm -f "$LOCK_FILE"
    exit 1
fi

rm -f "$LOCK_FILE"
log "🏁 Завершено"
exit 0

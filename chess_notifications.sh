#!/data/data/com.termux/files/usr/bin/bash
# Backward-compatible filename; the helper now uses Termux popup dialogs,
# not notifications.
ROOT="$(cd "$(dirname "$0")" && pwd)"
exec bash "$ROOT/chess_popup.sh" "$@"

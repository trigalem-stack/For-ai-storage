#!/data/data/com.termux/files/usr/bin/bash
# Compatibility launcher; the helper no longer uses notifications or dialogs.
ROOT="$(cd "$(dirname "$0")" && pwd)"
exec bash "$ROOT/chess_float.sh" "$@"

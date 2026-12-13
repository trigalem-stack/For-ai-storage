#!/data/data/com.termux/files/usr/bin/bash
# Compatibility launcher; move output now runs in a movable Termux:Float terminal.
ROOT="$(cd "$(dirname "$0")" && pwd)"
exec bash "$ROOT/chess_float.sh" "$@"

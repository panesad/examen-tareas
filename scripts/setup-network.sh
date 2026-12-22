#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
[ "$(id -u)" != 0 ] || { echo 'Usa el usuario normal de la aplicación, sin sudo.'; exit 1; }
umask 077
exec python3 scripts/setup-network.py "$@"

#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
command -v python3 >/dev/null
command -v mysql >/dev/null || { echo 'Instala MySQL: sudo apt install mysql-server'; exit 1; }
exec python3 scripts/setup-task-sql.py "$@"

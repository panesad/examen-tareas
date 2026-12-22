#!/bin/sh
set -eu
. /opt/start-db.sh
cp -R /submission/salida/. /salida/
cd /work
if [ "${1:-}" = interactive ]; then
    exec python3 -I -B -u /opt/interactive.py "$2"
fi
exec python3 -I -B /opt/program.py < /submission/stdin.txt

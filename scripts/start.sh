#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[ "$(id -u)" != 0 ] || { echo 'Usa un usuario normal, sin sudo.'; exit 1; }
umask 077
./scripts/preflight.sh
jar=target/examen-tareas-3.5.0.jar
[ -f "$jar" ] || jar=dist/examen-tareas-3.5.0.jar
[ -f "$jar" ] || { echo 'Compila antes: mvn clean package'; exit 1; }
exec java -Djava.net.preferIPv4Stack=true -Xmx512m -jar "$jar" "$@"

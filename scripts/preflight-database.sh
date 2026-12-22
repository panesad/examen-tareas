#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[ "$(id -u)" != 0 ] || { echo 'Usa el usuario normal de la aplicación.'; exit 1; }
jar=target/examen-tareas-3.5.0.jar
[ -f "$jar" ] || jar=dist/examen-tareas-3.5.0.jar
[ -f "$jar" ] || { echo 'Falta el JAR 3.5.0.'; exit 1; }
exec java -Dloader.main=es.aula.examen.DatabaseTransportProbe -cp "$jar" org.springframework.boot.loader.launch.PropertiesLauncher

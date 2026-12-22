#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
jar=target/examen-tareas-3.5.0.jar
[ -f "$jar" ] || jar=dist/examen-tareas-3.5.0.jar
exec java -Dloader.main=es.aula.examen.PasswordTool -cp "$jar" org.springframework.boot.loader.launch.PropertiesLauncher "${ADMIN_CREDENTIALS_FILE:-config/admin.properties}"

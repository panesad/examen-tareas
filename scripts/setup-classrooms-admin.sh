#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export ADMIN_CREDENTIALS_FILE="${CLASSROOMS_DIRECTORY:-config/classrooms}/admin.properties"
./scripts/setup-admin.sh
echo "Reinicia la aplicación para cerrar las sesiones anteriores del administrador general."

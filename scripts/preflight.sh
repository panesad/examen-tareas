#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[ "$(id -u)" != 0 ] || { echo "Usa un usuario normal, sin sudo."; exit 1; }
command -v java; command -v podman
[ "$(podman info --format '{{.Host.Security.Rootless}}')" = true ] || { echo "Podman debe ser rootless"; exit 1; }
[ "$(podman info --format '{{.Host.CgroupsVersion}}')" = v2 ] || { echo "Se requiere cgroup v2"; exit 1; }
for image in localhost/examen-java:3 localhost/examen-python:4; do podman image exists "$image" || { echo "Falta $image. Ejecuta ./scripts/build-images.sh"; exit 1; }; done
podman run --rm --pull=never --network=none --memory=512m --memory-swap=512m --cpus=1 --pids-limit=96 --entrypoint /bin/sh localhost/examen-python:4 -c '
[ "$(cat /sys/fs/cgroup/memory.max)" = 536870912 ] &&
[ "$(cat /sys/fs/cgroup/pids.max)" = 96 ] &&
[ "$(cut -d " " -f 1 /sys/fs/cgroup/cpu.max)" != max ]'
podman run --rm --pull=never --network=none --entrypoint /bin/sh localhost/examen-java:3 -c 'test -r /opt/ExamInteractive.java && test -x /opt/run-java.sh && command -v tar' || { echo "Reconstruye la imagen Java: ./scripts/build-images.sh"; exit 1; }
podman run --rm --pull=never --network=none --entrypoint /bin/sh localhost/examen-python:4 -c 'test -r /opt/interactive.py && test -x /opt/run-python.sh && test -r /opt/program.py'
./scripts/preflight-linux.sh
./scripts/preflight-database.sh
./scripts/preflight-spring.sh
echo "Comprobaciones correctas. Ahora ejecuta las pruebas HTTP y de carga."

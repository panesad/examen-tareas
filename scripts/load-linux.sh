#!/usr/bin/env bash
# Optional synthetic load in WSL; does not exercise browser latency or student programs.
set -euo pipefail
[ "$(id -u)" != 0 ] || { echo 'Ejecuta sin sudo.'; exit 1; }
count=${1:-5}
[[ "$count" =~ ^[0-9]+$ ]] && ((count>=1 && count<=30)) || { echo 'Número de laboratorios: 1–30'; exit 1; }
[ "$(podman info --format '{{.Host.Security.Rootless}}')" = true ]
image=${LINUX_IMAGE:-localhost/examen-linux:2}
label="load-$UID-$$"
names=()
cleanup(){ for name in "${names[@]}"; do podman rm -f "$name" >/dev/null 2>&1 || true; done; }
trap cleanup EXIT
for ((i=1;i<=count;i++)); do
 name="exam-linux-$label-$i";names+=("$name")
 podman run -d --pull=never --name "$name" --network=none --log-driver=none --read-only --cap-drop=ALL --security-opt=no-new-privileges --memory=128m --memory-swap=128m --cpus=0.5 --pids-limit=48 --user=1001:1001 --workdir=/ --tmpfs /home:rw,nosuid,nodev,size=32m,mode=1777 --tmpfs /tmp:rw,nosuid,nodev,noexec,size=8m,mode=1777 "$image" >/dev/null
 printf 'Laboratorio %s/%s preparado\n' "$i" "$count"
done
pids=()
for name in "${names[@]}"; do
 podman exec "$name" bash -c 'mkdir -p /home/alumno && chmod 700 /home/alumno && mkdir -p /home/alumno/trabajo; seq 1 100000 > /home/alumno/trabajo/numeros.txt; grep -c 99 /home/alumno/trabajo/numeros.txt >/dev/null; sort -nr /home/alumno/trabajo/numeros.txt | head -n 10 >/home/alumno/trabajo/resultado.txt; python3 -I -B /opt/archive.py >/dev/null' &
 pids+=("$!")
done
for pid in "${pids[@]}"; do wait "$pid"; done
podman stats --no-stream "${names[@]}"
printf '%s\n' 'Carga sintética completada. Los contenedores de prueba se eliminarán ahora. Comprueba también terminales reales y SEB.'

#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[ "$(id -u)" != 0 ] || { echo 'Ejecuta como usuario normal, sin sudo.'; exit 1; }
image=${LINUX_IMAGE:-localhost/examen-linux:2}
podman image exists "$image" || { echo 'Falta la imagen Linux. Ejecuta ./scripts/build-images.sh'; exit 1; }
[ "$(podman info --format '{{.Host.Security.Rootless}}')" = true ]
[ "$(podman info --format '{{.Host.CgroupsVersion}}')" = v2 ]
name="exam-linux-check-$UID-$$"
cleanup(){ podman rm -f "$name" >/dev/null 2>&1 || true; }
trap cleanup EXIT
podman run -d --pull=never --name "$name" --network=none --log-driver=none --read-only --cap-drop=ALL --security-opt=no-new-privileges --memory=128m --memory-swap=128m --cpus=0.5 --pids-limit=48 --user=1001:1001 --workdir=/ --tmpfs /home:rw,nosuid,nodev,size=32m,mode=1777 --tmpfs /tmp:rw,nosuid,nodev,noexec,size=8m,mode=1777 "$image" >/dev/null
podman exec "$name" /bin/bash -c '
set -e
[ "$(id -u)" = 1001 ]
! command -v sudo
[ "$(cat /sys/fs/cgroup/memory.max)" = 134217728 ]
[ "$(cat /sys/fs/cgroup/pids.max)" = 48 ]
[ "$(cut -d " " -f 1 /sys/fs/cgroup/cpu.max)" = 50000 ]
! touch /etc/no-debe-escribirse 2>/dev/null
mkdir -p /home/alumno
chmod 700 /home/alumno
[ "$(stat -c %u /home/alumno)" = 1001 ]
[ "$(stat -c %a /home/alumno)" = 700 ]
mkdir -p /home/alumno/trabajo/carpeta
printf "Hola Linux\n" > /home/alumno/trabajo/carpeta/ejemplo.txt
chmod 600 /home/alumno/trabajo/carpeta/ejemplo.txt
ln -s carpeta/ejemplo.txt /home/alumno/trabajo/enlace
command -v nano >/dev/null
command -v less >/dev/null
command -v ps >/dev/null
for tool in git diff cmp file tree jq man; do command -v "$tool" >/dev/null; done
git -C /home/alumno/trabajo init -q
git -C /home/alumno/trabajo add carpeta/ejemplo.txt
git -C /home/alumno/trabajo commit -qm comprobacion
[ "$(git -C /home/alumno/trabajo rev-list --count HEAD)" = 1 ]
[ -f /usr/share/bash-completion/bash_completion ]
MANPAGER=cat man -w ls >/dev/null
'
podman exec "$name" python3 -I -B /opt/archive.py | python3 -c '
import sys,tarfile,io
with tarfile.open(fileobj=io.BytesIO(sys.stdin.buffer.read())) as t:
 assert t.extractfile("carpeta/ejemplo.txt").read()==b"Hola Linux\n"
 assert t.getmember("carpeta/ejemplo.txt").mode==0o600
 assert t.getmember("enlace").issym()
'
printf '%s\n' 'Comprobaciones Linux correctas: usuario, límites, raíz de solo lectura, herramientas y recogida sin seguir enlaces.'

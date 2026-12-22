#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
[ "$(id -u)" != 0 ] || { echo 'Ejecuta sin sudo.'; exit 1; }
image=localhost/examen-spring:2
podman image exists "$image" || { echo 'Falta la imagen Spring: ejecuta ./scripts/build-images.sh'; exit 1; }
name="exam-spring-preflight-$(id -u)-$$"
trap 'podman rm -f "$name" >/dev/null 2>&1 || true' EXIT
podman run -d --pull=never --name "$name" --network=none --log-driver=none --read-only --cap-drop=ALL --security-opt=no-new-privileges --memory=384m --memory-swap=384m --cpus=0.5 --pids-limit=192 --userns=keep-id:uid=1001,gid=1001 --user 1001:1001 --workdir /work --tmpfs /work:rw,nosuid,nodev,size=64m,mode=1777 --tmpfs /tmp:rw,nosuid,nodev,size=16m,mode=1777 "$image" >/dev/null
tar -C examples/spring-basico -cf - src | podman exec -i "$name" tar -xf - -C /work --no-same-owner
podman exec -d "$name" /bin/sh /opt/run-spring.sh es.aula.demo.Aplicacion /lab-preview/preflight
ready=false
for attempt in $(seq 1 90); do
 state=$(podman exec "$name" python3 -I -B /opt/status.py /lab-preview/preflight)
 phase=$(printf '%s' "$state" | python3 -c 'import sys,json; print(json.load(sys.stdin)["phase"])')
 if [ "$phase" = running ]; then ready=true; break; fi
 if [ "$phase" = failed ]; then printf '%s\n' "$state"; exit 1; fi
 sleep 1
done
[ "$ready" = true ] || { echo 'Spring no arrancó en 90 segundos.'; podman exec "$name" cat /work/console.log; exit 1; }
podman exec -i "$name" python3 -I -B - <<'PY'
import urllib.request, urllib.parse, pathlib
base='http://127.0.0.1:8080/lab-preview/preflight'
def get(path,data=None):return urllib.request.urlopen(base+path,data=data,timeout=5).read().decode()
html=get('/')
assert 'Hola desde Spring' in html and '/lab-preview/preflight/saludar' in html
assert 'Hola, Ana' in get('/saludar',urllib.parse.urlencode({'nombre':'Ana'}).encode())
p=pathlib.Path('/work/src/main/resources/templates/inicio.html');p.write_text(p.read_text().replace('Modifica este texto','PLANTILLA ACTUALIZADA'))
assert 'PLANTILLA ACTUALIZADA' in get('/')
p=pathlib.Path('/work/src/main/resources/static/estilos.css');p.write_text('body { color: red; }')
assert 'color: red' in get('/estilos.css')
print('Spring correcto: compila, arranca, procesa Thymeleaf y formularios y actualiza HTML/CSS sin reinicio, sin red externa.')
PY
# Verify Entity/Repository compilation too, without requiring any SQL credentials.
podman exec "$name" mkdir -p /tmp/jpa-check
 tar -C examples/spring-jpa -cf - src | podman exec -i "$name" tar -xf - -C /tmp/jpa-check --no-same-owner
podman exec "$name" /bin/sh -c 'mkdir -p /tmp/jpa-check/classes; find /tmp/jpa-check/src/main/java -name "*.java" > /tmp/jpa-check/sources.txt; javac -J-Xmx96m -encoding UTF-8 -parameters -proc:none -cp "/opt/lib/*" -d /tmp/jpa-check/classes @/tmp/jpa-check/sources.txt'
echo 'Clases Entity y Repository: compilación correcta.'

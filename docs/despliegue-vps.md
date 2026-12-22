# Despliegue en VPS

El ejemplo usa Ubuntu, Apache HTTPS, el usuario `tareas`, el directorio `~/proyectos/examen-tareas`, el dominio `examen.appanes.es` y el puerto interno `8083`. Adapta estos valores a la instalación real.

## Preparar instalación o actualización

1. Confirma la ruta de trabajo y del JAR con `systemctl --user cat examen-tareas.service` desde la cuenta de servicio. Si actualizas, cierra las admisiones, termina las sesiones y guarda una copia privada de la instalación, con `config/`, rutas externas y unidad systemd. Conserva la configuración de Apache y los certificados. Para revertir, recupera aplicación y datos de la misma copia.
2. Prepara la nueva versión en un directorio temporal. Si despliegas desde el ZIP empaquetado, verifica primero el SHA-256 del ZIP y luego, tras extraerlo, el de `dist/examen-tareas-3.5.0.jar`. Usa los dos valores entregados con ese paquete. Conserva la estructura `examen-tareas/` del ZIP.
3. Si despliegas desde GitHub, compila con JDK 21 y Maven. Como usuario de servicio, crea el artefacto donde lo espera la plantilla:

```bash
mvn clean verify
install -D -m 0644 target/examen-tareas-3.5.0.jar dist/examen-tareas-3.5.0.jar
```

4. Detén el servicio existente antes de copiar la actualización. Si tu script usa `rsync`, conserva las rutas de datos originales y evita un borrado de archivos de destino que alcance `config/`. El usuario del servicio debe poder leer el JAR y ejecutar `scripts/*.sh`.

## Dependencias por función

```bash
chmod +x scripts/*.sh
./scripts/preflight.sh
```

- **Primera instalación.** Ejecuta `./scripts/setup-admin.sh` y `./scripts/build-images.sh` antes de preflight. Usa Podman rootless con cgroups v2 desde la cuenta del servicio. Las imágenes se reconstruyen cuando cambian sus definiciones o si falta una imagen requerida por preflight.
- **Redes.** Ejecuta `./scripts/setup-network.sh` con el usuario del servicio para instalar o regenerar el motor bajo `config/network-engine/`. Si el alumno ve «Cargando laboratorio…», comprueba que se ejecutó en la instalación activa.
- **BBDD.** Ejecuta `./scripts/setup-task-sql.sh` al configurar MySQL local por primera vez. Si actualizas desde una instalación anterior a las funciones de vistas y procedimientos, el instalador ofrece `--upgrade` para el coordinador existente. Ejecuta `./scripts/preflight-database.sh` después de configurar. Mantén las credenciales generadas fuera del repositorio.
- **Correo.** Usa `./scripts/setup-mail.sh` cuando la instalación vaya a enviar correo. Configura la cuenta SMTP en el servidor.

## Servicio de usuario y Apache

Copia y adapta [la unidad systemd](../deploy/examen-tareas.service) en `~/.config/systemd/user/examen-tareas.service`. Ajusta todas las rutas de la unidad y añade a `ExecStart`, después del JAR, `--server.forward-headers-strategy=framework --server.servlet.session.cookie.secure=true` cuando Apache termine HTTPS. Mantén Spring en `127.0.0.1`. Desde la sesión del usuario de servicio:

```bash
systemctl --user daemon-reload
systemctl --user enable --now examen-tareas.service
systemctl --user status examen-tareas.service --no-pager
journalctl --user -u examen-tareas.service -n 60 --no-pager
```

Tras una actualización de código usa `systemctl --user restart examen-tareas.service`. Si systemd de usuario debe funcionar sin una sesión iniciada, habilita la persistencia con `sudo loginctl enable-linger tareas`. Si entras con `sudo -iu tareas` y no se encuentra el bus de usuario, comprueba que existe el bus en `/run/user/$(id -u)/bus` y ejecuta:

```bash
export XDG_RUNTIME_DIR="/run/user/$(id -u)"
export DBUS_SESSION_BUS_ADDRESS="unix:path=$XDG_RUNTIME_DIR/bus"
```

En el VirtualHost HTTPS activo integra [el fragmento de Apache](../deploy/apache-examen-tareas.conf). Coloca la regla WebSocket `/api/examen-connect` antes del `ProxyPass /` general. El ejemplo preserva `Host`, fija el protocolo reenviado y usa el puerto interno del JAR.

```bash
sudo a2enmod ssl proxy proxy_http headers
sudo apache2ctl configtest && sudo systemctl reload apache2
```

Prueba la URL HTTPS de entrada y administración desde fuera del VPS. Comprueba el WebSocket de ExamenConnect desde Windows y revisa el registro del servicio si falla.

## Vista previa de la VM

1. En DNS crea un registro A para `*.vm.examen` en la zona `appanes.es` apuntando al VPS. Comprueba con `dig +short prueba.vm.examen.appanes.es A`.
2. Obtén un certificado comodín. Si usas Certbot manual, ejecuta:

   ```bash
   sudo certbot certonly --manual --preferred-challenges dns \
     --cert-name vm-examen-appanes -d '*.vm.examen.appanes.es'
   ```

   Crea el TXT `_acme-challenge.vm.examen` en la misma zona con el valor que muestre Certbot. En otra terminal comprueba `dig +short TXT _acme-challenge.vm.examen.appanes.es`. Cuando devuelva el valor esperado, continúa en Certbot. Planifica la renovación del certificado manual.
3. Añade un VirtualHost HTTPS independiente en Apache. Este ejemplo usa los nombres aleatorios cubiertos por el certificado comodín:

   ```apache
   <VirtualHost *:443>
       ServerName vm.examen.appanes.es
       ServerAlias *.vm.examen.appanes.es
       SSLEngine on
       SSLCertificateFile /etc/letsencrypt/live/vm-examen-appanes/fullchain.pem
       SSLCertificateKeyFile /etc/letsencrypt/live/vm-examen-appanes/privkey.pem
       ProxyPreserveHost On
       ProxyPass / http://127.0.0.1:8083/
   </VirtualHost>
   ```

   Guarda como `examen-vm-ssl.conf`, activa con `sudo a2ensite examen-vm-ssl.conf` y valida Apache antes de recargar. El certificado mostrado cubre nombres como `prueba.vm.examen.appanes.es`. Para acceder al nombre base `vm.examen.appanes.es` directamente por HTTPS, inclúyelo también en el certificado.
4. En `systemctl --user edit examen-tareas.service` añade al bloque editable:

   ```ini
   [Service]
   Environment=LOCAL_PREVIEW_DOMAIN=vm.examen.appanes.es
   Environment=LOCAL_PREVIEW_EXAM_ORIGIN=https://examen.appanes.es
   ```

   Recarga systemd y reinicia el servicio. Apache envía el tráfico al JAR en el VPS. El JAR utiliza la conexión vinculada para llegar al puerto HTTP del loopback de la VM. Continúa con la [prueba del navegador de la VM](examenconnect-seb.md#probar-el-navegador-de-la-vm).

La vista admite GET, HEAD y POST de formularios, con un máximo de 128 KiB por formulario y 1 MiB por respuesta HTTP. Las cookies corresponden al origen de la vista. Se limitan las redirecciones externas y los recursos de otros orígenes. Autoriza el comodín en los filtros del perfil SEB si utilizas esta prestación.

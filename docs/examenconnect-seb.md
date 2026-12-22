# ExamenConnect y Safe Exam Browser

## Qué conecta cada componente

ExamenConnect se ejecuta en el equipo Windows del alumno. Abre una conexión HTTPS/WebSocket al servidor de Examen Tareas y una conexión SSH a Linux. El destino SSH puede ser una VM, una distribución WSL o una máquina del laboratorio accesible desde Windows. Safe Exam Browser (SEB) se usa para la interfaz web del examen.

## Preparar Terminal local

1. En `/aulas`, habilita **Terminal local** para el aula. En su administración crea la tarea y asigna los grupos.
2. En **Evidencias**, configura la carpeta de trabajo, el registro visible del terminal, el ZIP y el script de comprobaciones según el ejercicio. La carpeta por defecto es `~/examen-trabajo`. Las rutas personalizadas deben existir dentro del directorio personal del usuario SSH.
3. En **Recursos opcionales**, activa el explorador y editor y elige qué lenguajes se pueden ejecutar. El editor guarda por SFTP y admite archivos de texto UTF-8 de hasta 32 KiB. La ejecución SQL usa el cliente MySQL o MariaDB de Linux y su configuración local.
4. Si necesitas material de partida, activa **Archivos iniciales** y sube un ZIP de hasta 128 KiB, 1 MiB extraído y 200 entradas. ExamenConnect lo prepara al vincular la tarea y conserva los archivos existentes. Guarda con **Guardar tarea**.

## Preparar ExamenConnect y SSH

Usa el portable completo en Windows y abre `Iniciar.cmd`. Introduce la URL HTTPS del aula, el nombre del alumno y el host, puerto y usuario SSH. Usa la URL raíz para el aula principal o `/aula/IDENTIFICADOR/` para otra aula. En una instalación de desarrollo, publica el JAR mediante un HTTPS de confianza para Windows. La [guía del VPS](despliegue-vps.md) recoge la ruta WebSocket de Apache.

Para compilar el cliente desde estas fuentes, ejecuta `mvn -f examen-connect/pom.xml clean verify`. El cliente se genera en `examen-connect/target/examen-connect-1.0.0.jar`. Puedes ejecutar ese JAR con `java -jar` o colocarlo como `examen-connect.jar` junto a `Iniciar.cmd` y la carpeta `runtime/` del portable. El runtime de Windows se distribuye aparte de las fuentes.

En Ubuntu instala y arranca SSH:

```bash
sudo apt install openssh-server
sudo systemctl enable --now ssh
```

- **VirtualBox con NAT.** Abre la configuración de red de esa VM y añade una regla TCP de reenvío del anfitrión `127.0.0.1:2223` hacia el puerto `22` del invitado. Si la interfaz solicita la IP de invitado, obtén la IP de la interfaz NAT en Linux con `ip -4 addr`. En ExamenConnect configura `127.0.0.1` y puerto `2223`. Puedes verificarlo en PowerShell con `ssh -p 2223 usuario@127.0.0.1`.
- **WSL.** Inicia el servicio SSH dentro de la distribución. Comprueba desde Windows qué host y puerto son accesibles en tu configuración de red. Usa ese mismo destino en ExamenConnect. Si iniciaste `sshd` manualmente y falta `/run/sshd`, inicia el servicio de la distribución o crea ese directorio antes de arrancar el daemon.

Pulsa **Probar SSH** y verifica la huella al aceptar una clave nueva. Si cambia, verifica la nueva desde Linux antes de modificar `%USERPROFILE%\.examen-connect\known_hosts`.

## Entrar con o sin SEB

**Sin SEB.** Pulsa **Abrir aula de exámenes** en ExamenConnect. Inicia sesión en la web y abre Terminal local. Si el aula se abrió por separado, pulsa **Vincular mediante código temporal** y escribe el código en la tarea. El código caduca a los tres minutos.

**Con SEB.**

1. En el perfil `.seb` usa como URL inicial la página `entry.html` del aula bajo su URL HTTPS definitiva.
2. Para la vinculación automática activa **Allow Query Parameter** en la configuración SEB. Autoriza que el proceso `runtime\bin\javaw.exe` del portable de ExamenConnect siga activo. Esa ruta es relativa a la carpeta donde se extrajo el portable. Comprueba cómo resuelve la ruta el perfil utilizado en tu centro.
3. En la administración del aula selecciona **Examen SEB** y registra las claves del método elegido (**Config Key** o **Browser Exam Key**). Revisa las claves cuando edites el perfil y prueba con el archivo final.
4. En ExamenConnect elige el `.seb` y pulsa **Iniciar con Safe Exam Browser**. El cliente intenta transferir la vinculación por la URL de inicio. Si no se vincula, escribe el código que muestra ExamenConnect antes de abrir SEB.
5. Con un alumno de prueba, comprueba entrada, recarga, terminal, envío y denegación desde un navegador ordinario. La VM tiene su propia conectividad. Restringe su salida de red si el examen requiere trabajar sin Internet.

En la tarea, **Paneles visibles** permite mostrar terminal, navegador, explorador y editor según lo configurado. Las pestañas del editor conservan sus propios borradores. Los controles del editor actúan sobre el archivo activo. Usa **Copiar selección** y **Pegar** del terminal y prueba que funcionan con el portapapeles del perfil SEB.

## Evidencias y entrega

El script de comprobaciones se ejecuta al enviar con los permisos del usuario SSH. La tarea puede recoger su salida, el registro visible y un ZIP. El ZIP se puede usar incluso con el editor desactivado. Admite hasta 2.000 entradas, 50 MiB extraídos y 8 MiB en ZIP por envío. Excluye enlaces, archivos especiales, nombres ocultos y nombres habituales de claves. El registro recoge lo que se escribe en la terminal, por lo que evita introducir secretos como argumentos visibles.

La recopilación se hace de forma secuencial. Si el envío nuevo falla, se conserva la entrega anterior. Envía antes de que expire la sesión, ya que el cierre automático conserva la entrega anterior y no abre una nueva consulta a la VM. Las evidencias de un sistema administrado por el alumno pueden alterarse desde ese sistema.

## Probar el navegador de la VM

Primero configura el [subdominio HTTPS en el VPS](despliegue-vps.md#vista-previa-de-la-vm). Activa **Vista previa de la VM** en la tarea y configura hasta cinco puertos HTTP. ExamenConnect usa el reenvío SSH `direct-tcpip` al loopback de la VM. Para probar, ejecuta dentro de Linux:

```bash
mkdir -p ~/prueba-web
printf '<h1>Vista previa de la VM funcionando</h1>\n' > ~/prueba-web/index.html
python3 -m http.server 8080 --bind 127.0.0.1 --directory ~/prueba-web
```

En la tarea vincula ExamenConnect, muestra **Navegador**, elige el puerto 8080 autorizado y abre `/`. Usa **+**, **−** y **Restablecer** para el zoom y arrastra la esquina inferior derecha para probar otros tamaños. Los servicios deben emitir enlaces relativos o reconocer las cabeceras reenviadas del proxy. Si WordPress tiene una URL absoluta fija, revisa su configuración para el origen de la vista.

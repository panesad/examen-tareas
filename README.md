# Examen Tareas 3.5.0

Aplicación para preparar prácticas y exámenes, controlar el acceso por grupos y recoger entregas. Incluye la aplicación web y el código fuente de **ExamenConnect**, el cliente para conectar una tarea de Terminal local a una máquina Linux.

| Guía | Contenido |
| --- | --- |
| [Uso y administración](docs/uso.md) | Aulas, admisiones, tipos de tarea, editores, recursos, entregas y copias |
| [ExamenConnect y Safe Exam Browser](docs/examenconnect-seb.md) | Compilación del cliente, SSH con VM o WSL, vinculación, evidencias y vista previa |
| [Despliegue en VPS](docs/despliegue-vps.md) | Compilación, Podman, Apache, systemd, HTTPS, actualizaciones y verificación |
| [Verificación](docs/verificacion.md) | Pruebas automáticas y comprobaciones antes de un examen |

## Compilar y arrancar en WSL o Linux

Desde la carpeta del `pom.xml` principal, usa JDK 21, Maven, Python 3 y Podman rootless con cgroups v2. El proyecto declara Java 17 como destino de compilación.

```bash
mvn clean verify
chmod +x scripts/*.sh
./scripts/setup-admin.sh
./scripts/build-images.sh
./scripts/start.sh
```

Ejecuta estos pasos como usuario normal. `setup-admin.sh` se usa para la instalación inicial. `build-images.sh` extrae el controlador JDBC del JAR generado. Para usar Redes, ejecuta también `./scripts/setup-network.sh`. Para BBDD y tareas con MySQL, sigue la guía de despliegue.

Abre `http://localhost:8083/aulas` para administrar las aulas. El aula principal también está disponible en `/` y su administración en `/admin/`. Un aula adicional usa `/aula/IDENTIFICADOR/` y `/aula/IDENTIFICADOR/admin/`. En una migración desde una instalación anterior a las aulas, configura una contraseña general propia en el panel central.

## Estructura del proyecto

- `src/` contiene el servidor Java, la interfaz web y las pruebas Maven.
- `examen-connect/` contiene el cliente Java y el lanzador portable de Windows.
- `containers/` contiene las definiciones y scripts de ejecución aislada.
- `scripts/` contiene instaladores, comprobaciones y pruebas de integración.
- `deploy/` contiene las plantillas para Apache y systemd.
- `examples/` contiene ejercicios de ejemplo. `config/` contiene los datos de cada instalación y se mantiene fuera de Git.

El JAR de la aplicación se genera en `target/examen-tareas-3.5.0.jar`. Los paquetes de despliegue pueden incluirlo en `dist/`. El código fuente de GitHub se compila con Maven.

# Verificación de Examen Tareas 3.5.0

## Pruebas de mantenimiento

Desde la carpeta del proyecto, con JDK 17 o superior y Maven, ejecuta `mvn clean verify`. Para la prueba HTTP de aulas, copia el JAR compilado a `dist/examen-tareas-3.5.0.jar` y ejecuta `python3 scripts/test-classrooms-http.py` con el puerto 18095 libre. La prueba utiliza datos temporales. Para los scripts DOM, instala jsdom en un entorno de pruebas y añade su directorio a `NODE_PATH`. Empieza por `scripts/test-classrooms-dom.cjs`, `scripts/test-markdown-dom.cjs` y `scripts/test-multiple-files-dom.cjs`.

## Antes de usarlo en un examen

- En WSL o VPS, ejecuta `scripts/preflight.sh` y prueba con los recursos reales del examen. Comprueba arranque, ejecución, archivos de entrada, límites y limpieza de contenedores. Si usas MySQL, verifica que cada sesión dispone de sus datos y que se limpian conforme al flujo previsto.
- Desde la URL del aula, prueba entrada, borrador, entrega, bloqueo, desbloqueo y descarga. Prueba dos aulas con el mismo nombre de alumno y tareas diferentes. Comprueba los modos que usarás, incluido SEB real si corresponde.
- Prueba una copia y su restauración sobre un aula de prueba. Si usas tareas Java/Python/SQL/Web con varios archivos, comprueba edición, restauración inicial, envío y recuperación. En SQL confirma que se ejecuta el archivo visible. En Web prueba un enlace local entre dos páginas.


## Terminal local

La prueba de integración local comprueba el alta de la tarea, el emparejamiento mediante WebSocket, el intercambio con el terminal, el explorador, el envío de las tres evidencias y la conservación de la entrega si falla un nuevo envío. La prueba usa un agente simulado. La ejecución con el portable de Windows, una VM Linux y el perfil real de Safe Exam Browser debe validarse en el entorno de despliegue.

## Comprobaciones de los recursos iniciales y visores

- En BBDD, desmarca el script inicial, guarda y verifica con un alumno que la base queda vacía. Reactívalo y comprueba que vuelve a cargar el esquema guardado.
- En Redes, repite el procedimiento con una topología reconocible. Comprueba que se conserva al volver a activar el recurso.
- Abre un PDF, un Markdown, un TXT y una imagen de enunciado. Comprueba el visor nativo de PDF y los botones de tamaño de Markdown en el navegador habitual y, si procede, en el perfil SEB del examen.
- Usa `python3 scripts/smoke-local-terminal.py` con Node.js que incluya WebSocket y el JAR en `target/`. Deja libre el puerto 18083.

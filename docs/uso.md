# Uso y administración

## Preparar el aula

1. En `/aulas`, administra las aulas y sus tipos de tarea permitidos. Configura los límites globales de sesiones, ejecuciones y laboratorios.
2. En la administración del aula, crea los grupos y añade los nombres admitidos. Configura tiempos y modo de acceso. **Práctica**, **Examen** y **Examen SEB** son modos del aula. Para el último, prepara y valida el [perfil SEB](examenconnect-seb.md).
3. Crea las tareas. En **Acceso de grupos**, debajo del nombre, marca quién puede ver cada tarea. Los filtros de grupo y tipo se pueden combinar. El filtro por grupo incluye las tareas asignadas a ese grupo y las accesibles para todos.
4. Redacta el enunciado y activa los recursos necesarios. Guarda toda la configuración con **Guardar tarea**, justo debajo de **Recursos opcionales**.
5. Abre admisiones, distribuye la URL del aula y prueba el recorrido con un alumno de prueba antes del examen.

La administración admite importación y exportación CSV. Importa primero los grupos que referencian las tareas. Usa la plantilla de la versión instalada. El CSV transporta campos de la tarea, como el enunciado y el código inicial. Para mover también adjuntos y configuraciones del aula, usa una copia ZIP de aula.

## Tipos de tarea

| Tipo | Qué puede preparar el profesor y qué hace el alumno |
| --- | --- |
| Java | Código inicial, proyecto con varias clases, archivos de datos y BBDD opcional. Se compila el proyecto y se ejecuta la clase principal. |
| Python | Código inicial, archivos de datos, módulos en tareas con varios archivos y BBDD opcional. La entrada del proyecto es `main.py`. |
| BBDD | Editor SQL y base MySQL privada por tarea y sesión. **Script inicial de BBDD** despliega la carga del esquema y datos. Si se desactiva, la base empieza vacía. |
| Web | HTML, CSS y JavaScript, con archivos e imágenes cuando se habilitan. **Visualizar** abre la vista previa del HTML activo. |
| Desarrollo | Tarea de respuesta escrita. |
| Test | Preguntas y opciones configuradas por el profesor. |
| Linux | Laboratorio de terminal en el servidor mediante Podman. Puede partir de un ZIP de trabajo. |
| Redes | Simulador con vista lógica y montaje físico. **Topología inicial** permite preparar un escenario YAML o JSON. |
| Spring | Proyecto Spring MVC y Thymeleaf a partir de un ZIP. Admite BBDD opcional y utiliza turnos y límites de instancias. |
| Terminal local | Terminal SSH a través de ExamenConnect, con editor, explorador, navegador de la VM y evidencias configurables. |

Al desmarcar **Script inicial de BBDD** o **Topología inicial**, la sección de carga se oculta y el archivo guardado queda disponible para reactivarlo. Las tareas anteriores con un archivo inicial lo siguen usando por defecto.

## Editores y recursos

- **Múltiples archivos** está disponible para Java, Python, BBDD y Web. Con código inicial activo puedes preparar hasta nueve archivos adicionales. Los archivos iniciales conservan el nombre y el alumnado puede editar su contenido.
- El engranaje permite ajustar el texto en los editores de la tarea durante la sesión. En Web puedes elegir vista previa **En bloque** o **En línea**. En bloque, arrastra la esquina para cambiar ancho y alto. En línea, arrastra el separador o usa Tab y las flechas. **+**, **−** y **Restablecer** ajustan el zoom.
- En **Apariencia del alumno**, el aula puede fijar tema claro, oscuro o permitir elegir. Con ambos habilitados, la elección en el engranaje dura toda la sesión y se conserva al cambiar de tarea.
- **Activar análisis de código** controla conjuntamente los analizadores Java, Python, Web y SQL. También hay numeración de líneas, resaltado de sintaxis y emparejamiento de símbolos. En HTML se resaltan las etiquetas emparejadas al situarse dentro de ellas o seleccionarlas.
- El enunciado y el glosario admiten Markdown. En **Imágenes y documentos de enunciado** puedes adjuntar PNG, JPEG, WebP, PDF, Markdown y TXT. Límite de 2 MiB por archivo, 50 archivos y 10 MiB de catálogo. Un solo visor flotante permite mover y redimensionar el documento mientras se trabaja. Markdown tiene controles de tamaño de texto y PDF usa el visor nativo del navegador.

## BBDD

Selecciona un fragmento y pulsa **Ejecutar** para ejecutar solo esa selección. Con el cursor en el editor sin selección, se ejecuta el script visible. Restablecer la BBDD recrea la base a partir de la configuración de la tarea, incluido su script si está activado.

Se admiten `INSERT … SELECT`, `CREATE TABLE … AS SELECT` y vistas con seguridad del invocador. **Permitir procedimientos almacenados** habilita `CREATE PROCEDURE`, `CALL` y `DROP PROCEDURE` para la tarea, con parámetros IN, variables locales, IF, WHILE y cursores. Se aceptan las líneas `DELIMITER` para separar la definición y también puede ejecutarse la definición completa por selección. La importación del script inicial utiliza un subconjunto propio.

En un cursor, declara variables, cursor y manejador en ese orden. Usa `DECLARE CONTINUE HANDLER FOR NOT FOUND` para marcar el final y comprueba la marca tras `FETCH`. El límite es de 1.000 iteraciones de WHILE por llamada. Si se alcanza, la ejecución se detiene y las escrituras previas pueden quedar aplicadas.

## Redes

El simulador se prepara con `scripts/setup-network.sh`. Las topologías antiguas conservan los cables directos y se abren con el armario vacío. El montaje físico admite un armario y ocho recorridos de cobre. Para validar el ejercicio, añade un switch y dos PC, monta el switch y completa T01 y T02 en puertos distintos. Asigna `192.168.10.10/24` y `192.168.10.20/24`, prueba el ping y retira un tramo. El montaje se guarda en el borrador y en la entrega.

## Entregas y copias

Prueba entrada, borrador, envío, bloqueo y reapertura autorizada. En la descarga ZIP de entregas seleccionadas se incluyen todas las filas marcadas, aunque un filtro oculte alguna. Los datos de aula, config y entregas son privados.

En `/aulas` puedes duplicar un aula sin entregas, crear otra desde un ZIP o restaurar una existente. Cierra admisiones y sesiones y termina los laboratorios antes de copiar o restaurar. La importación en una existente sustituye sus datos y conserva la identidad y credenciales del destino. Si el ZIP no incluye entregas, el destino queda sin ellas. Reinicia la aplicación tras restaurar el aula principal. Revisa los ajustes SEB tras el traslado.

El ZIP de aula excluye las credenciales de administración, SQL y SMTP. La restauración desde el panel admite hasta 100 MiB comprimidos, 256 MiB extraídos, 10.000 entradas y 64 MiB por archivo. Para una recuperación de la instalación completa, guarda además una copia privada de `config/`, las rutas de datos personalizadas y la configuración del servicio.

# Prueba JPA

Activa Base de datos en una tarea Spring y carga spring-jpa-entidades.zip como proyecto inicial. Sin script SQL, Hibernate crea productos al arrancar. Añade dos productos desde el formulario y compruébalos en Base de datos → Ver datos y en el diagrama. Reinicia y comprueba que siguen allí. Detén y vuelve a solicitar turno; también se conservan. Entrega: solo se envían los archivos, no los registros.

Alternativa: usa spring-jpa-script.zip y carga spring-jpa.sql en Base de datos inicial. Se cargan Teclado y Ratón y Hibernate valida el esquema.

Para comprobar el restablecimiento, detén Spring y cancela solicitudes pendientes. Restablece BBDD: con script reaparecen los datos originales; sin script queda vacía y Hibernate la recreará al volver a iniciar.

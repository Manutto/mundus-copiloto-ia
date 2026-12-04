# Backend Mundus

Java 17 + Spring Boot + PostgreSQL. La instalación completa y las pruebas están
documentadas en [../README.md](../README.md).

`compose.yaml` de esta carpeta inicia únicamente PostgreSQL para desarrollo con
Java fuera de Docker. El `compose.yaml` de la carpeta superior levanta todo el sistema.

La contraseña se recibe por `DB_PASSWORD`. No existe una contraseña predeterminada
en `application.properties`. Las guías de ingesta restantes describen el trabajo
previo; usa el README principal para las rutas y comandos actuales.

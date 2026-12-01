# Datebayo Hub

Datebayo Hub es la reingeniería en JSF del proyecto APF2 Datebayo Streaming para el curso Desarrollo Web Integrado (UTP). Conserva su dominio de catálogo, cuentas/perfiles, clientes y pedidos, y utiliza Facelets, CDI, Resource Bundles, REST, fachadas, DAO/JDBC y PostgreSQL.

Es una demostración académica. No tiene afiliación oficial con las marcas del catálogo, no realiza transferencias y no ejecuta recargas externas.

## Requisitos

- JDK 17.
- Maven 3.9 o posterior.
- PostgreSQL 14 o posterior (PostgreSQL 18 recomendado para las pruebas documentadas).
- IntelliJ IDEA con Maven integrado, si se usa el IDE.
- Puertos libres 5432 para PostgreSQL y 8082 para Jetty.

El proyecto configura Jetty 12.0.41, contexto /datebayo y puerto 8082 en pom.xml. No necesita Payara/GlassFish para ejecutarse localmente.

## Instalación PostgreSQL desde cero

La base de uso general local se llama datebayo_hub. No ejecutes scripts sobre la base original del APF2 ni sobre una base que contenga datos que deban conservarse. Confirma siempre la base activa antes de aplicar una migración.

### Opción A: pgAdmin 4

1. Conéctate al servidor local y abre Query Tool en la base de mantenimiento postgres. Ejecuta database/create_datebayo_hub.sql para crear datebayo_hub.
2. Conéctate a datebayo_hub y ejecuta database/datebayo.sql.
3. Ejecuta en este orden, cada archivo completo y conectado a datebayo_hub:
   - database/migrations/V2_mejoras_comerciales.sql
   - database/migrations/V3_correcciones_catalogo.sql
   - database/migrations/V4_administracion_inventario.sql
4. Antes de V5, crea un respaldo en pgAdmin (clic derecho en la base, Backup, formato Custom), comprueba que finalice correctamente y que el archivo exista. Después aplica:
   - database/migrations/V5_compras_pagos_entregas.sql
   - database/migrations/V6_cancelacion_pedido.sql

El orden refleja las dependencias indicadas en los encabezados de las migraciones: V3 requiere V2; V4 requiere V2 y V3; V5 incorpora pagos/entregas sobre inventario; V6 amplía los estados de pago. La secuencia se revisó estáticamente en los scripts; no se ejecutó en una base durante esta actualización. No se afirma que una instalación recién ejecutada haya sido probada aquí.

### Opción B: psql desde PowerShell

El instalador psql crea datebayo_hub y aplica el esquema base y las migraciones V2–V4. Luego respalda la base y aplica V5 y V6 con psql, en ese orden. Ejecuta desde la raíz del proyecto:

    & 'C:\Program Files\PostgreSQL\18\bin\psql.exe' -U postgres -d postgres -v ON_ERROR_STOP=1 -f database/instalar_datebayo_hub.psql

Antes de V5, crea un respaldo verificado y aplica:

    & 'C:\Program Files\PostgreSQL\18\bin\pg_dump.exe' -U postgres -Fc -d datebayo_hub -f "$env:USERPROFILE\datebayo_hub_pre_v5.dump"
    & 'C:\Program Files\PostgreSQL\18\bin\psql.exe' -U postgres -d datebayo_hub -v ON_ERROR_STOP=1 -f database/migrations/V5_compras_pagos_entregas.sql
    & 'C:\Program Files\PostgreSQL\18\bin\psql.exe' -U postgres -d datebayo_hub -v ON_ERROR_STOP=1 -f database/migrations/V6_cancelacion_pedido.sql

Ajusta la ruta a los ejecutables si PostgreSQL está instalado en otra carpeta. psql pedirá la contraseña del rol local si hace falta; no la pongas en la línea de comandos ni en Git.

### Scripts opcionales y legado

- database/DEMO_DATA.sql agrega datos ficticios de demostración. Úsalo únicamente después de V2–V6 y solo con datebayo_hub_v3_prueba; el propio script valida el nombre de esa base. No hace falta para la instalación general.
- database/DEMO_STOCK_ELIGIBILITY.sql también es específico de la base de prueba.
- V7_portadas_comerciales.sql y su rollback no forman parte de la instalación general; solo se aplican bajo sus guardas para la base de prueba.
- database/migrations/001-datebayo-hub.sql es para una instalación anterior del esquema JSF que todavía no tuviera solicitudes gaming. No es una migración de la base nueva.
- No ejecutes una secuencia completa sobre una base ya migrada. Comprueba qué versión tiene y aplica solo las migraciones pendientes tras respaldar.

## Configuración privada de PostgreSQL

El repositorio incluye src/main/resources/config.local.properties.example sin contraseñas. Cópialo como archivo local ignorado y agrega la contraseña únicamente en ese archivo:

    Copy-Item .\src\main\resources\config.local.properties.example .\src\main\resources\config.local.properties
    notepad .\src\main\resources\config.local.properties

Configura la URL, usuario y contraseña de tu servidor local. Para una BD nueva, la URL usa datebayo_hub; para una prueba aislada, usa datebayo_hub_v3_prueba. No compartas ese archivo. src/main/resources/config.properties es local y está excluido del repositorio.

La clave AES-GCM de inventario se gestiona en el perfil privado del usuario. No la copies al proyecto ni a Git.

## Token privado TMDB

El módulo Descubre qué ver consume TMDB desde Java y muestra resultados en la vista JSF. La credencial no forma parte del repositorio. En Windows, el archivo privado es:

    %USERPROFILE%\.datebayo\config.properties

Dentro del archivo local agrega estas propiedades, sustituyendo el marcador por tu token de lectura privado:

    TMDB_READ_TOKEN=<token privado>
    datebayo.tmdb.enabled=true

No incluyas el token en ningún archivo versionado del proyecto, capturas, consola o documentación. Su único archivo permitido es el archivo privado de perfil indicado arriba. AppConfig también admite la variable de entorno TMDB_READ_TOKEN y la propiedad JVM -DTMDB_READ_TOKEN; estas fuentes pueden prevalecer sobre el archivo. Reinicia Jetty después de modificar la configuración efectiva.

Si no hay token configurado, el resto de la aplicación puede ejecutarse y el módulo informa que la integración no está configurada. Los avisos de timeout, conexión, autorización, límite de consultas, respuesta inválida y sin resultados se muestran mediante mensajes de la interfaz. En esta actualización Jetty no estaba activo, por lo que no se hizo una llamada real nueva a TMDB. El propietario reporta que ya comprobó búsquedas reales de películas, sinopsis, imágenes y proveedores disponibles.

## Ejecutar desde IntelliJ IDEA

1. Abre la carpeta del proyecto en IntelliJ.
2. Confirma que el IDE usa JDK 17+ y su Maven integrado.
3. Configura localmente PostgreSQL mediante config.local.properties y confirma que el servicio PostgreSQL escucha en 5432.
4. Abre Terminal en IntelliJ, situada en la raíz del proyecto, y ejecuta:

       mvn clean jetty:run

5. Abre http://localhost:8082/datebayo/.

Para detener Jetty usa Ctrl+C en la terminal donde se inició. No hace falta cambiar el contexto ni el puerto.

## Verificaciones

- Pruebas automatizadas dirigidas de API y bundles (sin token ni PostgreSQL):

      mvn -Dtest=TmdbServiceTest,DiscoveryBeanTest,ResourceBundleParityTest test

- Verificación Maven del proyecto:

      mvn clean verify

- Ejecución local con base de datos:

      mvn clean jetty:run

Las pruebas de API con fixtures no equivalen a una consulta real de TMDB. Las pruebas que requieren base de datos necesitan una PostgreSQL ya configurada; no uses información real.

## Para el docente

Para ejecutar el proyecto, instala los requisitos, aplica el esquema y migraciones en el orden anterior, configura una base local, y ejecuta mvn clean jetty:run desde IntelliJ o su terminal. El navegador usa http://localhost:8082/datebayo/. La base general contiene datos semilla académicos; DEMO_DATA es opcional y está limitado a datebayo_hub_v3_prueba. Solicita al titular las credenciales ficticias de acceso por un canal privado; este repositorio no publica contraseñas.

La integración TMDB es opcional para la ejecución y requiere el token privado de quien haga la demostración. No se deben simular resultados si la API no está disponible.

## GitHub y privacidad

Antes de publicar, revisa el contenido del commit inicial en GitHub Desktop. No subas config.properties, archivos locales, claves, tokens, contraseñas, QR de pago, comprobantes, dumps ni ZIPs. El archivo .gitignore excluye estos elementos. No se ha configurado remoto ni publicado el repositorio.
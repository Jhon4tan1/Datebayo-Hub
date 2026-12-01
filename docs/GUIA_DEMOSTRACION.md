# Guía de demostración académica — Datebayo Hub

## Preparación

1. Abrir en IntelliJ la carpeta local del proyecto.
2. Usar JDK 17+, el Maven integrado y PostgreSQL configurado localmente.
3. Crear datebayo_hub con la secuencia README. Antes de V5, verificar un respaldo.
4. Configurar PostgreSQL en el archivo local ignorado y TMDB, si se demostrará, en %USERPROFILE%\\.datebayo\\config.properties. Nunca proyectar esos archivos ni sus valores.
5. Ejecutar desde la terminal de IntelliJ en la raíz:

       mvn clean jetty:run

6. Abrir http://localhost:8082/datebayo/. Preparar cuentas ficticias; el repositorio no distribuye contraseñas.
7. No abrir banca, correos, QR personales, comprobantes o carpetas privadas en la pantalla.

## Recorrido sugerido (8–10 minutos)

### 1. Continuidad APF2
Mostrar Datebayo Hub y MIGRACION_APF2.md. Explicar que mantiene el dominio Datebayo Streaming y migra sus vistas a Facelets.

### 2. Facelets
Abrir admin/catalogo.xhtml y layout.xhtml. Mostrar ui:composition, secciones compartidas y cómo pedidos admin/empleado reutilizan un fragmento.

### 3. Resource Bundles
Cambiar entre español e inglés en la misma vista. Mostrar faces-config.xml y los bundles. En Descubre qué ver, señalar el aviso oficial TMDB traducido con la clave discovery.legal.notice.

### 4. EL, Managed Beans y CRUD
Entrar como administrador ficticio. Si la base local está preparada, crear un producto con nombre DEMO Sustentación — no vendible y estado borrador. Consultarlo y cambiar un campo comercial. No usar ni alterar historial. Al terminar, borrarlo solo si el DAO permite borrado seguro; de lo contrario, dejarlo como borrador temporal.

### 5. Inventario
Mostrar datos ficticios y explicar que cada tipo de unidad tiene campos apropiados; las credenciales se cifran en servidor. No mostrar códigos o cuentas privadas.

### 6. REST y TMDB
Abrir /datebayo/api/v1/productos para mostrar JSON. En el dashboard explicar fetch y response.json() para estadísticas protegidas. Abrir Descubre qué ver si el servicio está configurado: búsqueda, filtro, detalle, plataformas PE y el caso de “sin resultados”. Si TMDB no responde, mostrar el mensaje de error y explicar que la API no está disponible; no reemplazarlo con fixtures presentados como resultados reales.

El propietario reportó haber comprobado TMDB en vivo desde IntelliJ. La revisión actual no repitió esa solicitud porque Jetty no estaba en ejecución.

### 7. Cierre
Aclarar que la base es de demostración, pagos son validados manualmente y no se hicieron transferencias. Indicar que falta publicar el remoto GitHub y sustentar formalmente.

## Evitar durante la defensa

No ejecutar SQL en una base original; no publicar configuración, credenciales, QR o comprobantes; no hacer transacciones reales; no borrar ventas para limpiar la pantalla; no afirmar resultados live cuando se mostró un fixture o caché de prueba.

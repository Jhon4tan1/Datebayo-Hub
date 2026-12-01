# Datebayo Hub — Catálogo V3

## Cambios incluidos

- Reemplaza los 45 SVG heredados basados principalmente en degradados y nombres por artes locales ilustrados. Los servicios conocidos incorporan marcas vectoriales cuando hay un icono disponible; el resto usa una ilustración original del servicio o de su categoría. Se agregan cuatro artes de categoría para los productos heredados que no se puedan asociar a una marca de forma segura.
- Elimina las etiquetas duplicadas sobre la imagen. La categoría aparece una sola vez en el cuerpo de la tarjeta y se agrupa por sinónimos normalizados en la misma vista Facelets.
- Define descripciones comerciales individuales para los 45 SKU V2. Los avisos de validación y suministro van a `producto.notas_admin`, que solo se muestra en el panel administrador.
- El panel administrador permite cambiar el arte de una lista local, descripción, división, categoría, precio, estado y stock. Distingue “inventario de demostración” de “inventario comercial”; no convierte el stock existente en stock de venta.
- `StoreBean`, `CatalogDAO`, el detalle y el flujo de compra ocultan o bloquean IDs que estén en la tabla de alias.
- La portada conserva solo el aviso legal de propiedad de marcas y falta de afiliación; se retiró el prefijo de “proyecto académico”. La tienda conserva la identificación `DEMO`. Si no responde la API de cambio, aparece un mensaje breve y localizado sobre el tipo de cambio; no indica un fallo de compra ni de pago.

## Migración PostgreSQL

Ejecuta `database/migrations/V3_correcciones_catalogo.sql` en la base V2 `datebayo_hub`. No vuelvas a ejecutar el SQL inicial sobre una base que ya tiene datos. La migración está escrita para PostgreSQL 14+ y usa una transacción.

La migración:

1. Añade `producto.notas_admin` e `inventario.es_demo` y copia a este último la clasificación que ya tiene cada producto.
2. Registra categorías repetidas o equivalentes en `categoria_alias_catalogo_v3` con un snapshot JSONB; reasigna el `id_categoria` del producto a la categoría canónica, sin borrar filas de categoría.
3. Registra nombres de producto duplicados normalizados en `producto_alias_catalogo_v3`, con el snapshot JSONB original. Los registros conservan sus IDs, precios, inventarios, ventas y referencias históricas. El catálogo muestra únicamente el canónico y el checkout rechaza un ID alias.
4. Guarda en `producto_precio_snapshot_catalogo_v3` el precio previo del canónico YouTube Premium cuando cambie. El precio visible del `DH-15` queda en **S/ 7.00**, como confirmó el usuario. El precio del duplicado se conserva en el registro y en su snapshot.
5. Actualiza las descripciones y los artes de los SKU V2. Los productos heredados se asignan por nombre o división y reciben un texto limpio y un arte local de categoría como último recurso.

No elimina productos, ventas, inventarios ni categorías. No reescribe las FKs de `detalle_venta`. El SQL no se ejecutó contra la base real del usuario durante esta entrega; respalda `datebayo_hub` antes de aplicarlo.

## Recursos visuales y marcas

Las imágenes del catálogo se sirven desde `src/main/webapp/resources/images/`; no dependen de CDN ni descargan imágenes durante la navegación. Los iconos de marca incluidos proceden de [Simple Icons](https://github.com/simple-icons/simple-icons); el proyecto declara CC0 en su [licencia](https://github.com/simple-icons/simple-icons/blob/develop/LICENSE.md?plain=1). La [declaración de Simple Icons](https://github.com/simple-icons/simple-icons/blob/develop/DISCLAIMER.md?plain=1) aclara que el uso de sus archivos no reemplaza los derechos de cada marca. Datebayo Hub no está afiliado ni respaldado por los titulares de esas marcas.

Las ilustraciones originales de categoría no pretenden ser logotipos oficiales. Si un producto heredado no coincide con una marca conocida, el administrador puede elegir otro arte local desde el selector del catálogo.

## Límites de verificación

- `mvn clean verify -DskipTests` y `mvn clean test-compile` terminaron **BUILD SUCCESS** en copias temporales; se generó el WAR y el runner offline pasó 8 comprobaciones. `mvn clean verify` no pudo resolver el proveedor Surefire porque el entorno bloquea escritura en `.m2`.
- Jetty 12.0.41 inició en `/datebayo` sobre 8082 en una copia temporal. El Jetty 8081 del usuario se dejó activo. La recuperación de vistas vencidas se probó a nivel de filtro; las acciones CRUD con PostgreSQL siguen pendientes.
- La migración no se ejecutó contra la base activa ni se comprobó sobre las 52 filas reales.
- La revisión del arte local no prueba el aspecto final de las tarjetas con la base real. La cuadrícula completa en navegador debe revisarse después de aplicar V3 y conectar `datebayo_hub`.

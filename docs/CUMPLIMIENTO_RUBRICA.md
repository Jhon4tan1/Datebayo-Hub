# Cumplimiento de la consigna y la rúbrica

## Corte actualizado — 29 de noviembre de 2026

Esta sección documenta evidencia ejecutada después de las notas históricas de Stage 2/3 que aparecen abajo. No asigna una nota ni certifica nivel Excelente; publicación en GitHub y sustentación en vivo siguen dependiendo del estudiante.

| Criterio oficial (4 puntos) | Evidencia actual | Lo que aún falta para afirmar dominio Excelente |
|---|---|---|
| Facelets | La plantilla y vistas actuales se sirven por Jetty. El formulario de inventario único se cambió por selección Ajax y su POST JSF real fue aceptado para seis códigos de producto. | Revisión/captura visual final con varios roles y tamaños móviles. |
| Resource Bundles | La misma vista de inventario se recorrió por JSF en ES, EN, PT, FR e IT. Las nuevas claves se comprobaron en los cinco bundles; no hubo marcadores de traducción sin resolver. | Mantener la sincronización con nuevas claves y demostrar el selector durante la sustentación. |
| Expression Language y Managed Beans | Se validaron sesión de administrador/cliente, propiedades EL y acción JSF de inventario; datos ficticios persistieron en PostgreSQL y el stock se reflejó en catálogo administrativo y tienda. El DAO valida tipos y cantidades en servidor. | Completar una grabación/guion de demostración y recorrer manualmente las vistas visuales fuera del alcance de esta prueba. |
| Integración API REST | Para cada alta, `GET /api/v1/productos/{id}` devolvió JSON con el mismo stock que PostgreSQL; Stage 2 ejercitó catálogo, detalle 404 y permisos REST. La compra Stage 3 sigue aprobada. | La tasa externa no se fuerza a éxito cuando el proveedor no está disponible; mostrar también el fallback en sustentación. |
| Reingeniería, GitHub y sustentación | Continuidad desde APF2, CRUD y documentación de migración conservados. `Stage2DatabaseAcceptanceTest` (1), `Stage3PurchaseAcceptanceTest` (1) y `Stage3InventoryFormAcceptanceTest` (2) pasaron en una misma corrida funcional, con PostgreSQL 18.6 y Jetty 8082. `mvn clean verify` terminó con 22 pruebas, 19 aprobadas, 0 fallidas, 0 errores y 3 omisiones opt-in. | El repositorio público aún no se publicó desde esta tarea y la sustentación oral no se ha realizado. Deben completarse por el titular y demostrarse en vivo. |

### Alcance funcional del inventario comprobado

- Un solo formulario de alta obtiene el código de tipo de producto desde la consulta administrativa. Muestra correo/contraseña para `SUSCRIPCION` y `CUENTA_COMPLETA`; correo, contraseña, nombre de perfil y PIN opcional para `CUENTA_PERFIL`; cantidad para `RECARGA`; y código para `LICENCIA_DIGITAL` o `TARJETA_DIGITAL`.
- La aceptación HTTP/JSF insertó únicamente productos, usuarios, credenciales y cantidades ficticias. Comprobó los cambios en SQL, catálogo administrativo, JSON REST y la tienda, y eliminó esos fixtures al final.
- Se confirmó que la suscripción se puede abastecer como cuenta completa, cifrada con AES-GCM. El checkout reserva unidades `SUSCRIPCION` con el mismo camino de entrega de cuentas/códigos para evitar que la existencia visible pueda venderse sin unidad asignada.
- La aceptación Stage 2 también compró una suscripción ficticia, aprobó el pago, asignó la unidad y verificó que el perfil del cliente reciba correo y contraseña decodificados después de AES-GCM.
- No se agregaron transferencias reales, proveedores de recarga, datos de clientes reales ni claves al código. PostgreSQL `datebayo_hub` no fue consultada ni modificada durante estas pruebas.

## Fuente y prioridad

La fuente de los criterios académicos es `Consigna_Proyecto_Final_DWI.docx` del docente. Este archivo traduce esos criterios a evidencias del proyecto; el prompt del propietario aporta dirección de marca, rediseño y alcance técnico, pero no se presenta como requisito añadido por el docente.

La rúbrica tiene cinco criterios de 4 puntos cada uno (20 puntos en total):

| Criterio oficial | Evidencia prevista en Datebayo Hub | Estado de código | Evidencia de ejecución |
|---|---|---|---|
| 1. Uso de plantilla maestra Facelets y reutilización | `/WEB-INF/templates/layout.xhtml` contiene estructura, navegación, mensajes y pie; las páginas usan `ui:composition`/`ui:define`; `navbar`, `footer`, `pageheader` y `orders` son fragmentos compartidos. | Implementado en fuentes. | Portada renderizada por Jetty (HTTP 200) y revisada visualmente. Revisar las vistas restantes durante el recorrido por roles. |
| 2. Resource Bundles español/inglés en tiempo de ejecución | `faces-config.xml` registra `i18n.messages`; `LocaleBean` cambia el `Locale` en sesión; los cinco bundles contienen 403 claves sincronizadas. | Los cinco `ResourceBundle` cargaron con Java; el test de paridad confirmó claves iguales, etiquetas distintas y parámetros MessageFormat. | La navegación JSF actual de los cinco idiomas y las validaciones en formularios aún necesitan una revisión completa en navegador. |
| 3. Expression Language y Managed Beans | Vistas Facelets enlazan propiedades/acciones con beans CDI/JSF en `web/bean`; hay scopes de sesión, vista y petición según el ciclo de vida. | Implementado en fuentes. | Se observó EL de portada y navegación. Login, filtros AJAX, CRUD, carrito y checkout requieren PostgreSQL activo y prueba manual. |
| 4. Integración REST y tratamiento de JSON/respuestas/errores | `ExchangeRateService` consume la tasa USD/PEN como JSON mediante `HttpJson`; `CatalogResource` y `StatsResource` exponen JSON propio, con estadísticas protegidas. No hay búsqueda externa de identidad por DNI. | Jersey inicializó en la revisión previa. La tienda V2 activa mostró su catálogo; las respuestas REST con datos de esta versión no se verificaron aquí. | Falta comprobar JSON de catálogo, detalle/404, permisos 401/403/200 y respuesta/fallback de tipo de cambio. |
| 5. Reingeniería desde JSP, mejoras visibles, CRUD, repositorio y sustentación | `docs/MIGRACION_APF2.md` cruza las 15 JSP del APF2 con vistas Facelets; CRUD está en catálogo/clientes/empleados/promociones; esta guía y README apoyan la defensa. | Reingeniería y documentación localizadas; falta publicar el repositorio público que exige la consigna. | Jetty sirvió la portada y los recursos visuales. Las operaciones CRUD requieren BD; el titular debe publicar/revisar el repo y sustentar el recorrido. No se publicó desde este trabajo. |

## Evidencia técnica por criterio

### 1. Facelets

- Plantilla maestra: `src/main/webapp/WEB-INF/templates/layout.xhtml`.
- Fragmentos: `src/main/webapp/WEB-INF/includes/`.
- Vistas: `src/main/webapp/{inicio,index,cliente,admin,empleado}/*.xhtml`.
- `admin/pedidos.xhtml` y `empleado/pedidos.xhtml` reutilizan `includes/orders.xhtml`.

### 2. Idiomas

- Bundle: `src/main/resources/i18n/messages*.properties`.
- Configuración: `src/main/webapp/WEB-INF/faces-config.xml`.
- Cambio en sesión: `src/main/java/com/utp/web/bean/LocaleBean.java`.
- Idiomas: español (`es`, predeterminado), inglés (`en`), portugués brasileño (`pt`), francés (`fr`) e italiano (`it`); todas las claves deben mantenerse sincronizadas en los cinco archivos.
- No traducir identificadores de estado guardados en PostgreSQL; se traducen al presentar la interfaz.

### 3. EL y beans

Ejemplos para la exposición:

- `#{loginBean.login}` y `#{authBean.admin}` en la autenticación/navegación.
- `#{storeBean.products}` y `f:ajax` en tienda.
- `#{cartBean.add(p.idProduct)}` y `#{checkoutBean.confirm}` en compra.
- `#{catalogAdminBean.save}` en CRUD.

### 4. REST

- Externa: cambio USD/PEN; lectura JSON con `HttpJson`, caché diaria y fallback si existe una tasa previa. Se muestra atribución al proveedor.
- No se integró una API de DNI: no se verificó una fuente gratuita con autorización suficiente. El registro continúa manual y valida el formato localmente.
- Interna: `GET /api/v1/productos`, `GET /api/v1/productos/{id}` y `GET /api/v1/admin/estadisticas`.
- Las estadísticas requieren una sesión con rol `ADMIN`; la ruta del tipo de cambio no reexpone datos del proveedor.

### 5. CRUD, continuidad y sustentación

- Se conserva Datebayo Streaming como antecedente APF2 y se evoluciona la marca a Datebayo Hub.
- Las tablas, nombres y paquetes siguen siendo compatibles con los DAOs activos del proyecto JSF; la migración de nuevas solicitudes gaming está en `database/migrations/001-datebayo-hub.sql`.
- Al eliminar un producto, se hace borrado físico solo si no tiene venta ni cuenta relacionada; si ya existe historial, se pausa.
- La integración de pagos es manual: se guarda comprobante y el personal valida. No se afirma que exista pasarela de cobro.
- La solicitud de top-up es manual y queda registrada; la aplicación no dice que ejecute una recarga externa.

## Límites de cierre

El código y la documentación no sustituyen la demostración en vivo ni la publicación del repositorio requerida en la consigna. La tabla de verificación del README distingue compilación, inicio del servidor, smoke tests de bundles y SQL aislado. Un método DAO presente no es evidencia de CRUD; la revisión por rol y persistencia debe respaldarse con operaciones observadas en PostgreSQL y en las vistas.

## Evidencia incremental V3 — 26 de noviembre de 2026

- **Facelets (4):** tienda y detalle usan las mismas vistas XHTML; etiquetas de categoría y demo son únicas y localizadas. La compilación pasó; no se revisó la tienda conectada a las 52 filas en navegador.
- **Resource Bundles (4):** los cinco archivos es/en/pt/fr/it contienen las mismas 403 claves tras los cambios V3; el selector y los mensajes todavía deben probarse en ejecución.
- **EL y Managed Beans (4):** el bean de tienda agrupa sinónimos de categoría; el bean CRUD valida imágenes locales y guarda stock/notas. Compilar no demuestra las operaciones CRUD: falta ejecutarlas contra PostgreSQL real.
- **API REST (4):** catálogo/detalle siguen usando `CatalogDAO`; el DAO filtra aliases y el checkout bloquea IDs alias. El arranque registró Jersey, pero no se verificaron respuestas HTTP con datos ni códigos de error.
- **Reingeniería y sustentación (4):** migración V3 documentada, aditiva, sin eliminar productos ni modificar referencias de venta. No se ejecutó en la base del usuario ni se publicó GitHub; la sustentación debe mostrar respaldo, migración, catálogo y operaciones observadas.

La revisión crítica detectó que `ViewExpiredException` reenviaba a `index.xhtml`, haciendo que una acción con estado JSF vencido pareciera una salida al login. `AuthFilter` ahora intercepta ese despacho de error y devuelve un GET limpio a la página original cuando la sesión y el rol siguen vigentes; se añadieron dos pruebas.

`mvn clean verify -DskipTests` terminó **BUILD SUCCESS** en una copia temporal: compiló 88 fuentes principales, 5 fuentes de prueba y generó el WAR. `mvn clean test-compile` también terminó **BUILD SUCCESS**; 8 comprobaciones offline pasaron. `mvn clean verify` no completó porque el entorno no puede escribir el proveedor Surefire en `.m2`; esto no se reporta como `BUILD SUCCESS`. Jetty 12.0.41 inició en `/datebayo` sobre el puerto 8082 de una copia temporal; el servicio de prueba se detuvo al terminar y la V2 activa en 8081 permanece intacta. La migración y las operaciones contra PostgreSQL, las respuestas REST con datos y la inspección visual completa del catálogo V3 siguen pendientes. No se afirma nivel Excelente ni puntaje hasta reunir esas evidencias.

## Evidencia funcional actualizada — 28 de noviembre de 2026

Este apartado actualiza las notas históricas anteriores que marcaban pendientes las rutas de Stage 2. No asigna puntos ni afirma que el repositorio público o la sustentación estén completados.

- **Facelets y páginas por rol:** inicio/tienda y páginas de administración, empleado y cliente respondieron por HTTP; login y cambios de idioma se enviaron como POST JSF con cookies y ViewState. No se hizo una captura/revisión visual nueva en tamaños de escritorio y móvil.
- **Resource Bundles:** cambio de locale por JSF ES/EN/PT/FR/IT, además de prueba Maven de paridad de claves. El recorrido no detectó mensajes de traducción sin resolver en las vistas comprobadas.
- **EL/Managed Beans y persistencia:** sesión, permisos y revocación de sesión anterior se probaron vía HTTP/DAO contra PostgreSQL 18.6 en la base de prueba. Se verificó CRUD de catálogo, límites/estado, inventario, empleados, clientes, campañas/cupons y el flujo local de compra/entrega. En el corte del 28/11 aún no todas las acciones administrativas se automatizaban desde JSF; el formulario de inventario dinámico sí se probó mediante Ajax y POST JSF en la aceptación del 29/11.
- **REST:** catálogo JSON, detalle inexistente, imágenes (24/24 HTTP 200) y estadísticas con 401/403/200 según rol. El proveedor externo de tasa no se sometió a una llamada de red en esta prueba.
- **Reingeniería/sustentación:** Maven `clean verify` quedó en BUILD SUCCESS (16 pruebas, 15 aprobadas y una aceptación de BD omitida por defecto). La aceptación Stage 2 habilitada aparte pasó 1/1 contra `datebayo_hub_v3_prueba`; el repositorio aún no se publicó desde esta tarea.
- **Límites:** Jetty registra advertencias de anotaciones duplicadas, integración servlet/CDI del contenedor y WADL/JAXB. No bloquearon páginas JSF, autenticación/roles ni rutas REST comprobadas. No se probaron pagos externos ni QR/PDF/API DNI; corresponden a etapa 3.

## Evidencia funcional actualizada — 30 de noviembre de 2026

Este corte actualiza la evidencia histórica de los puntos anteriores. La prueba se hizo sobre `C:\java\Desarrolloweb\datebayo-v3-work`, puerto 8082, y exclusivamente `datebayo_hub_v3_prueba`. No se tocó la base original ni se afirma un puntaje final.

| Criterio (4 puntos) | Evidencia ejecutada en este corte | Pendiente para aspirar a Excelente |
|---|---|---|
| Facelets | Formularios JSF reales por HTTP y ViewState para el catálogo, búsqueda/edición, inventario dinámico, carrito, checkout, pedidos, revisión y perfil. HTTP 200 después de reiniciar Jetty. | Inspección visual manual completa en escritorio y móvil y evidencia nueva para la sustentación. |
| Resource Bundles | Se recorrieron ES/EN/PT/FR/IT con JSF; claves/paridad y campos dinámicos de inventario pasaron pruebas. El mensaje nuevo de reactivación se tradujo en los seis archivos existentes. | Mantener la misma revisión visual de todas las vistas y mensajes secundarios por idioma. |
| EL y Managed Beans | Sesiones y permisos de administrador/empleado/cliente; crear/editar producto con stock preservado; alta de perfiles/cuenta completa/recarga/licencia/tarjeta; pausa, reactivación elegible, carrito, cupones, pago demo, validación, entrega, rechazo/cancelación y consulta del pedido. Persistencia confirmada en PostgreSQL. | No hay funcionalidad de este corte pendiente en los flujos ejercitados; queda el recorrido visual integral del producto. |
| REST, JSON y errores | Endpoint de catálogo respondió HTTP 200 con 23 registros tras limpieza; ruta de detalle/404, recursos de imagen y permisos de estadísticas se ejercitaron en la aceptación. Errores de API tienen cobertura unitaria; no se integró proveedor DNI. | Repetir una prueba de falla real del proveedor externo de cambio de divisa si se requiere evidencia de red en vivo. |
| Reingeniería, GitHub y sustentación | Migración aditiva protegida por respaldo; aceptación completa después de `clean jetty:run`; README/progreso/rúbrica documentan continuidad y límites. | Publicación y revisión del repositorio GitHub por el titular, preparar capturas limpias y presentar en vivo. |

### Conteo reproducible y control de stock

Después de limpiar el producto temporal del test, la consulta DAO respaldada por PostgreSQL devolvió 23 productos publicados, 16 comprables y 3 agotados: 12 perfiles, 3 suscripciones y 1 recarga demo. El checkout compró también fixtures de cuenta completa, licencia y tarjeta, pero esos tipos no están publicados en el catálogo persistente actual. No se afirma que sean productos demo persistentes disponibles.

ChatGPT DH-37 conserva una cantidad agregada de una unidad, pero la consulta SQL confirmó cero unidades digitales demo disponibles; el producto está pausado, sin bandera demo ni verificación comercial. La acción JSF de reactivación muestra el requisito, mantiene el estado y no cambia stock. La misma acción sí pausa y reactiva por JSF una suscripción elegible con unidad demo.

### Resultados de pruebas

- `mvn clean verify`: BUILD SUCCESS — 24 pruebas, 0 fallas, 0 errores, 4 aceptaciones opt-in omitidas por configuración predeterminada.
- Aceptaciones opt-in después de reiniciar Jetty: BUILD SUCCESS — 5 pruebas, 0 fallas, 0 errores, 0 omitidas. Comprenden catálogo, roles/REST, seis formularios de inventario, límites del carrito, compras de tipos digitales y recarga, pagos y entrega ficticios, rechazo/cancelación y persistencia.
- `mvn clean jetty:run`: Jetty 12.0.41, contexto `/datebayo`, puerto 8082; `/datebayo/` y `/datebayo/api/v1/productos` respondieron HTTP 200 tras el reinicio.
- Respaldo verificado antes de aplicar la migración incremental: `[respaldo local; ruta omitida]`.

Estos resultados prueban los recorridos enumerados; no certifican la publicación del repositorio, la inspección visual completa ni una calificación Excelente. El detalle de causa, archivos y límites queda en `PROGRESO.md`.

## Evidencia de integración REST — módulo TMDB

**Implementación:** consumo HTTP GET desde Java con Authorization Bearer, parseo JSON con Jackson y DTO; DiscoveryBean presenta datos en una vista JSF/Facelets mediante EL. La vista permite búsqueda de películas, series y anime, populares, páginas, detalles y disponibilidad regional PE. Los errores se traducen mediante Resource Bundles para los cinco idiomas. Se añade una prueba del adaptador contra un servidor HTTP local que valida Bearer, descarte de personas, portadas y aislamiento de disponibilidad PE sin tocar PostgreSQL.

**Verificación pendiente:** no se declaran aprobadas autenticación, búsquedas ni disponibilidad reales antes de probar contra TMDB con el token privado y observar la interfaz. Los resultados de Maven se consignarán tras su ejecución.

**Licencia:** el módulo es académico, de solo lectura, desactivable e independiente del comercio; muestra créditos de TMDB/JustWatch y el aviso oficial. Antes de publicar o usarlo comercialmente, confirmar las condiciones de TMDB.


### Ejecución comprobada del módulo TMDB — 30/11/2026

- Compilación y verificación dirigida: mvn -Dtest=TmdbServiceTest,ResourceBundleParityTest verify terminó en BUILD SUCCESS (5/5 pruebas aprobadas).
- Empaquetado: mvn -DskipTests package terminó en BUILD SUCCESS y produjo target/datebayo-hub.war.
- El test de bundles recorre claves realmente referenciadas por XHTML/Java, compara las seis bases de mensajes y comprueba claves duplicadas. El test del servicio utiliza fixtures HTTP locales.
- No se comprobó autenticación ni datos en vivo de TMDB: la revisión de configuración detectó el archivo esperado, pero no un valor no vacío de TMDB_READ_TOKEN; el proceso tampoco tenía esa variable. Jetty no estaba en escucha en 8082. Por eso la revisión visual y el resultado real de proveedores de Perú quedan pendientes.
- Estado de rúbrica API REST: arquitectura, Bearer/JSON, DTO, bean JSF, bundles y pruebas de contrato están comprobados a nivel de código/build. No registrar el criterio como validación funcional completa/Excelente hasta ejecutar el módulo con una credencial vigente y observar una respuesta real.
- Sin interacción con PostgreSQL, sin migraciones, sin escrituras a datos personales/de demostración y sin modificaciones al catálogo comercial.


### Revisión posterior: configuración efectiva y comprobación live

El código ahora consulta user.home y USERPROFILE en Windows, además de evitar el carácter BOM de UTF-8 al cargar el archivo privado. La inspección local, sin leer ni mostrar valores, encontró que el archivo esperado solo declara las tres claves de conexión PostgreSQL y carece de TMDB_READ_TOKEN. También se comprobó que la ruta literal %USERPROFILE%.datebayo\config.properties no existe; la barra correcta va antes de .datebayo.

La verificación dirigida posterior pasó 5/5 y empaquetó el WAR. El smoke test contra la configuración efectiva falló antes de abrir conexión HTTP por falta de una credencial no vacía; por eso el uso real de la API y la representación visual en navegador siguen sin comprobarse. No se ha calificado el criterio de API como prueba en vivo completa. No se inició Jetty ni se tocó PostgreSQL.
### Actualización de auditoría — 1 de diciembre de 2026

El propietario confirma que ya comprobó búsquedas reales de películas, sinopsis, portadas y plataformas en Perú desde IntelliJ. En esta revisión se comprobó que Jetty 8082 y PostgreSQL 5432 no estaban escuchando; no se inició ningún servicio y no se repitió una llamada live. La limitación del registro anterior se conserva como histórica y no invalida el resultado comunicado por el propietario.

La revisión de código encontró y corrigió que errores de proveedores/géneros podían perderse al completarse otra búsqueda. Se añadieron pruebas dirigidas de fixtures para respuestas vacías, límite HTTP 429, errores de metadatos y errores de consulta. Estas pruebas no consumen TMDB real ni PostgreSQL.

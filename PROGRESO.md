# Progreso — Datebayo Hub

**Corte:** 29 de noviembre de 2026.  
**Regla de evidencia:** se separa lo implementado de lo que sí llegó a ejecutarse; los flujos no comprobados no se presentan como terminados.

## Datos de demostración y cierre de QR (29 de noviembre de 2026)

- Se creó y aplicó [`database/DEMO_DATA.sql`](database/DEMO_DATA.sql) exclusivamente en `datebayo_hub_v3_prueba` (PostgreSQL 18.6). El script es transaccional, exige el nombre exacto de la base, no usa `TRUNCATE` ni `DELETE` y no toca `configuracion_pago`. Una pasada completa de ensayo terminó en `ROLLBACK`; la aplicación real se hizo después de terminar las pruebas funcionales. Una segunda pasada de ensayo confirmó que no duplica ni elimina los registros ya sembrados.
- Seed confirmado: 20 clientes sintéticos `.invalid`; 50 pedidos (10 entregados, 10 pendientes de validación, 10 en proceso, 10 observados/rechazados y 10 cancelados); 50 pagos y comprobantes de aviso; 50 solicitudes gaming; 7 cupones nuevos (3 vigentes, 2 vencidos y 2 inactivos); y 101 movimientos de inventario. Todos los pedidos tienen fechas dentro de los últimos 30 días y referencias `DEMO_DATA_SIN_PAGO_REAL_*`.
- Se conservaron los 7 usuarios y 2 empleados que existían antes; se agregaron los 20 clientes sin sobrescribir usuarios. Se conservaron las 6 filas de cupones previas; el total ahora es 13. Las cuatro filas de configuración de pagos permanecen y no se exponen datos bancarios ni imágenes QR en el SQL o la documentación.
- Se respetó el inventario previo: Netflix Completa (`DH-02`) conserva 3 unidades y YouTube Familiar (`DH-16`) 2. Los productos con perfiles recibieron 36 perfiles ficticios en 12 cuentas sintéticas; dos productos de perfil se dejaron agotados. Las suscripciones `DH-37` a `DH-40` recibieron una unidad ficticia cada una y `DH-41` quedó agotada. Las tarjetas `DH-27` a `DH-30` recibieron un código ficticio cada una; `DH-45` conservó sus 2 unidades previas. Para los 50 pedidos ficticios de `DH-21` se agregó stock en forma aditiva y los estados dejaron 22 disponibles y 20 reservadas; no se ejecutó ninguna recarga externa.
- Tras aplicar el seed, la auditoría agrupada encontró 12 productos `CUENTA_PERFIL` con stock y 2 agotados; 3 `RECARGA` con stock; 6 `SUSCRIPCION` con stock y 1 agotada. Se verificaron 12 cuentas/36 perfiles demo, 4 cuentas completas, 4 códigos demo, las 8 huellas SHA-256 correspondientes, 50 comprobantes, 50 solicitudes, 50 fechas válidas y cero usuarios/productos fixture de QA restantes. Todas las credenciales demo se pudieron descifrar con la clave local; no se imprimió texto plano.
- La API pública real `GET /api/v1/productos` respondió HTTP 200 con JSON y 24 productos; `DH-21` devolvió stock 22, `esDemo=true` y `disponible=true`. La consulta de `StatsDAO.dashboard()` y el gráfico por estado devolvieron los conteos persistidos desde PostgreSQL.
- `StatsDAO` sigue leyendo PostgreSQL; se ajustó `cuponesActivos` para excluir campañas vencidas e inactivas. Después del seed reportó 10 pedidos pendientes, 11 entregados (10 demo y 1 preexistente), 24 clientes, 2 empleados, 24 productos publicados y 3 productos agotados. Los ingresos mostrados incluyen las filas de demostración y no representan dinero recibido.
- Causa del QR que no aparecía: ambas vistas concatenaban `/datebayo` a una ruta que JSF ya prefijaba, produciendo `/datebayo/datebayo/payment-qr/...`. Se quitó el contexto duplicado en `cliente/carrito.xhtml` y `admin/metodos-pago.xhtml`. La prueba JSF ahora comprueba el `src` de Yape, la actualización Ajax al elegir Plin y su endpoint. Yape y Plin devolvieron HTTP 200 e `image/jpeg` antes y después del seed; se conservaron sus archivos y datos.
- Verificación: `mvn clean verify` terminó `BUILD SUCCESS` con 22 pruebas (19 aprobadas, 3 aceptaciones omitidas por no tener Jetty en esa corrida). Luego `mvn verify` con `DATEBAYO_RUN_DB_TESTS=1` y `DATEBAYO_RUN_STAGE3_TESTS=1`, Jetty activo y la URL exacta de pruebas, terminó `BUILD SUCCESS`: 22/22 aprobadas, 0 fallidas, 0 omitidas. Incluyó CRUD/inventario, la compra y la selección de QR por JSF. Las pruebas mutantes terminaron antes del seed.
- La aceptación del QR verificó el markup JSF y la respuesta del endpoint HTTP para ambas opciones. No se obtuvo una captura de Chromium; la comprobación fue HTTP/JSF automatizada.
- Jetty volvió a iniciar con Mojarra, Weld y Jersey en `localhost:8082/datebayo`, usando una variable temporal para la base de prueba. `~/.datebayo/config.properties`, el puerto y la configuración permanente de IntelliJ no se modificaron.

Para aplicar o revisar el seed, consultar [`docs/PRUEBAS_DEMO_DATA.md`](docs/PRUEBAS_DEMO_DATA.md). No se debe publicar configuración local, clave AES, comprobantes subidos ni directorios de QR.

## Etapa 3 — Reparación del alta de inventario dinámico (29 de noviembre de 2026)

Continuación sobre `C:\java\Desarrolloweb\datebayo-v3-work`, sin crear otra versión. PostgreSQL 18.6 se consultó explícitamente en `datebayo_hub_v3_prueba`; Jetty se ejecutó en `localhost:8082/datebayo`. La configuración externa `~/.datebayo/config.properties` se conservó sin cambios; la URL de pruebas se aplicó solo en las variables de entorno de los procesos Maven/Jetty. No se conectó a `datebayo_hub`.

### Aclaración posterior del inventario digital (29 de noviembre de 2026)

- El administrador reportó que agregó una cuenta completa pero la tabla inferior aún mostraba “sin cuentas”. Una consulta de solo lectura confirmó que YouTube Familiar estaba tipado como `SUSCRIPCION` y tenía unidades digitales disponibles. No se leyeron credenciales.
- La causa era que la tabla inferior consultaba únicamente `cuenta_digital` (cuentas que contienen perfiles); las cuentas completas, licencias y tarjetas se guardan en `inventario_unidad_digital`. Se agregó una lista administrativa separada para las unidades digitales y se renombró la lista anterior a “Cuentas con perfiles”.
- El nuevo listado muestra identificador de unidad, producto, tipo, estado y fecha; consulta exclusivamente metadatos y no lee ni muestra la credencial cifrada. Los estados y tipos están traducidos en los cinco idiomas y el bundle predeterminado.
- La primera comprobación HTTP se hizo contra la instancia antigua de Jetty y no encontró la tabla nueva. Tras reiniciar con `mvn clean jetty:run`, la aceptación JSF volvió a ejecutarse: `Stage3InventoryFormAcceptanceTest` **2/2 aprobadas**, incluyendo la visibilidad de las unidades completas/códigos y la ausencia de secretos en el HTML.
- Después de esos cambios, `mvn verify` terminó en **BUILD SUCCESS**, con 22 pruebas: 19 aprobadas y 3 aceptaciones HTTP/PostgreSQL omitidas intencionalmente por no definir los indicadores de ejecución en ese proceso. Empaquetó nuevamente `target/datebayo-hub.war`.

### Diagnóstico y corrección

- La vista anterior mostraba dos altas separadas y ofrecía productos de cualquier tipo en ambas. El selector de tipo de unidad podía combinar, por ejemplo, una recarga con una licencia y el DAO rechazaba la clase incongruente con el `tipo_producto`.
- Netflix Completa está registrado como `SUSCRIPCION`, pero el registro de cuenta completa solo aceptaba `CUENTA_COMPLETA`. Esa incompatibilidad de modelo era la causa por la que ese producto no podía recibir cuentas. Se unificó el tratamiento de `SUSCRIPCION` y `CUENTA_COMPLETA` como unidades de cuenta completa, y se alinearon reserva, ajuste y entrega para esos productos.
- El nuevo único formulario deriva campos y operación del tipo leído desde PostgreSQL: cuenta completa, cuenta/perfil, cantidad de recarga o código/licencia/tarjeta. El servidor vuelve a validar el tipo y sus datos; no confía en una clase escogida por el navegador.
- Una cuenta completa se serializa con un formato versionado y se cifra íntegramente con AES-GCM antes de guardarse. El perfil de streaming conserva el cifrado de contraseña/PIN y permite PIN vacío. Los códigos y huellas siguen protegidos y se rechazan duplicados; logs nuevos reportan estado SQL y producto sin registrar datos secretos.
- Se añadió el tipo de producto al mapper del catálogo administrativo. El catálogo expone la misma cantidad persistida en `inventario`; la tienda cliente y el endpoint REST muestran el stock derivado. El campo de recarga solo permite cantidades entre 1 y 1 000 000 y se registra con su movimiento transaccional.

### Aceptación ejecutada

- La consulta de solo lectura devolvió `datebayo_hub_v3_prueba | PostgreSQL 18.6`; el puerto 5432 estaba escuchando. `mvn clean jetty:run` arrancó Jetty 12.0.41, Mojarra 4.0.27, Weld y Jersey en 8082 con contexto `/datebayo`.
- `Stage3InventoryFormAcceptanceTest`: **2 ejecutadas, 2 aprobadas**, incluyendo cambios reales de idioma ES/EN/PT/FR/IT, selección de tipo vía JSF Ajax, POST del formulario JSF y persistencia ficticia para `CUENTA_PERFIL`, `SUSCRIPCION`, `CUENTA_COMPLETA`, `RECARGA`, `LICENCIA_DIGITAL` y `TARJETA_DIGITAL`.
- Cada alta comparó las cantidades en SQL, `CatalogDAO.getAllProductsForAdmin()`, respuesta JSON de `GET /api/v1/productos/{id}` y el indicador visible de stock en la tienda. Se verificó contraseña y datos de cuenta cifrados, PIN opcional nulo y cantidad de recarga registrada. Los productos, usuarios y movimientos temporales se eliminaron en `finally`.
- Regresiones tras los cambios de formulario: `Stage2DatabaseAcceptanceTest` **1/1 aprobada** y `Stage3PurchaseAcceptanceTest` **1/1 aprobada**, con datos ficticios; el ciclo de compra/pago/rechazo/cancelación probado previamente sigue operativo.
- En Stage 2 se añadió además una prueba de flujo completo para un producto `SUSCRIPCION`: unidad de cuenta completa cifrada, reserva en compra, aprobación, asignación y entrega. El perfil del cliente recuperó el correo y la contraseña separados desde el valor AES-GCM.
- La prueba de los cinco bundles nuevos comprobó que las claves añadidas existen en todos los idiomas. El recorrido JSF tradujo la misma vista de inventario y no encontró etiquetas sin resolver.
- Revisión visual nativa móvil/escritorio pendiente; el cambio responsive se inspeccionó en el CSS y el formulario se verificó por HTML/JSF HTTP, pero no se tomó una captura visual nueva con navegador automatizado.
- Verificación final: `mvn clean verify` **BUILD SUCCESS**, 22 pruebas, 19 aprobadas, 0 fallidas, 0 errores y 3 omitidas intencionalmente porque las aceptaciones HTTP/PostgreSQL son opt-in cuando la verificación limpia corre sin Jetty ni `DATEBAYO_RUN_*`.
- Tras la limpieza se volvió a iniciar `mvn clean jetty:run`; los logs registran Jetty 12.0.41 en puerto 8082, Mojarra 4.0.27, Weld y Jersey. Sobre esta instancia recién compilada se ejecutó en una sola corrida `-Dtest=Stage2DatabaseAcceptanceTest,Stage3PurchaseAcceptanceTest,Stage3InventoryFormAcceptanceTest`: **4 pruebas, 4 aprobadas, 0 fallidas, 0 errores, 0 omitidas**.
- La consulta SQL posterior confirmó PostgreSQL 18.6 y la base `datebayo_hub_v3_prueba`; dejó cero usuarios `qa.inventory.*`, cero productos `QA Inv %`, cero movimientos del fixture de recargas y cero pedidos Stage 3. Los puertos 5432 y 8082 permanecen escuchando. El archivo de configuración permanente no se modificó.
- El conteo global actual es 52 productos y 7 usuarios. El corte Stage 2 previo registró 8 usuarios; documento esta diferencia histórica sin ajustar ningún dato. Los fixtures actuales por correo y nombre únicos quedaron en cero.
- WAR actualizado generado en `C:\java\Desarrolloweb\datebayo-v3-work\target\datebayo-hub.war`.

## Etapa 2 — Administración e inventario (28 de noviembre de 2026)

Se trabajó directamente en `C:\java\Desarrolloweb\datebayo-v3-work`. No se creó otro proyecto ni otra base de datos. Se usó exclusivamente `datebayo_hub_v3_prueba`; `datebayo_hub` no se abrió ni se modificó. La configuración permanente de IntelliJ/Maven/PostgreSQL se conservó.

### Migración y protección de datos

- PostgreSQL 18.6 está activo en 5432. Una consulta SQL final devolvió `current_database() = datebayo_hub_v3_prueba`.
- Se confirmaron los objetos de V2 (`producto_variante`), V3 (`producto_alias_catalogo_v3`) y V4 (`inventario_movimiento`, `inventario_unidad_digital`, `entrega_unidad_digital`, `configuracion_app`). La V4 ya estaba aplicada antes de estas pruebas; no se volvió a ejecutar.
- La revisión del script V4 confirmó que es aditivo, transaccional e idempotente: agrega tablas, columnas, índices y restricciones; no elimina tablas, columnas, productos ni ventas. Se hizo un respaldo previo en `[respaldo local; ruta omitida]` y se comprobó que `pg_restore --list` puede leer su manifiesto.
- El corte de Stage 2 informó 52 productos, 8 usuarios y 6 cupones. La consulta de solo lectura del 29/11 confirma hoy 52 productos y 7 usuarios; la diferencia con aquel conteo histórico no se corrige mediante cambios de datos. Los fixtures de las aceptaciones actuales por correo/producto único quedaron en cero.

### Funciones cubiertas por aceptación

- Catálogo: alta, consulta, edición persistente y baja; un producto con historial se pausa y uno sin referencias se elimina de forma segura. Editar precio/nombre no cambia stock; se verificaron cantidades mínima y máxima.
- Inventario: entradas/salidas con responsable, fecha y motivo; se rechaza la sobreventa. Se probaron cuentas completas, perfiles disponibles, licencias y tarjetas como unidades; huellas duplicadas se rechazan. Una cuenta suspendida no se pudo vender aunque el producto estuviera publicado; suspender/reactivar recalculó la disponibilidad derivada.
- Secretos: se comprobó AES-GCM con valores ficticios, el ciphertext persistido no contiene el secreto y la lectura lo recupera. No existía clave previa ni ciphertext en esta base antes de inicializar el almacén local; se creó `%USERPROFILE%\.datebayo\credentials.key` con ACL limitado al usuario local. El contenido de la clave no se leyó ni se registró.
- Campañas/cupons: alta, edición, porcentaje y monto fijo; eliminación física segura sin referencias, archivo con ventas/cupons relacionados, vencimiento/estado inactivo, aplicación válida de 10% (S/ 0.24 sobre S/ 2.35, redondeado a céntimos), límite total y límite por cliente. Las compras ficticias rechazadas liberaron su reserva.
- Compra/entrega de prueba: una compra ficticia Yape reservó la unidad digital, fue aprobada en modo local, asignada y entregada; se recuperó la credencial descifrada solo para la aserción. Un rechazo posterior liberó la reserva.
- Personas y permisos: se alternó y restauró la configuración opcional de empleados; alta de empleado con código `EMP-*`, sincronización del estado laboral/cuenta, baja y revocación de una sesión anterior. Cliente ficticio: alta sin DNI, edición, bloqueo/activación y eliminación segura. Admin, empleado y cliente pasaron los límites HTTP de sus páginas y del endpoint REST de estadísticas.
- JSF/HTTP/API: inicio de sesión real por formulario JSF con cookies/ViewState, páginas administrativas/de empleado/de cliente, selector JSF de ES/EN/PT/FR/IT, catálogo REST y 404 de recurso inexistente; 24 imágenes del catálogo respondieron HTTP 200.

### Ejecución y resultados

- Maven integrado de IntelliJ: `C:\Program Files\JetBrains\IntelliJ IDEA 2026.2.2\plugins\maven-plugin\lib\maven3\bin\mvn.cmd`.
- `mvn -DskipTests clean jetty:run`: inició Jetty 12.0.41 en 8082, contexto `/datebayo`; los logs muestran inicialización de Weld, Mojarra 4.0.27 y registro de Jersey.
- Aceptación explícita `Stage2DatabaseAcceptanceTest`: **1 ejecutada, 1 aprobada, 0 fallidas, 0 errores, 0 omitidas**. Requirió Jetty activo y la URL exacta de la base de pruebas.
- `mvn clean verify` final: **16 pruebas, 15 aprobadas, 0 fallidas, 0 errores, 1 omitida intencionalmente** (la aceptación PostgreSQL/HTTP se omite por defecto y solo corre con `DATEBAYO_RUN_DB_TESTS=1`). **BUILD SUCCESS**; WAR en `target/datebayo-hub.war`.
- La primera aserción del nuevo caso de cupón esperaba S/ 0.35, aunque la prueba ya había cambiado el precio a S/ 2.35. PostgreSQL devolvió S/ 0.24, que es el 10% redondeado a céntimos; se corrigió la expectativa de prueba y la aceptación completa pasó. No fue un fallo del cálculo de producción.
- Jetty muestra advertencias de escaneo duplicado de anotaciones y de WADL/JAXB no disponible. No impidieron iniciar JSF/CDI/REST ni las rutas probadas; no se observaron respuestas 5xx en el recorrido. La integración de CDI en servlets/filtros tiene advertencia del contenedor, aunque Weld para JSF y los flujos CDI comprobados arrancaron correctamente.

### Límites de esta verificación

No se llamó a proveedores reales Yape/Plin ni a pasarelas de pago: la compra probada es un flujo ficticio/local. No se probaron pagos externos, QR/PDF ni API de DNI, que pertenecen a la etapa 3. No se capturó una nueva revisión visual de escritorio/móvil en navegador; se validó render HTTP y respuesta de recursos. No se declara puntaje de rúbrica ni nivel Excelente a partir de esta etapa.

Para volver a ejecutar la aceptación, consultar [`docs/PRUEBAS_STAGE2.md`](docs/PRUEBAS_STAGE2.md). La prueba y sus fixtures usan identificadores ficticios y limpian sus filas al terminar.
## Bitácora de reingeniería V2

- Inicio autorizado: 25 de noviembre de 2026, sobre la copia editable del espacio de trabajo.
- La fuente funcional documentada es `C:\java\nuevodesarollo\DatebayoStreamingFinal` (la escritura `nuevodesarrollo` no corresponde a esa carpeta). La auditoría anterior comparó 125 archivos en `src` y 4 en `database` por SHA-256; esta sesión solo puede escribir dentro del workspace y no editó la carpeta externa de IntelliJ.
- Respaldo previo a V2: `backups/DatebayoHub-before-V2` (138 archivos, 597 810 bytes), copiado de la fuente funcional sin `.idea`, `target` ni el almacén local de secretos.
- El PostgreSQL del usuario no se ha modificado. Las migraciones y pruebas de persistencia se harán únicamente con un clúster/base aislados.
- Consigna oficial revisada: exige plantilla Facelets con `ui:composition`, `ui:define`, `ui:include`; bundles ES/EN con cambio durante ejecución; EL/Managed Beans; API REST con JSON y errores; CRUD MVC/DAO; migración de las vistas APF2; README/SQL y repositorio público. Mantener esta matriz como prioridad frente a la ampliación comercial.
- Auditoría inicial V2: la portada y el selector comercial implementan solo Streaming/Gaming; la base inicial tiene 7 productos (incluye un producto gaming genérico), imágenes URL vacías y no hay tabla de variantes. El panel CRUD solo guarda la URL textual de imagen. El código de cupón carece de compra mínima y tope de descuento. El pedido y el pago se guardan en transacciones separadas; la verificación de pago encadena estados/entrega desde varias llamadas y requiere endurecimiento para evitar órdenes parciales y transiciones inválidas.
- REST existente: Jersey expone catálogo/detalle y estadísticas con sesión; `ExchangeRateService` procesa la tasa USD/PEN desde JSON. Se eliminó la consulta de personas por DNI y el autocompletado asociado; el formulario conserva ingreso manual y validación local. Falta ejecutar las rutas REST con PostgreSQL aislado antes de afirmar que operan de extremo a extremo.
- Revisión visual oficial del DOCX: la extracción de contenido confirma la consigna y su tabla de rúbrica; el render PNG no pudo iniciar porque no hay `soffice.exe`/LibreOffice disponible en el entorno. No afecta la lectura textual, pero no se afirma que el DOCX haya pasado QA visual.
- Fase V2.1 — catálogo y esquema: creada `database/migrations/V2_mejoras_comerciales.sql` con columnas aditivas para división, SKU, duración, requisitos, estado borrador, disponibilidad comercial y precios referenciales; agrega variantes, configuración de Yape/Plin en modo prueba, topes de cupón, estados de pedido y auditoría. `database/datebayo.sql` incorpora el mismo bloque para instalaciones nuevas. Se definieron 45 productos en cuatro divisiones; los precios conocidos se etiquetan como referenciales, los productos no verificados quedan en borrador y solo el artículo gaming de demostración lleva stock ficticio (5 unidades). Esta fase aún no se ejecutó en PostgreSQL.

## Estado general — corte de auditoría V2/V3 anterior a Etapa 2

> Las observaciones de este bloque y la lista de verificación histórica siguiente reflejan un corte previo. Para el estado final, resultados PostgreSQL y pruebas de 28/11/2026, prevalece la sección **Etapa 2 — Administración e inventario** al inicio de este archivo.

- **Continuidad y marca:** se conserva la aplicación APF2 bajo la nueva identidad Datebayo Hub. El proyecto incorpora logotipo SVG, favicon SVG, eslogan en las vistas, tema oscuro/claro y las divisiones **Streaming & Entertainment** y **Gaming & Top-Up**. La portada y las tarjetas de las dos divisiones se habían revisado visualmente en navegador. El pie con el eslogan y el nuevo selector de cinco idiomas requieren una nueva revisión visual.
- **Presentación responsive:** las páginas usan plantilla y fragmentos Facelets comunes, Bootstrap y grillas adaptables. El código de la tienda, login y dashboards está presente; sus pantallas no quedaron revisadas visualmente con sesión de cada rol y viewport móvil.
- **Idiomas:** están implementados los bundles `messages_es`, `messages_en`, `messages_pt`, `messages_fr` y `messages_it`; todos tienen 403 claves y `faces-config.xml` registra los cinco locales. Español es el predeterminado. Las comprobaciones de paridad y valores de los cinco idiomas pasaron; el cambio del selector y las validaciones en las cinco vistas aún requieren recorrido visual completo.
- **Maven y servidor:** `mvn clean verify -DskipTests` generó el WAR en copia temporal; `mvn clean test-compile` compiló 88 fuentes principales y 5 de prueba. `mvn clean verify` no completó por falta de permiso de escritura del proveedor Surefire en `%USERPROFILE%\.m2`; el runner offline pasó 8 comprobaciones. Jetty V3 inició en 8082 en una copia temporal. No se detuvo ni se modificó el Jetty activo de 8081.
- **Base nueva:** `database/create_datebayo_hub.sql` crea la base `datebayo_hub`; `database/datebayo.sql` crea el esquema y datos demo. Ambos scripts se ejecutaron dos veces con el instalador `database/instalar_datebayo_hub.psql` en PostgreSQL temporal 18.6; las dos ejecuciones dejaron 20 tablas, 7 productos y 3 usuarios. El clúster temporal se apagó y eliminó. No se conectó a `localhost:5432` ni se modificó la base APF2 anterior.
- **DAO:** la revisión encontró y corrigió `RolDAO.searchRol`, que apuntaba a `Categoria` en vez de `Rol`. Un barrido estático de referencias de tablas en los DAOs ya no encontró nombres de tabla fuera del esquema. La ejecución completa de métodos DAO/CRUD contra PostgreSQL no entregó resultado en el smoke test temporal; compatibilidad de todas las operaciones de negocio sigue pendiente de una prueba local. No afirmar que CRUD, login, compras o persistencia de la aplicación están verificados.
- **API REST:** el despliegue inicia Jersey y las rutas están implementadas. No se obtuvo respuesta HTTP del catálogo con datos ni se completó la verificación de permisos para la versión actual desde este entorno. El JSON 200, errores 404/503 y estadísticas autenticadas deben comprobarse en el equipo.
- **GitHub:** no se publicó el repositorio. La consigna pide un repositorio público; el README contiene los comandos para que el titular lo cree y publique después de revisar secretos y datos.

## PostgreSQL en Windows

### Con pgAdmin 4

1. Inicia el servicio PostgreSQL local y conéctate al servidor.
2. En Query Tool conectado a la base de mantenimiento `postgres`, ejecuta **`database/create_datebayo_hub.sql`** una sola vez. Este archivo crea `datebayo_hub`; no borra ni modifica la base anterior.
3. Actualiza el árbol, conéctate a `datebayo_hub` y abre un Query Tool nuevo.
4. Ejecuta **`database/datebayo.sql`** en `datebayo_hub` para crear tablas e insertar datos demo. No ejecutes este esquema sobre la base APF2 antigua.

El archivo `database/instalar_datebayo_hub.psql` es para la consola `psql`; usa metacomandos y no se ejecuta en Query Tool. Desde PowerShell, en la raíz del proyecto:

```powershell
& 'C:\Program Files\PostgreSQL\18\bin\psql.exe' -U postgres -d postgres -v ON_ERROR_STOP=1 -f database/instalar_datebayo_hub.psql
```

La aplicación se conecta a `jdbc:postgresql://localhost:5432/datebayo_hub`. Copia `src/main/resources/config.local.properties.example` como `src/main/resources/config.local.properties` y establece `datebayo.db.password` con la contraseña local del rol PostgreSQL `postgres`. Este archivo está ignorado por Git. Alternativamente, define `DATEBAYO_DB_PASSWORD` en la misma terminal antes de iniciar Maven. Nunca incluyas la contraseña en ZIP público ni en GitHub.

## IntelliJ IDEA

1. Abre la carpeta del proyecto que contiene `pom.xml` y selecciónala como proyecto Maven.
2. Configura un JDK 17 o posterior en **Project Structure → Project SDK**.
3. Espera a que IntelliJ importe Maven y cargue dependencias.
4. Configura primero la base en pgAdmin y la contraseña local en `config.local.properties`.
5. En la terminal integrada ejecuta `mvn clean verify` y después `mvn clean jetty:run`; también puedes seleccionar **Maven → Plugins → jetty → jetty:run**.
6. Abre `http://localhost:8081/datebayo/`. Para parar Jetty usa `Ctrl+C` en la terminal.

## Credenciales sembradas para demo local

| Rol | Usuario demo |
|---|---|
| Administrador | `admin@datebayo.com` |
| Empleado | `empleado@datebayo.com` |
| Cliente | `cliente@datebayo.com` |

Las contraseñas sembradas permanecen fuera de este parche; configúralas solo en tu base local de demostración.

Úsalas solo en una base local de demostración. Cambia o elimina esas cuentas antes de exponer la aplicación.

## Rúbrica oficial: implementación y evidencia

La matriz detallada y las referencias están en [`docs/CUMPLIMIENTO_RUBRICA.md`](docs/CUMPLIMIENTO_RUBRICA.md). La fuente académica son los cinco criterios del documento del profesor; los idiomas PT/FR/IT y la marca son ampliaciones del propietario.

| Criterio (4 puntos) | Estado implementado | Evidencia comprobada | Pendiente para sustentar Excelente |
|---|---|---|---|
| Facelets y reutilización | Plantilla maestra, includes y 23 vistas XHTML. | Maven compiló y Jetty arrancó; portada se revisó anteriormente. | Recorrer vistas con datos en los tres roles; revisar tienda, login, dashboards y móvil. |
| Resource Bundles ES/EN | Obligatorios del docente; además PT/FR/IT; 403 claves por bundle. | Tests de paridad/localización ejecutados junto al runner offline. | Probar selector y mensajes de validación desde JSF en cinco idiomas. |
| EL y Managed Beans | Vistas conectadas a beans CDI/JSF y acciones. | Inicio de CDI/JSF quedó en logs; no se comprobó inicio de sesión de extremo a extremo en la versión actual. | Probar login, roles, validaciones, AJAX, CRUD, carrito y checkout contra `datebayo_hub`. |
| REST, JSON y errores | Recursos Jersey y consumo JSON externo implementados. | Jetty registró Jersey; no se recibió JSON de rutas en la comprobación final de este entorno. | Comprobar catálogo 200, detalle/404, estadísticas 401/403/200 y comportamiento ante error de BD/red. |
| Reingeniería, GitHub y sustentación | Comparación de 15 JSP con Facelets, mejoras y documentación. | Compilación, arranque y script SQL aislado. | Probar operaciones CRUD y persistencia, crear/publicar el repo público, adjuntar capturas nuevas y sustentar el recorrido. |

## Lista de verificación histórica — corte anterior a las pruebas locales

1. Iniciar PostgreSQL, ejecutar los dos SQL de pgAdmin en el orden indicado y confirmar que solo exista/uses la base `datebayo_hub`.
2. Configurar contraseña local y ejecutar `mvn clean verify` y `mvn clean jetty:run` en IntelliJ.
3. Iniciar sesión con cada rol, recorrer tienda, carrito, pedido manual, panel de empleado y panel de administrador; verificar operaciones de alta, lectura, actualización y baja lógica/física donde corresponda.
4. Comprobar el JSON REST con y sin sesión y confirmar los códigos HTTP esperados.
5. Cambiar ES/EN/PT/FR/IT en la misma vista; revisar menú, contenido, formulario y mensajes de validación en escritorio y móvil.
6. Guardar capturas de la versión ejecutada sin datos personales; publicar el repositorio público después de revisar `git status` y secretos.

No se afirma puntaje ni nivel Excelente hasta completar y registrar esas evidencias.

## Avance V3 — catálogo y parche (26 de noviembre de 2026)

### Implementado en la copia de trabajo

- Se reemplazaron los 45 artes genéricos por composiciones SVG locales con iconos de marca cuando hay un recurso disponible, o un pictograma ilustrado específico de la categoría/servicio. Se agregaron cuatro artes locales de respaldo para productos heredados sin marca reconocible y 18 SVG de marca usados dentro de las composiciones. No se usan imágenes remotas.
- Las tarjetas ya no ponen la categoría sobre la portada. La categoría se presenta una vez en el cuerpo, con agrupación por sinónimos/capitalización en `StoreBean`. Se aumentó la altura mínima del texto y se uniformaron la relación de aspecto y el espacio de las tarjetas.
- `V3_correcciones_catalogo.sql` agrega notas internas, alias históricos de categoría y producto, snapshot JSONB de los registros duplicados y snapshot de precio para el cambio canónico de YouTube Premium a S/ 7.00. La migración no borra filas ni reescribe referencias de venta. Los duplicados quedan ocultos en catálogo/detalle/checkout y visibles como históricos en administración.
- El panel administrador permite seleccionar una imagen local con vista previa y editar descripción, notas internas, precio, stock y disponibilidad. El inventario lleva `es_demo` sincronizado con el tipo de producto; la UI diferencia el stock ficticio del comercial.
- Se añadieron las claves de la interfaz V3 a los Resource Bundles español, inglés, portugués, francés e italiano, conservando las vistas XHTML compartidas y la estructura de rúbrica.
- Se agregaron `docs/CATALOGO_V3.md` y `PATCH-INSTRUCTIONS.md`. La entrega prevista es un parche incremental frente a la copia V2; no sustituye el proyecto ni las credenciales locales.
- `GENERAR-PARCHE-V3.ps1` prepara el ZIP y su SHA-256. La entrega se validará contra la copia V2 accesible, excluyendo configuración local, contraseñas de demo y temporales.
- Se retiró el texto académico de la portada comercial. Se mantiene el aviso legal de marcas y afiliación, la etiqueta `DEMO` y la documentación académica del profesor. El aviso de API en la tienda ahora explica brevemente que no está disponible el tipo de cambio; no señala un problema de compra o pago.
- Se retiró del registro y del panel de empleados la consulta de identidad por DNI a Decolecta/RENIEC; se eliminaron sus acciones, mensajes y token de ejemplo. `ELIMINAR-DNI-SERVICE.ps1` quita del V2 la clase residual y únicamente las claves de configuración propias de ese servicio, conservando la conexión a PostgreSQL. El registro manual conserva la validación local de 8 dígitos y no envía datos personales a proveedores externos. Las cuentas de prueba ya no muestran contraseñas en la vista de acceso ni en el corte V3 de `PROGRESO.md`.
- Control estático final: 69 SVG parsean como XML válido, las 42 rutas de arte mencionadas por la migración existen y los cinco bundles contienen las mismas 403 claves. No queda el texto “proyecto académico” en los recursos visibles de portada/tienda.

### Evidencia ejecutada y límites

- `mvn clean verify` compiló las 88 clases principales y los 5 fuentes de prueba, pero falló al resolver el proveedor JUnit de Surefire: Maven intentó escribirlo bajo `%USERPROFILE%\.m2`, fuera del área escribible. JUnit/Surefire no llegó a ejecutar.
- `mvn clean test-compile` terminó **BUILD SUCCESS** en una copia temporal y el runner offline ejecutó 8 comprobaciones; esto no equivale a `mvn verify` completo.
- `mvn clean jetty:run` inició Jetty 12.0.41 con contexto `/datebayo` en el puerto 8082 de una copia temporal. El proceso terminó al cerrar la prueba; el Jetty 8081 del usuario siguió activo. Weld comenzó su inicialización. No se ejecutó un recorrido autenticado ni se evaluó REST con datos.
- No se ejecutó V3 ni se modificó la base activa. La migración debe validarse en una copia aislada de `datebayo_hub` antes de que el titular decida aplicarla.
- La pestaña actual del navegador sirvió la tienda V2 con productos, pero no se declara revisada la cuadrícula V3 completa de los 52 registros en escritorio/móvil. La inspección visual V3, el conteo de duplicados y la validación de CRUD/persistencia/APIs siguen pendientes.
- En la revisión de escritorio se observó la tienda V2 de 8081 en sesión anónima. V3 aún no está desplegada ahí; la inspección del catálogo V3 completo sigue pendiente. El control estático de SVG y referencias no sustituye esa revisión.
- Las ilustraciones V3 son locales y están preparadas; validar su carga en las tarjetas tras aplicar la migración. Las marcas vectoriales se usan solo para identificar servicios, sin afiliación; ver `docs/CATALOGO_V3.md`.

### Próximo control del usuario

1. Crear una copia aislada de la base V2, respaldarla y ejecutar allí `database/migrations/V3_correcciones_catalogo.sql`.
2. Aplicar el ZIP incremental sobre la raíz actual del proyecto, sin reemplazar `config.local.properties` ni `.idea`.
3. Ejecutar Maven/Jetty en IntelliJ; revisar las 52 filas reales, anotar cuántas se consolidaron y verificar que YouTube Premium aparezca en S/ 7.00.
4. Revisar catálogo en escritorio y móvil y probar CRUD/REST/compra antes de marcar las funciones como comprobadas.

## Auditoría crítica posterior a V3 — 26 de noviembre de 2026

- **Recuperación del CRUD de catálogo:** `web.xml` enviaba `ViewExpiredException` a `index.xhtml`. Una acción JSF enviada con estado de vista vencido podía acabar renderizando el login dentro de una sesión que conservaba el menú de administrador. Se ajustó `AuthFilter` para interceptar el despacho `ERROR` de esa página y, si la sesión sigue autenticada, devolver un GET nuevo a la URL protegida original solo cuando el rol coincide; en otro caso vuelve al inicio del rol. Las sesiones anónimas siguen viendo el login. Se añadieron dos pruebas de regresión.
- **Tests:** `mvn clean verify` se ejecutó en copia temporal y falló en Surefire porque no se permite crear `%USERPROFILE%\.m2\repository\org\apache\maven\surefire\surefire-junit-platform`. `mvn clean test-compile` compiló el proyecto y 5 fuentes de prueba; el runner offline pasó **8/8** comprobaciones, incluidas las dos del filtro. No equivale a una ejecución Surefire completa.
- **Servidor activo:** el navegador mostró `http://localhost:8081/datebayo/cliente/tienda.xhtml` de la versión V2, en sesión anónima. Aún se ve el aviso académico antiguo. No se inició sesión, no se probaron operaciones CRUD ni se ejecutó la migración; tampoco se detuvo el servidor. V3 ya retira el texto académico de las vistas comerciales.
- **DNI:** no se verificó una API gratuita con autorización suficiente para consultar identidad. Se conserva el ingreso manual y la validación local de formato; el DNI no se envía a un proveedor. La integración externa que permanece es la consulta de tipo de cambio USD/PEN.
- **Parche:** `DatebayoHub-Catalogo-V3-Parche.zip` quedó generado desde la V2 del workspace con 108 archivos de proyecto más `PATCH-MANIFEST.txt` (109 entradas). La lectura completa del ZIP terminó sin entradas excluidas. El SHA-256 se entrega en el archivo `.sha256` junto al ZIP. El ZIP está comparado con el snapshot del workspace, no con la ruta externa `C:\java\nuevodesarollo\DatebayoStreamingFinal`.
- **Pendiente de evidencia:** la migración V3, el CRUD con PostgreSQL, compra, respuestas REST con datos y revisión visual completa de las 52 tarjetas V3 no están comprobados. No se declara nivel Excelente ni puntaje final hasta obtener esas evidencias.

## Etapa 1 — reparación crítica solicitada (27 de noviembre de 2026)

### Cambios aplicados en `C:\java\Desarrolloweb\datebayo-v3-work`

- **Sesión y CRUD:** `web.xml` asigna a la V3 la cookie `DATEBAYO_V3_8082_SESSION`. Las dos aplicaciones comparten host y contexto `/datebayo`; el nombre Servlet predeterminado `JSESSIONID` no se aísla por puerto, por lo que el navegador podía enviar a 8082 el identificador emitido por 8081. `CatalogAdminBean` continúa en `@ViewScoped`, es `Serializable`, y conserva la copia de cada campo del producto; los formularios de catálogo y tabla son hermanos, cada uno con su `h:form`, y Editar sigue siendo una acción JSF POST dentro de `ui:repeat`. `AuthFilter` mantiene autorización por rol y su recuperación de vista expirada. Esta causa explica el síntoma y queda corregida en configuración; no se pudo correlacionar con un POST real porque no había logs de la aplicación disponibles.
- **Alta y edición:** `CatalogDAO.createProduct` ahora inserta el producto, sus cantidades mínima/máxima y la fila de inventario inicial en una transacción. `updateProduct` ya no toca la tabla `inventario`; la edición conserva el stock leído desde el catálogo y el control queda deshabilitado mientras se edita. Se valida que mínimo sea ≥ 1 y máximo sea nulo o ≥ mínimo.
- **Estados:** el selector ofrece solo `borrador`, `publicado` y `pausado`. La consulta de administración calcula `agotado` cuando un producto publicado no tiene existencias; se presenta como estado de solo lectura. La eliminación continúa separada y usa el borrado seguro existente: elimina si no hay referencias históricas y pausa si las hay.
- **Imágenes:** el catálogo y la vista previa administrativa usan `h:graphicImage` con la misma URL del activo que `tienda.xhtml`. Se retiró la concatenación explícita de `request.contextPath`, que JSF ya agrega al resolver rutas locales y podía duplicar `/datebayo`.
- **Idiomas:** los seis archivos (`messages.properties` y español, inglés, portugués, francés e italiano) ahora contienen 415 claves únicas, incluidos los mensajes del catálogo que faltaban. Se eliminaron las tres declaraciones duplicadas de la base española y se conservó el aviso de pago ficticio.
- **Pruebas:** `ResourceBundleParityTest` ahora revisa referencias estáticas de XHTML, mensajes de beans y mensajes de validación en los seis archivos, paridad efectiva y declaraciones duplicadas. También comprueba estados de producto dinámicos. El runner offline se actualizó; también se añadió una prueba para limitar los estados seleccionables manualmente.

### Evidencia real y límites

- Un escaneo estático encontró **329 referencias literales** y no encontró ninguna ausente en los seis bundles; los seis tienen **415 claves únicas y cero duplicados**.
- `web.xml` y `admin/catalogo.xhtml` pasaron el análisis de buena formación XML.
- No encontré logs del servidor con `ViewExpiredException`, `ViewState` ni errores de `CatalogAdminBean`; el `idea.log` disponible tampoco contiene esas excepciones. En la sesión de trabajo no había listener en 8082 ni en PostgreSQL 5432.
- **Maven no se ejecutó:** `mvn` no está reconocido, el proyecto no incluye `mvnw` y no se encontró una instalación Maven local en las rutas habituales. `mvn clean verify` se intentó y falló antes de invocar Maven, así que no se borró `target` y no se afirma que compilaran o pasaran las pruebas JUnit.
- **No se conectó a PostgreSQL:** tanto `config.properties` como el archivo externo de usuario apuntan a `datebayo_hub`, no a `datebayo_hub_v3_prueba`. No cambié ninguna configuración ni ejecuté operaciones SQL para proteger la base original.
- Por lo anterior quedan pendientes, en la computadora del usuario, el login, alta/consulta/edición con precio, persistencia y stock, baja segura, carga HTTP real de imágenes, cambios de idioma en navegador y `mvn clean verify`. El CRUD y la persistencia no se declaran probados.

### Archivos modificados en esta etapa

- `src/main/java/com/utp/persistence/dao/CatalogDAO.java`
- `src/main/java/com/utp/web/bean/CatalogAdminBean.java`
- `src/main/webapp/admin/catalogo.xhtml`
- `src/main/webapp/WEB-INF/web.xml`
- `src/main/resources/i18n/messages*.properties` (los seis bundles)
- `src/test/java/com/utp/i18n/ResourceBundleParityTest.java`
- `src/test/java/com/utp/i18n/CatalogAdminBeanTest.java`
- `src/test/java/com/utp/OfflineTestRunner.java`
- `PROGRESO.md`

No se creó una carpeta de versión, ZIP ni base de datos; no se modificó `datebayo_hub` ni la configuración local.

## Corrección de stock y disponibilidad — 30 de noviembre de 2026

Trabajo realizado directamente en `C:\java\Desarrolloweb\datebayo-v3-work`. La única base usada fue `datebayo_hub_v3_prueba`; `datebayo_hub` no fue consultada ni modificada.

### Causas comprobadas

- El catálogo calculaba la venta con los indicadores generales del producto (`es_demo` / `venta_verificada`) y no reconocía adecuadamente las unidades sintéticas ya existentes para cada clase de inventario. Eso explicaba productos publicados con stock agregado que seguían en revisión. `CatalogDAO` ahora calcula el stock vendible por tipo: perfiles `DEMO_DATA`, unidades digitales marcadas como demo y recargas identificadas como demo/verificadas. El carrito y `PurchaseDAO` vuelven a validar el precio, estado, cantidad y stock calculado dentro de la transacción; no confían en valores del navegador.
- ChatGPT (DH-37) conserva 1 en el agregado de inventario, pero tiene 0 credenciales digitales disponibles marcadas como demo, `es_demo=false`, venta no verificada y estado `pausado`. La reactivación y la compra se bloquean porque no hay una unidad que el sistema pueda entregar. No se fabricó una credencial ni se cambió el stock. El panel ahora explica la condición de elegibilidad y que el stock no se alteró. La aceptación JSF verificó este rechazo seguro y verificó pausa/reactivación de una suscripción que sí tiene una unidad demo válida.
- Dos fallas iniciales eran del harness, no del sitio: el selector de prueba asociaba el icono “play” al enlace “Editar” de la misma fila; y la prueba de edición enviaba URL-encoded pese al `h:inputFile` multipart real. Se corrigieron. La compra digital de prueba reutilizaba accidentalmente el mismo PNG; la restricción de hash único la rechazó correctamente. Se corrigió el generador para enviar comprobantes ficticios distintos.

### Cambios principales

- Disponibilidad por inventario vendible en `CatalogDAO`, mapeo de `CatalogMapper`/`ProductCatalogDTO`, validación de carrito, catálogo REST y vistas de tienda/detalle.
- Reservas de compra limitadas al stock calculado y entrega digital limitada al inventario autorizado; `InventoryDAO` conserva el marcador demo por unidad.
- Mensaje administrativo específico para reactivaciones no elegibles en los seis bundles existentes.
- Migración aditiva `database/DEMO_STOCK_ELIGIBILITY.sql`, reflejada en V4 y en el seed para instalaciones futuras. Añade los marcadores e índice y marca solo los ocho hashes de unidades ficticias conocidas; no altera cantidades, pagos, QR, precios ni credenciales manuales.
- Aceptaciones actualizadas: catálogo/acciones JSF, envío multipart, inventario dinámico de los seis tipos, permisos/REST, límites del carrito y checkout/validación/entrega de perfiles, suscripciones, cuentas completas, recargas, licencias y tarjetas usando fixtures temporales ficticios.

### Datos y respaldo

- Antes de la migración se respaldó exclusivamente `datebayo_hub_v3_prueba` en `[respaldo local; ruta omitida]` (133,988 bytes; manifiesto de `pg_restore` verificado).
- Se aplicó únicamente `DEMO_STOCK_ELIGIBILITY.sql` a la base de prueba. Clientes, pedidos, empleados, cupones, stock manual y configuración bancaria se conservaron. La prueba de checkout cambió temporalmente Yape por datos/QR ficticios y restauró su snapshot; Plin y BBVA no fueron modificados. No hubo transferencias reales.
- Las cuentas, productos, ventas, comprobantes e inventario creados por las aceptaciones eran ficticios, prefijados QA/FAKE y se limpiaron al finalizar.

### Resultados ejecutados

- `mvn clean verify`: **BUILD SUCCESS**, 24 pruebas, 0 fallidas, 0 errores, 4 aceptaciones opt-in omitidas por defecto.
- `mvn clean jetty:run`: **BUILD SUCCESS** en puerto 8082, contexto `/datebayo`; Jetty 12.0.41, Mojarra 4.0.27, Weld y Jersey inicializados. Después del reinicio, `/datebayo/` y `/datebayo/api/v1/productos` respondieron HTTP 200; JSON incluyó 23 productos.
- Tras reiniciar Jetty se ejecutaron las aceptaciones opt-in completas: **5 pruebas, 0 fallidas, 0 errores, 0 omitidas** (catálogo 1, Stage 2 1, inventario JSF 2, compra 1). Incluyeron permisos, idiomas, imágenes/REST, altas dinámicas de inventario, carrito, cupón, comprobante ficticio, revisión, entrega, cancelación/rechazo y persistencia en PostgreSQL.
- Luego de eliminar el fixture del test, el catálogo persistente reportó **23 publicados, 16 comprables y 3 agotados**: 12 productos de tipo perfil, 3 suscripciones y 1 recarga demo. El test temporal mostraba 24/17 mientras incluía su producto ficticio; ese fixture fue borrado.

### Límites que permanecen

- Cuatro productos con cantidad agregada positiva pero sin inventario demo identificable ni verificación comercial permanecen en revisión. El sistema no los vende hasta que se registre una unidad demo real/ficticia válida o se complete la verificación comercial; esto conserva la separación entre stock manual y de demostración.
- ChatGPT DH-37 continúa pausado con su cantidad agregada intacta y sin una unidad digital válida para entrega. Su reactivación no se marca como aprobada.
- Las pruebas HTTP/JSF no sustituyen una nueva revisión visual manual de cada pantalla en móvil/escritorio. Publicar el repositorio y realizar la sustentación también siguen pendientes; no se asigna puntaje ni se afirma nivel Excelente.

Los reportes Surefire más recientes están bajo `target/surefire-reports/`.

## 2026-11-30 — Integración REST académica TMDB

- Se agregó «Descubre qué ver» para clientes: búsqueda multi sin personas, películas y series populares, filtro anime (animación y origen japonés), paginación, detalle y proveedores de streaming en PE.
- El servicio Java usa HTTP GET, Authorization Bearer y Jackson JSON; consulta configuration para URLs HTTPS de imágenes, mantiene caché temporal y traduce errores REST. La vista usa Facelets/EL/CDI y los cinco Resource Bundles.
- El módulo es independiente del catálogo comercial, desactivable por configuración y no persiste información ni consulta PostgreSQL.
- Pruebas unitarias añadidas con un servidor HTTP local de fixtures; no necesitan Internet, token real ni PostgreSQL.
- Pendiente de ejecución: compilación/pruebas Maven y autenticación real con la credencial privada. No se declara validado en vivo hasta ejecutar esas comprobaciones.
- Antes de publicar o explotar comercialmente el sitio, confirmar la licencia aplicable de TMDB. Se mantienen créditos de TMDB/JustWatch y el aviso oficial.


### Resultado real de verificación — 30 de noviembre de 2026

- mvn -Dtest=TmdbServiceTest,ResourceBundleParityTest verify: BUILD SUCCESS, 5 pruebas aprobadas, 0 fallidas, 0 errores, 0 omitidas. Incluye 3 pruebas del adaptador HTTP con JSON de fixture y 2 pruebas de paridad/localización de bundles.
- mvn -DskipTests package: BUILD SUCCESS. El WAR se generó en target/datebayo-hub.war.
- El XHTML de descubrir pasó análisis XML y el WAR contiene la vista, el servicio compilado y el bundle italiano.
- Prueba real contra TMDB: no ejecutada. El archivo privado esperado existe, pero no se encontró un valor no vacío en TMDB_READ_TOKEN; tampoco apareció en la variable de entorno del proceso. El valor nunca se mostró. El puerto 8082 no tenía Jetty escuchando, así que no se generó captura visual en vivo ni se inició Jetty.
- PostgreSQL no fue consultado ni modificado. No se accedió a productos, clientes, pedidos, inventario, pagos, QR ni rutas/imágenes del catálogo.

La integración queda implementada y comprobada con fixtures; autenticación, portadas y proveedores reales de Perú siguen pendientes de validación con la credencial privada disponible al ejecutar la aplicación.

## 2026-11-30 — Corrección de configuración y presentación de Descubre qué ver

- Causa identificada en esta computadora: el archivo correcto %USERPROFILE%\.datebayo\config.properties existe, pero sus claves son solo datebayo.db.url, datebayo.db.user y datebayo.db.password; no tiene TMDB_READ_TOKEN. La ruta literal escrita como %USERPROFILE%.datebayo\config.properties no existe porque omite la barra invertida.
- AppConfig ahora busca el archivo bajo user.home y USERPROFILE, conserva precedencia por fuente y elimina BOM UTF-8; nunca registra valores.
- Se cambió el buscador y el filtro desplegable por una búsqueda amplia y chips de Todos, Películas, Series y Anime; el logo se limita a 100 px con proporción conservada.
- Las pruebas dirigidas TmdbServiceTest y ResourceBundleParityTest aprobaron 5/5 y verify empaquetó el WAR.
- El intento opt-in real falló antes de enviar HTTP porque el servicio de la JVM no resolvió un TMDB_READ_TOKEN no vacío. No se expuso el token. Jetty 8082 estaba detenido; no se inició porque no se debía abrir acceso a PostgreSQL ni a otros módulos.
- No se modificaron archivos de PostgreSQL, catálogo, imágenes comerciales, inventario, pagos ni datos.

Pendiente de prueba real: agregar la propiedad exacta a la ruta privada y reiniciar la JVM; luego ejecutar el smoke test opt-in documentado en README.

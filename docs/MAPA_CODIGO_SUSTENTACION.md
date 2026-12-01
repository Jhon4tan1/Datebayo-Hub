# Mapa de código para la sustentación — Datebayo Hub

## Arquitectura

    Vista Facelets
       → Managed Bean CDI/JSF (EL, validación y estado)
       → Fachada de aplicación
       → DAO JDBC con PreparedStatement/transacciones
       → PostgreSQL

REST es un flujo complementario: JAX-RS entrega JSON interno y los servicios Java consumen APIs externas.

## CRUD de catálogo

| Capa | Archivo del repositorio | Punto para explicar |
|---|---|---|
| Plantilla | src/main/webapp/WEB-INF/templates/layout.xhtml | ui:insert para title/content/scripts; ui:include para navbar y footer. |
| Vista | src/main/webapp/admin/catalogo.xhtml | ui:composition, componentes JSF, edición y acciones. |
| Bean | src/main/java/com/utp/web/bean/CatalogAdminBean.java | @Named, @ViewScoped, validación y acciones guardar/editar. |
| Fachada | src/main/java/com/utp/controller/facade/AdminFacade.java | Casos de uso administrativos y delegación al DAO. |
| DAO | src/main/java/com/utp/persistence/dao/CatalogDAO.java | INSERT/SELECT/UPDATE parametrizados y borrado seguro. |
| Conexión | src/main/java/com/utp/config/ConnectionPostgresSQL.java | JDBC y propiedades resueltas por AppConfig. |
| Config privada | src/main/java/com/utp/config/AppConfig.java | Carga local; el código no registra valores secretos. |

## Continuidad de las vistas APF2

MIGRACION_APF2.md relaciona las 15 JSP originales con estas pantallas Facelets:

| JSP APF2 | XHTML actual |
|---|---|
| index.jsp | inicio.xhtml, index.xhtml |
| vistasadmin/catalogo.jsp | admin/catalogo.xhtml |
| vistasadmin/clientes.jsp | admin/clientes.xhtml |
| vistasadmin/cupones.jsp | admin/cupones.xhtml |
| vistasadmin/dashboard.jsp | admin/dashboard.xhtml |
| vistasadmin/empleados.jsp | admin/empleados.xhtml |
| vistasadmin/inventario.jsp | admin/inventario.xhtml |
| vistasadmin/pedidos.jsp | admin/pedidos.xhtml |
| vistascliente/carrito.jsp | cliente/carrito.xhtml |
| vistascliente/detalleproducto.jsp | cliente/producto.xhtml |
| vistascliente/perfil.jsp | cliente/perfil.xhtml |
| vistascliente/tienda.jsp | cliente/tienda.xhtml |
| vistaempleado/dashboard.jsp | empleado/dashboard.xhtml |
| vistaempleado/pedidos.jsp | empleado/pedidos.xhtml |
| vistaempleado/perfil.jsp | empleado/perfil.xhtml |

admin/pedidos.xhtml y empleado/pedidos.xhtml incluyen WEB-INF/includes/orders.xhtml.

## Idiomas y aviso oficial

WEB-INF/faces-config.xml configura i18n.messages y los locales. LocaleBean cambia el locale en sesión. Las vistas usan #{msg['...']} sobre seis propiedades: fallback español y ES/EN/PT/FR/IT. En cliente/descubrir.xhtml, la atribución obligatoria se presenta como #{msg['discovery.legal.notice']}; los bundles contienen la traducción correspondiente. ResourceBundleParityTest valida claves usadas y duplicados.

## API REST

### TMDB

    AppConfig → TmdbService → HTTP GET + Bearer → Jackson JSON
       → DiscoveryBean → cliente/descubrir.xhtml

TmdbService usa %USERPROFILE%\\.datebayo\\config.properties a través de AppConfig. No mostrar el token. DiscoveryBean representa búsquedas, filtros, detalles y errores mediante EL. Resultados vacíos sin error muestran discovery.empty; errores de consulta usan discovery.error.*. Los errores de proveedores/géneros se conservan aunque la búsqueda popular responda.

El propietario confirmó búsquedas reales desde IntelliJ. En la última revisión Jetty estaba apagado, por lo que no hubo consulta live repetida. Los tests de fixtures no sustituyen esa comprobación.

### API de cambio

FxBean → ExchangeRateService → HttpJson → ExchangeRate-API USD/PEN → dashboard. Si falla, la vista debe identificar el fallback y no atribuirlo como dato actual del proveedor.

### API interna

- GET /datebayo/api/v1/productos devuelve catálogo JSON.
- GET /datebayo/api/v1/productos/{id} devuelve detalle o 404.
- GET /datebayo/api/v1/admin/estadisticas requiere rol ADMIN.
- RestApplication registra JAX-RS; CatalogResource y StatsResource implementan los recursos.
- admin/dashboard.xhtml usa fetch, procesa response.json() y representa estadísticas.
- La documentación de pruebas registra el manejo de autenticación y permisos; en esta actualización no se inició el servidor.

## PostgreSQL, ejecución y scripts

Jetty usa el contexto /datebayo y el puerto 8082. La base general es datebayo_hub. Instalación desde cero: crear BD, ejecutar database/datebayo.sql, V2, V3, V4; hacer y verificar respaldo; ejecutar V5 y V6. El instalador psql cubre base y V2–V4; V5/V6 siguen el respaldo. DEMO_DATA y V7 son exclusivos de la base de prueba. La migración 001 solo se usa con una versión anterior que necesite esa tabla.

No se aplicaron scripts durante esta revisión. El repositorio local se preparó sin remoto; revisar el commit en GitHub Desktop antes de publicarlo.

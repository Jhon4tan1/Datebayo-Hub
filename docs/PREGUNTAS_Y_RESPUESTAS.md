# Preguntas y respuestas — sustentación Datebayo Hub

## 1. ¿Cómo se relaciona con APF2?
Es la reingeniería de Datebayo Streaming. Conserva catálogo, cuentas/perfiles, usuarios y pedidos y migra las 15 JSP a Facelets, según MIGRACION_APF2.md.

## 2. ¿Qué aporta Facelets?
Una plantilla maestra y fragmentos reutilizables. Las vistas componen layout.xhtml; pedidos de administrador y empleado comparten un mismo include.

## 3. ¿Cómo se separan responsabilidades?
XHTML presenta la vista, EL enlaza propiedades/acciones, el Managed Bean valida, la fachada coordina, el DAO usa JDBC y PostgreSQL persiste.

## 4. ¿Cómo funciona el CRUD?
catalogo.xhtml enlaza el formulario con CatalogAdminBean. AdminFacade coordina la operación y CatalogDAO guarda con SQL parametrizado. Si el producto tiene historial, el borrado seguro evita destruir referencias.

## 5. ¿Cómo se aplican idiomas?
faces-config.xml registra i18n.messages; español es predeterminado y hay cinco idiomas. El aviso oficial TMDB ahora usa la clave discovery.legal.notice en los seis bundles.

## 6. ¿Qué hace el módulo TMDB?
TmdbService consume HTTP con Bearer, procesa JSON con Jackson y DiscoveryBean presenta películas, series, detalles y proveedores reportados para Perú dentro de JSF. El propietario confirma búsquedas reales desde IntelliJ; en esta última sesión Jetty no estaba activo y no repetimos la llamada.

## 7. ¿Qué ocurre con errores y búsquedas vacías?
La API distingue autorización, límite de solicitudes, error del servidor, timeout, conexión, respuesta inválida y 404. Una lista vacía sin error muestra “sin resultados”; errores de filtros no se borran si otra consulta termina bien. Las pruebas dirigidas de fixtures no llaman a TMDB.

## 8. ¿Qué APIs REST internas existen?
Catálogo, detalle e indicadores administrativos producen JSON. El dashboard consulta las estadísticas y las muestra; los indicadores requieren sesión ADMIN.

## 9. ¿Qué ocurre si falta DNI o consulta externa?
No se integró una API DNI no verificada. El registro manual valida formato. No se simulan respuestas RENIEC.

## 10. ¿Los pagos son automáticos?
No. Se registra el comprobante y un empleado autorizado valida manualmente. No hay pasarela ni pagos reales.

## 11. ¿Cómo se protegen las credenciales?
Contraseñas de usuario se guardan como hashes; credenciales digitales se cifran con AES-GCM. Tokens, claves AES y configuración de BD permanecen fuera de Git.

## 12. ¿Qué pruebas se han realizado?
CUMPLIMIENTO_RUBRICA.md contiene resultados históricos de Maven/Jetty/PostgreSQL. En este cierre se añadieron pruebas dirigidas de traducciones y errores/no-resultados TMDB, pero no se ejecutaron: no se encontró Maven en PATH ni un mvn.cmd integrado en las rutas revisadas. No se repitieron aceptaciones ni se conectó a PostgreSQL.

## 13. ¿Dónde se ejecuta?
Jetty usa 8082 y el contexto /datebayo. La URL local es http://localhost:8082/datebayo/. README ya documenta ese valor.

## 14. ¿Qué scripts SQL se aplican?
En base nueva: crear BD, datebayo.sql, V2, V3, V4; respaldo; V5 y V6. DEMO_DATA es opcional y restringido a datebayo_hub_v3_prueba. V7 no es parte de la instalación general.

## 15. ¿Ya está publicado en GitHub?
No. El repositorio local main contiene el commit inicial corregido y no tiene remoto. La publicación sigue pendiente del titular; se preparó sin subir archivos.

## 16. ¿Está garantizada una calificación de 20/20?
No. La rúbrica la califica el docente. Además de la calidad técnica, aún debe publicarse el repositorio requerido y realizarse la sustentación.

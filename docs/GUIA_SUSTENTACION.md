# Guía de sustentación — Datebayo Hub

Proyecto Final individual · Desarrollo Web Integrado · Semana 18.

Esta guía organiza una demostración breve con evidencias reales. El repositorio público forma parte de la consigna oficial; debe publicarlo y revisarlo el titular. Este trabajo no realizó un `git push`.

## Preparación antes de exponer

1. Usa una base local nueva `datebayo_hub`; desde PowerShell ejecuta `psql -U postgres -d postgres -v ON_ERROR_STOP=1 -f database/instalar_datebayo_hub.psql`. No pruebes sobre una base de producción.
2. Configura la conexión PostgreSQL local. La clave de inventario se crea automáticamente de forma persistente en el perfil del usuario, si la base no contiene credenciales cifradas previas.
3. Ejecuta `mvn clean verify` y `mvn clean jetty:run`; confirma que abre `http://localhost:8081/datebayo/`.
4. Comprueba inicio público, los cinco idiomas, roles, API interna y catálogo. Español es el idioma inicial. No prometas el flujo de pago si no cargaste un comprobante de prueba.
5. El registro de cliente y empleado captura el DNI manualmente y valida solo su formato; no consulta datos personales en servicios externos.
6. Prepara un producto de prueba marcado `DEMO`. No cargues cuentas de streaming reales ni afirmes que hay una integración con un juego.
7. Toma capturas de la versión que realmente ejecutaste; las imágenes de una versión anterior no son evidencia del rediseño final.

Las cuentas sembradas en la base son solo para demostración local:

Cuentas ficticias: sus contraseñas no se incluyen en este repositorio; solicitar acceso por canal privado.

Las contraseñas de demostración no se incluyen en el parche; mantenlas solo en tu configuración local.

No reutilices estas cuentas de prueba en instalaciones públicas. Cambia sus contraseñas o elimina los usuarios antes de desplegar el sitio fuera de localhost.

## Rúbrica: recorrido sugerido por criterio

| Criterio oficial (4 puntos) | Qué mostrar | Archivos para explicar |
|---|---|---|
| 1. Plantilla maestra Facelets | Abre `inicio.xhtml` y `cliente/tienda.xhtml`; señala `ui:composition`, `ui:define`, `ui:include` y la misma barra/pie. | `WEB-INF/templates/layout.xhtml`, `WEB-INF/includes/` |
| 2. Resource Bundles | Cambia ES, EN, PT, FR e IT en ejecución y muestra mensajes traducidos, no solo el menú. | `faces-config.xml`, `LocaleBean.java`, `messages_{es,en,pt,fr,it}.properties` |
| 3. EL + Managed Beans | Haz búsqueda AJAX, abre ficha, ejecuta acción de carrito o CRUD; muestra expresión `#{...}` y método enlazado. | `web/bean/StoreBean.java`, `CartBean.java`, `CatalogAdminBean.java` |
| 4. REST y JSON | Abre `/api/v1/productos`; luego muestra el dashboard usando `/api/v1/admin/estadisticas`. Explica cómo se presenta un error cuando no hay BD. | `RestApplication.java`, `CatalogResource.java`, `StatsResource.java`, `HttpJson.java` |
| 5. Reingeniería, mejora y sustentación | Compara una JSP del APF2 con su XHTML, enseña la matriz en `MIGRACION_APF2.md` y un CRUD. | `docs/MIGRACION_APF2.md`, `docs/CUMPLIMIENTO_RUBRICA.md` |

## Guion de 8–10 minutos

1. **Contexto:** explica que Datebayo Hub continúa el dominio de Datebayo Streaming/APF2 y cambia JSP por JSF/Facelets.
2. **Inicio y visual:** muestra las dos divisiones, el diseño adaptable y cambia a inglés/tema claro.
3. **Tienda:** explora productos reales de la tabla, búsqueda/categoría/división, ficha y conversión indicativa USD.
4. **API:** muestra JSON del catálogo. Indica que el gráfico obtiene estadísticas del API REST interno y exige rol ADMIN.
5. **Cliente:** registra o inicia sesión, demuestra carrito/cupón y los campos ID/servidor de una solicitud gaming. Aclara que se registra para atención manual.
6. **Empleado:** presenta cómo el pago se valida manualmente y cómo se registra la atención de una solicitud. No hay cobro ni top-up automáticos.
7. **Administrador:** recorre dashboard y CRUD. El borrado físico se limita a productos sin ventas/cuentas; los que tienen historial se pausan.
8. **Arquitectura:** sigue el flujo XHTML → Managed Bean → Facade → DAO → PostgreSQL y enseña los cinco puntos de la rúbrica.

## Preguntas probables y respuestas breves

1. **¿Qué problema resuelve JSF frente a JSP?** JSP permite mezclar scriptlets con HTML. JSF organiza la vista como componentes Facelets vinculados a beans y aporta conversión, validación, navegación y AJAX.
2. **¿Qué es Facelets?** Es el sistema de vistas de Jakarta Faces basado en XHTML; aquí reutiliza una plantilla y fragmentos sin scriptlets.
3. **¿Qué diferencia hay entre `ui:insert`, `ui:define` y `ui:include`?** `insert` deja una sección en la plantilla, `define` la rellena desde una vista y `include` incorpora un fragmento.
4. **¿Para qué se usa `ui:param`?** Para pasar valores a una plantilla o fragmento, como título, icono o ruta.
5. **¿Cómo cambia el idioma?** `LocaleBean` guarda uno de los cinco locales en sesión; `faces-config.xml` define el bundle y `f:view` usa ese locale durante el render. El español es el predeterminado.
6. **¿Qué es EL?** Expression Language enlaza componentes con propiedades/acciones Java, por ejemplo `#{cartBean.add(p.idProduct)}`.
7. **¿Por qué hay distintos scopes?** `SessionScoped` conserva usuario/idioma/carrito, `ViewScoped` conserva el estado AJAX de una pantalla y `RequestScoped` evita guardar datos efímeros entre solicitudes.
8. **¿Dónde está MVC?** Las vistas son XHTML, los controladores de interfaz son Managed Beans, el dominio está en entidades/DTO y el acceso a datos se concentra en DAO.
9. **¿Qué hacen las fachadas?** Coordinan uno o más DAOs para ejecutar un caso de uso sin que el Managed Bean conozca SQL.
10. **¿Cómo evita la compra una carrera de stock?** Descuenta dentro de una transacción con `UPDATE ... WHERE cantidad_disponible >= ?`; si no hay unidades, revierte venta/detalles.
11. **¿Cómo se maneja un pago?** La aplicación guarda método y comprobante; un empleado/admin revisa y aprueba o rechaza. No hay pasarela de pago real.
12. **¿Qué API externa se usa?** ExchangeRate-API entrega una tasa JSON para mostrar conversión orientativa. Los datos del registro se ingresan manualmente y no se envían a una API de identidad.
13. **¿Qué ocurre si una API falla?** `HttpJson` distingue errores de conexión, tiempo de espera, códigos HTTP y JSON inválido; la interfaz presenta un mensaje y permite seguir cuando corresponde.
14. **¿Por qué se cachea la tasa?** El proveedor la actualiza una vez al día; el caché evita solicitudes por cada render y conserva temporalmente el último valor conocido si hay un fallo.
15. **¿Qué rutas propias expone JAX-RS?** Catálogo público y estadísticas protegidas; no hay proxy propio para republicar la tasa de un tercero.
16. **¿Cómo guardas contraseñas de usuario?** PBKDF2 con sal e iteraciones; se verifica el hash, no se guarda la contraseña de login como texto.
17. **¿Cómo proteges credenciales externas de inventario?** AES-GCM con nonce aleatorio y una clave local persistente de 32 bytes con permisos privados. Solo se genera si no hay credenciales cifradas con una clave anterior.
18. **¿Qué pasa si pierdes la clave AES?** Los datos cifrados dejan de poder descifrarse; por eso la clave debe respaldarse en un gestor seguro y no rotarse sin migración.
19. **¿Cómo se controla el acceso?** `AuthFilter` verifica rol según URL; el DAO de perfil filtra las ventas por el ID del cliente autenticado.
20. **¿Qué ocurre al eliminar un producto?** Se borra físicamente solo si no tiene ventas ni cuentas vinculadas; en los demás casos se pausa para mantener el historial.
21. **¿Datebayo Hub completa una recarga gaming?** No. Guarda ID de jugador/servidor y estado para que el equipo la procese manualmente; el botón solo registra una atención confirmada por una persona.
22. **¿Cómo despliegas?** Maven empaqueta un WAR y el plugin Jetty EE10 arranca en `/datebayo`; Faces, CDI, EL y JAX-RS se aportan como implementaciones.
23. **¿Qué diferencia hay entre el SQL de instalación y una migración?** El script de instalación crea/alinea un entorno nuevo; la migración añade una tabla no destructiva a la base JSF previa.
24. **¿Qué falta para llamarlo listo para producción comercial?** Pasarela autorizada, proveedor de top-up, contratos/licencias, gestión de secretos operativa, pruebas de carga/seguridad y publicación/despliegue revisados.

## Evidencias que deben adjuntarse después de la demo

- Salida de `mvn clean verify`.
- Log de arranque Jetty y URL de la aplicación.
- Capturas nuevas de inicio, tienda, compra/solicitud, panel y móvil.
- Resultado de `/api/v1/productos` y de estadísticas con sesión autorizada/no autorizada.
- Pruebas por rol y traducción registradas en una tabla con resultado real.

No marques una evidencia como aprobada solo porque el código contiene el método; ejecútala en la máquina de sustentación.
# Reingeniería APF2 → Datebayo Hub

El proyecto conserva el dominio de Datebayo Streaming (catálogo, cuentas/perfiles, usuarios, pedidos, pagos e inventario) y reemplaza JSP/servlets por Facelets, Managed Beans CDI, fachadas y DAOs JDBC. Esta tabla se obtuvo comparando el árbol `analysis/legacy` (proyecto JSP original) con el código activo.

| Página APF2 (JSP) | Vista final Facelets | Alcance trasladado / mejorado | Verificación necesaria |
|---|---|---|---|
| `index.jsp` | `inicio.xhtml`, `index.xhtml` | Inicio público nuevo; login/registro quedan en vista separada. | Navegación de bienvenida, login y retorno por rol. |
| `vistasadmin/catalogo.jsp` | `admin/catalogo.xhtml` | Alta, edición, pausa o borrado seguro por referencias. | CRUD y eliminación con/sin historial. |
| `vistasadmin/clientes.jsp` | `admin/clientes.xhtml` | Consulta, edición y bloqueo de clientes. | Permisos y persistencia. |
| `vistasadmin/cupones.jsp` | `admin/cupones.xhtml` | Campañas y cupones vinculados. | Crear, editar, validar y aplicar cupón. |
| `vistasadmin/dashboard.jsp` | `admin/dashboard.xhtml` | Indicadores de ventas y gráfico alimentado por REST interno. | Sesión admin y API de estadísticas. |
| `vistasadmin/empleados.jsp` | `admin/empleados.xhtml` | Alta/edición/baja lógica y roles de empleados. | CRUD, unicidad de usuario/código y control de acceso. |
| `vistasadmin/inventario.jsp` | `admin/inventario.xhtml` | Cuentas/perfiles, ajuste de stock y protección de credenciales. | AES-GCM con clave local y consistencia de cantidades. |
| `vistasadmin/pedidos.jsp` | `admin/pedidos.xhtml` | Revisión de pago, aprobación/rechazo e historial. | Comprobante, restauración de stock y estado final. |
| `vistascliente/carrito.jsp` | `cliente/carrito.xhtml` | Carrito de sesión, cupón, datos de juego por artículo y carga de comprobante. | Cliente autenticado, límites del archivo y datos requeridos. |
| `vistascliente/detalleproducto.jsp` | `cliente/producto.xhtml` | Ficha del producto con precio/stock del catálogo. | ID válido, sin stock y conversión de moneda. |
| `vistascliente/perfil.jsp` | `cliente/perfil.xhtml` | Historial y credenciales solo de compras propias entregadas. | Aislamiento por cliente y datos cifrados. |
| `vistascliente/tienda.jsp` | `cliente/tienda.xhtml` | Catálogo público, búsqueda, categorías y divisiones Streaming/Gaming. | Filtros y respuesta vacía/BD no disponible. |
| `vistaempleado/dashboard.jsp` | `empleado/dashboard.xhtml` | Resumen operativo por rol. | Sesión empleado y cifras de BD. |
| `vistaempleado/pedidos.jsp` | `empleado/pedidos.xhtml` | Validación de pagos asignados y registro de solicitudes atendidas. | Acceso por responsable y flujo manual gaming. |
| `vistaempleado/perfil.jsp` | `empleado/perfil.xhtml` | Consulta/edición del perfil laboral. | Validación de identidad y persistencia. |

## Cambios de arquitectura

1. **Vista:** cada pantalla usa la plantilla maestra Facelets; formularios usan componentes JSF y mensajes i18n.
2. **Control:** Managed Beans usan scopes de petición/vista/sesión, evitando poner lógica SQL en XHTML.
3. **Aplicación:** fachadas coordinan casos de uso y DAOs implementan consultas con `PreparedStatement`.
4. **Persistencia:** operaciones de compra y stock usan transacciones; pagos se revisan manualmente.
5. **REST:** Jersey/JAX-RS sirve el catálogo y estadísticas; los servicios externos procesan JSON y errores HTTP.
6. **Seguridad:** filtro por rol, hash PBKDF2 para claves de usuarios y AES-GCM para credenciales de inventario.

## Esquema PostgreSQL

`database/datebayo.sql` instala un esquema coherente con los DAOs de la aplicación JSF. El SQL pegado del APF2 contiene tablas y nombres alternativos; no debe ejecutarse sobre una base con datos reales sin una migración revisada columna por columna. La migración de Hub crea únicamente `solicitud_servicio` y no borra ventas existentes. Antes de reutilizar una base APF2, respalda y verifica todas las relaciones y constraints en un entorno local.

## Límite de la comparación

La tabla confirma correspondencia de páginas y acciones por inspección del código. No equivale a una prueba funcional de PostgreSQL, Jetty o servicios externos. Marca cada fila como verificada solo después de completar el caso correspondiente en `GUIA_SUSTENTACION.md`.

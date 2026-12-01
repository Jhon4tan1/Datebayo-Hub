# Aplicar Datebayo Hub — Parche V3

El ZIP contiene **solo archivos nuevos o modificados** respecto de la copia V2 del workspace en `%USERPROFILE%\OneDrive\Documentos\ChatGPT\DatebayoStreamingFinal`. La ruta funcional de IntelliJ documentada por el usuario es `C:\java\nuevodesarollo\DatebayoStreamingFinal`; el acceso aislado de esta sesión no permitió comparar directamente contra esa carpeta. Antes de combinarlo allí, comprueba que conserva las modificaciones del workspace. No es un proyecto completo y no requiere reconfigurar Maven, JDK, Jetty ni las credenciales.

## 1. Conserva el servidor activo

El parche no se ha aplicado a la carpeta que usa IntelliJ y el Jetty activo en 8081 no se detuvo.

1. Para revisar el parche ahora, trabaja sobre una copia independiente del proyecto y usa el puerto 8082. Así no recargas ni interrumpes el servidor de 8081.
2. Cuando decidas actualizar la carpeta que usa IntelliJ, respáldala sin copiar datos privados. Aplica los archivos durante una ventana de actualización en la que puedas reiniciar Jetty; no extraigas el ZIP sobre el servidor activo.
3. No borres ni reemplaces `src/main/resources/config.local.properties`, `.idea`, `target`, comprobantes ni las carpetas externas de cargas.

## 2. Combina el parche en la copia de validación

1. Extrae `DatebayoHub-Catalogo-V3-Parche.zip` en la **raíz** de la copia, donde está `pom.xml`.
2. Acepta combinar directorios y reemplazar los mismos archivos fuente. El parche no incluye `pom.xml`, `config.local.properties` ni archivos de configuración del IDE.
3. Ejecuta `.\ELIMINAR-DNI-SERVICE.ps1` desde la raíz de la copia. Elimina el servicio de consulta de identidad no verificado y sus claves `datebayo.api.dni.*`; conserva PostgreSQL y las otras opciones locales. El registro usa ingreso manual y validación de formato.
4. Revisa `git status` para confirmar los cambios del catálogo V3, la documentación y la eliminación de `DniService.java`.

## 3. Prueba la migración sin tocar la base activa

La migración V3 no se ha ejecutado. No la apliques a la base que usa el servidor activo durante esta revisión. Para validarla, usa una copia aislada de la base V2 `datebayo_hub`.

1. Exporta un respaldo de esa copia desde pgAdmin (**clic derecho en la base → Backup…**).
2. Selecciona la copia y abre **Tools → Query Tool**.
3. Ejecuta una sola vez `database/migrations/V3_correcciones_catalogo.sql`.
4. Confirma que pgAdmin termina sin errores. El script usa una transacción; ante un error PostgreSQL revierte la ejecución.

No ejecutes otra vez `database/datebayo.sql`, `001-datebayo-hub.sql` ni `V2_mejoras_comerciales.sql` sobre una base ya instalada. No se crea otra base ni se altera la base APF2 anterior.

## 4. Ejecuta la copia con IntelliJ y Maven

1. Abre en IntelliJ la copia de validación que contiene `pom.xml`.
2. En Maven pulsa **Reload All Maven Projects**. Conserva el JDK; configura el conector de esta copia en puerto 8082 para no competir con el Jetty activo.
3. Conserva la configuración local PostgreSQL. La contraseña permanece en `config.local.properties` o `DATEBAYO_DB_PASSWORD`; no la copies al parche ni a GitHub.
4. Ejecuta `mvn clean verify` y luego `mvn clean jetty:run`.
5. Abre `http://localhost:8082/datebayo/` y revisa división, categoría, búsqueda y tarjetas.
6. Con una cuenta administradora de demostración local, comprueba imagen, precio, descripción, notas internas, stock y estado. Las filas alias quedan como históricos y no se editan ni eliminan.

Antes de activar ventas comerciales, revisa `es_demo`, la verificación comercial y el stock. La migración no convierte el inventario comercial en inventario ficticio.

## 5. Revisión visual pendiente

La pestaña de navegador observada durante esta actualización corresponde a la versión V2 que sigue activa en 8081; todavía muestra el aviso académico anterior. La V3 del parche retira ese texto de las vistas comerciales y conserva avisos legales y etiquetas de demostración. La tienda V3 en escritorio y móvil, con la base aislada, aún requiere revisión visual completa: comprobar las 52 tarjetas, carga de imágenes, alturas, categorías únicas y ausencia de notas internas. Registra esa evidencia en `PROGRESO.md`; aplicar el ZIP no cuenta como prueba visual.

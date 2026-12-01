# Guía de continuidad y sostenibilidad técnica

Documento operativo para mantener Datebayo Hub después de la entrega académica. Describe prácticas recomendadas; no afirma que exista infraestructura comercial o personal de operación.

## 1. Entornos separados

- Mantén desarrollo, evaluación y producción en bases PostgreSQL distintas.
- Ejecuta primero `database/datebayo.sql` o una migración sobre una copia de respaldo.
- Conserva una versión anterior del WAR y anota versión, fecha, esquema y variables necesarias antes de actualizar.
- Usa JDK 17+ y mantén el nivel de compilación en 17 hasta aprobar el cambio de plataforma.

## 2. Datos y respaldos

- Define política de respaldo según el uso real, cifra los respaldos que salgan del servidor y prueba la restauración en una base aislada.
- Nunca uses información personal real para pruebas de interfaz; anonimiza los datos copiados.
- Conserva las ventas por integridad/historial y pausa productos relacionados en lugar de borrarlos.
- Limpia comprobantes de prueba después de la sustentación con la política de retención aprobada por el propietario.

## 3. Secretos y cuentas

- Guarda la contraseña de PostgreSQL en un gestor local de secretos; no uses proveedores de consulta de identidad por DNI.
- Restringe acceso al servidor y al volumen `datebayo-uploads`.
- Respalda `~/.datebayo/credentials.key` por un canal separado del respaldo de base de datos; perderla impide recuperar esos secretos. No se debe regenerar si hay ciphertext previo.
- Cambia/elimina las cuentas sembradas de demostración antes de cualquier despliegue compartido.
- Rota credenciales con procedimiento de re-cifrado; no cambies la clave sin migrar los datos cifrados.

## 4. APIs externas y límites

- Si cambia la respuesta de ExchangeRate-API, prueba `HttpJson`, `ApiException` y los mensajes de los cinco Resource Bundles; ES/EN mantienen prioridad académica.
- Al agregar una clave visible, actualiza `messages.properties` y los cinco archivos localizados; comprueba placeholders `{0}`/`{1}` y vuelve a probar el selector JSF.
- Muestra la atribución del proveedor de tasa y respeta sus términos vigentes; la aplicación solo necesita presentar conversión al usuario y no expone un endpoint proxy.
- El tipo de cambio es informativo; no lo uses como liquidación contable ni promesa de precio.
- Mantén los datos de identificación de ingreso manual; Datebayo Hub no consulta RENIEC ni otros servicios de búsqueda de identidad.
- No integres una recarga real ni cobro hasta contar con API, autorización, credenciales y flujo de conciliación del proveedor.

## 5. Mantenimiento de software

- Actualiza dependencias Jakarta/Jetty/PostgreSQL dentro de la línea compatible con EE10; revisa compatibilidad antes de migrar a EE11.
- Revisa cambios de esquema con migraciones pequeñas, versionadas e idempotentes; no uses `DROP` para corregir instalaciones con datos reales.
- Mantén preparada una matriz de regresión por rol: visitante, cliente, empleado y administrador.
- Comprueba traducciones sincronizadas al introducir claves de mensaje.
- Usa `PreparedStatement`, validación servidor, filtros de rol y log sin contraseñas, tokens, comprobantes ni datos de jugador.

## 6. Operación y servicio

- Vigila logs del servidor, uso de disco para comprobantes, conexiones PostgreSQL y expiración de tokens.
- Define contacto responsable, horario de soporte y proceso de incidentes antes de uso público.
- Los pedidos de top-up son solicitudes manuales; el personal debe confirmar el servicio real fuera de la plataforma antes de registrar su atención.
- Los pagos se revisan manualmente; el recibo cargado no representa confirmación bancaria.

## 7. Revisión anual o antes de una defensa

1. Revisa la consigna vigente y confirma que esta guía no reemplaza nuevos requisitos del docente.
2. Ejecuta build, flujo por roles, API y pruebas de restauración sobre ambiente aislado.
3. Elimina cuentas/datos temporales y renueva tokens vencidos.
4. Verifica permisos y términos de APIs, marcas e imágenes.
5. Actualiza capturas y documentación solo después de observar la versión actual ejecutándose.

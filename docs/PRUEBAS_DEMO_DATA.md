# Datos de demostración de Datebayo Hub

## Aplicación

`database/DEMO_DATA.sql` está limitado mediante una guarda a `datebayo_hub_v3_prueba`. Comprueba los objetos de las migraciones V2–V6 y requiere un administrador y el rol CLIENTE. Es transaccional e idempotente; no reinicia la base, no borra registros y no actualiza las filas existentes de clientes, empleados, cupones o métodos de pago.

Ejecuta primero las pruebas automatizadas que escriben datos. Después, conecta pgAdmin 4 a `datebayo_hub_v3_prueba`, abre Query Tool para esa base, carga `database/DEMO_DATA.sql` y ejecútalo una vez. No ejecutes nuevamente `database/datebayo.sql` ni las migraciones para cargar estos datos.

Desde una terminal con `psql`, el comando es:

```powershell
& 'C:\Program Files\PostgreSQL\18\bin\psql.exe' `
  -h localhost -p 5432 -U postgres `
  -d datebayo_hub_v3_prueba -v ON_ERROR_STOP=1 `
  -f 'C:\java\Desarrolloweb\datebayo-v3-work\database\DEMO_DATA.sql'
```

Si el usuario local de PostgreSQL no es `postgres`, reemplaza solo ese nombre por el usuario configurado para la conexión de Datebayo. No escribas la contraseña en el comando ni en el archivo SQL; usa el mecanismo local de autenticación/pgAdmin que ya tienes configurado.

## Qué incorpora

- 20 clientes de demostración con correo bajo `example.invalid`, sin DNI ni teléfono.
- 50 pedidos repartidos en cinco estados; cada pedido usa el producto de recarga marcado como demo `DH-21`, un ID de jugador ficticio y una referencia `DEMO_DATA_SIN_PAGO_REAL_*`.
- 50 filas de pago y 50 comprobantes que apuntan a una página privada de aviso: **no se realizó, recibió ni validó ningún pago o transferencia**. No contienen recibos, QR ni capturas bancarias.
- 3 cupones vigentes, 2 vencidos y 2 inactivos; los cupones/campañas previos quedan sin cambios.
- Unidades de perfil, cuentas completas y códigos digitales de demostración. Sus credenciales se almacenan cifradas y solo usan datos ficticios.
- Movimientos de entrada, reserva, asignación y liberación enlazados a los pedidos.

El script suma existencias de forma aditiva solo en filas elegibles. Si un producto tiene stock, cuentas o unidades manuales, los conserva y no los reemplaza. Dos productos de perfil y una suscripción se dejan agotados intencionalmente. Para la base revisada, `DH-21` tenía 2 unidades disponibles antes del seed y terminó con 22 disponibles y 20 reservadas después de contabilizar los 50 pedidos ficticios.

## Verificación posterior

Estas consultas son de solo lectura y no exponen credenciales ni datos bancarios:

```sql
SELECT current_database();

SELECT COUNT(*) AS clientes_demo
FROM usuario
WHERE correo LIKE 'demo.seed.client%@example.invalid';

SELECT estado, COUNT(*) AS pedidos_demo
FROM venta
WHERE numero_venta LIKE 'DEMO-DATA-2026-%'
GROUP BY estado
ORDER BY estado;

SELECT p.sku, i.cantidad_disponible, i.cantidad_reservada
FROM producto p
JOIN inventario i USING (id_producto)
WHERE p.sku IN ('DH-02','DH-16','DH-21','DH-37','DH-38','DH-39','DH-40','DH-41')
ORDER BY p.sku;
```

El resultado de `current_database()` debe ser exactamente `datebayo_hub_v3_prueba`. El script no necesita ni lee `configuracion_pago`; conserva Yape, Plin, BBVA y sus archivos QR existentes. No publiques `.datebayo/config.properties`, `config.local.properties`, la clave AES local, comprobantes subidos, archivos QR ni respaldos. El SQL contiene valores cifrados generados para demo, no credenciales ni datos de pago reales.

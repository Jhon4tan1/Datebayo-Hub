-- Datebayo Hub - datos de demostracion ficticios (DEMO_DATA)
-- Solo para la base datebayo_hub_v3_prueba. No vacia, reinicia ni altera
-- filas existentes de clientes, empleados, cupones o configuracion_pago.
-- Las cuentas/codigos usan AES-GCM y huellas generadas exclusivamente para demo.
-- Ningun pago, QR o transferencia real esta incluido.
-- Ejecutar una vez despues de finalizar las pruebas automatizadas.
-- Re-ejecutable: las filas y movimientos DEMO_DATA se identifican por marcas estables.

BEGIN;
SELECT pg_advisory_xact_lock(hashtext('datebayo-hub-demo-data-v1'));

DO $guard$
DECLARE
    demo_order_count INTEGER;
    demo_client_count INTEGER;
BEGIN
    IF current_database() <> 'datebayo_hub_v3_prueba' THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: la base activa no es datebayo_hub_v3_prueba';
    END IF;
    IF to_regclass('public.usuario') IS NULL OR to_regclass('public.usuario_rol') IS NULL
       OR to_regclass('public.producto') IS NULL OR to_regclass('public.inventario') IS NULL
       OR to_regclass('public.venta') IS NULL OR to_regclass('public.pago') IS NULL
       OR to_regclass('public.comprobante_pago') IS NULL
       OR to_regclass('public.inventario_movimiento') IS NULL
       OR to_regclass('public.inventario_unidad_digital') IS NULL
       OR to_regclass('public.campania_descuento') IS NULL OR to_regclass('public.cupon') IS NULL THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: faltan tablas requeridas de las migraciones V2-V6';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public'
                   AND table_name='comprobante_pago' AND column_name='sha256') THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: falta la columna V5 comprobante_pago.sha256';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.pago'::regclass
                   AND contype='c' AND pg_get_constraintdef(oid) LIKE '%cancelado%') THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: falta el estado de cancelacion V6';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM usuario_rol ur JOIN rol r USING(id_rol)
                   WHERE upper(r.nombre)='ADMIN') THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: se requiere un administrador para la auditoria';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM usuario_rol ur JOIN rol r USING(id_rol)
                   WHERE upper(r.nombre)='CLIENTE') THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: falta el rol CLIENTE';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM producto p JOIN tipo_producto t USING(id_tipo_producto)
                   WHERE p.sku='DH-21' AND p.estado='publicado'
                     AND p.es_demo=TRUE AND t.codigo='RECARGA') THEN
        RAISE EXCEPTION 'DEMO_DATA bloqueado: DH-21 debe seguir publicado como RECARGA ficticia';
    END IF;
    SELECT COUNT(*) INTO demo_order_count
      FROM venta WHERE numero_venta LIKE 'DEMO-DATA-2026-%';
    IF demo_order_count NOT IN (0,50) THEN
        RAISE EXCEPTION 'DEMO_DATA detecto un conjunto parcial de pedidos (%); no lo modifica', demo_order_count;
    END IF;
    SELECT COUNT(*) INTO demo_client_count
      FROM usuario WHERE correo LIKE 'demo.seed.client%@example.invalid';
    IF demo_client_count NOT IN (0,20) THEN
        RAISE EXCEPTION 'DEMO_DATA detecto un conjunto parcial de clientes (%); no lo modifica', demo_client_count;
    END IF;
    IF demo_order_count=50 AND demo_client_count<>20 THEN
        RAISE EXCEPTION 'DEMO_DATA detecto pedidos sin el conjunto completo de clientes; no lo modifica';
    END IF;
END;
$guard$;

CREATE TEMP TABLE _demo_ctx ON COMMIT DROP AS
SELECT
  (SELECT u.id_usuario FROM usuario u JOIN usuario_rol ur USING(id_usuario)
     JOIN rol r USING(id_rol) WHERE upper(r.nombre)='ADMIN' AND u.estado='activo'
     ORDER BY u.id_usuario LIMIT 1) AS admin_id,
  (SELECT id_rol FROM rol WHERE upper(nombre)='CLIENTE' LIMIT 1) AS client_role_id,
  (SELECT id_empleado FROM empleado WHERE estado_laboral='activo' ORDER BY id_empleado LIMIT 1) AS employee_id;

DO $guard$
BEGIN
    IF (SELECT admin_id FROM _demo_ctx) IS NULL OR (SELECT client_role_id FROM _demo_ctx) IS NULL THEN
        RAISE EXCEPTION 'DEMO_DATA requiere un ADMIN activo y el rol CLIENTE';
    END IF;
END;
$guard$;

-- Agrega filas de inventario solo donde no existan; nunca inicializa ni reemplaza stock existente.
INSERT INTO inventario(id_producto,cantidad_disponible,cantidad_reservada,stock_minimo)
SELECT p.id_producto,0,0,0
FROM producto p
WHERE p.estado='publicado'
   OR p.sku IN ('DH-27','DH-28','DH-29','DH-30','DH-45')
ON CONFLICT(id_producto) DO NOTHING;

-- Veinte clientes sinteticos, sin DNI ni telefono. El hash no permite iniciar sesion con
-- una contrasena conocida; los correos usan el dominio reservado .invalid.
INSERT INTO usuario(nombres,apellidos,correo,password_hash,telefono,dni,estado,fecha_registro)
SELECT 'Cliente Demo '||lpad(n::text,2,'0'),'Registro Ficticio',
       'demo.seed.client'||lpad(n::text,2,'0')||'@example.invalid',
       'pbkdf2$120000$T7uTsXxGq27Cd21dCepFIA==$sGZOR8JdOJKLmSKoHZ+miNDIxc7qwuPTl4W1Sshqlmg=',
       NULL,NULL,'activo',CURRENT_TIMESTAMP - make_interval(days => 45 + (n % 10))
FROM generate_series(1,20) AS n
ON CONFLICT(correo) DO NOTHING;

INSERT INTO usuario_rol(id_usuario,id_rol)
SELECT u.id_usuario,ctx.client_role_id
FROM usuario u CROSS JOIN _demo_ctx ctx
WHERE u.correo LIKE 'demo.seed.client%@example.invalid'
  AND NOT EXISTS (SELECT 1 FROM usuario_rol ur
                  WHERE ur.id_usuario=u.id_usuario AND ur.id_rol=ctx.client_role_id)
ON CONFLICT DO NOTHING;

-- Cupones de demo: tres vigentes, dos vencidos y dos inactivos. Los ya existentes no se actualizan.
CREATE TEMP TABLE _demo_coupon_seed ON COMMIT DROP AS
SELECT * FROM (VALUES
 ('DEMO_DATA_ACTIVA_10','DEMO_DATA Campania activa 10',10.00::numeric,CURRENT_TIMESTAMP-INTERVAL '10 days',CURRENT_TIMESTAMP+INTERVAL '30 days','activa'::varchar,'activo'::varchar),
 ('DEMO_DATA_ACTIVA_15','DEMO_DATA Campania activa 15',15.00::numeric,CURRENT_TIMESTAMP-INTERVAL '5 days',CURRENT_TIMESTAMP+INTERVAL '20 days','activa'::varchar,'activo'::varchar),
 ('DEMO_DATA_ACTIVA_05','DEMO_DATA Campania activa 05',5.00::numeric,CURRENT_TIMESTAMP-INTERVAL '1 day',CURRENT_TIMESTAMP+INTERVAL '15 days','activa'::varchar,'activo'::varchar),
 ('DEMO_DATA_VENCIDA_10','DEMO_DATA Campania vencida 10',10.00::numeric,CURRENT_TIMESTAMP-INTERVAL '45 days',CURRENT_TIMESTAMP-INTERVAL '2 days','activa'::varchar,'activo'::varchar),
 ('DEMO_DATA_VENCIDA_20','DEMO_DATA Campania vencida 20',20.00::numeric,CURRENT_TIMESTAMP-INTERVAL '50 days',CURRENT_TIMESTAMP-INTERVAL '1 day','activa'::varchar,'activo'::varchar),
 ('DEMO_DATA_INACTIVA_10','DEMO_DATA Campania inactiva 10',10.00::numeric,CURRENT_TIMESTAMP-INTERVAL '2 days',CURRENT_TIMESTAMP+INTERVAL '25 days','inactiva'::varchar,'inactivo'::varchar),
 ('DEMO_DATA_INACTIVA_05','DEMO_DATA Campania inactiva 05',5.00::numeric,CURRENT_TIMESTAMP-INTERVAL '1 day',CURRENT_TIMESTAMP+INTERVAL '10 days','inactiva'::varchar,'inactivo'::varchar)
) AS v(codigo,nombre,porcentaje,fecha_inicio,fecha_fin,estado_campania,estado_cupon);

INSERT INTO campania_descuento(nombre,porcentaje_descuento,fecha_inicio,fecha_fin,estado,creado_por,
                               tipo_descuento,monto_descuento,monto_minimo,descuento_maximo)
SELECT s.nombre,s.porcentaje,s.fecha_inicio,s.fecha_fin,s.estado_campania,ctx.admin_id,
       'porcentaje',NULL,0,NULL
FROM _demo_coupon_seed s CROSS JOIN _demo_ctx ctx
WHERE NOT EXISTS (SELECT 1 FROM campania_descuento c WHERE c.nombre=s.nombre);

INSERT INTO cupon(id_campania,codigo,limite_usos,estado,creado_por,usos_por_cliente,requiere_asignacion)
SELECT c.id_campania,s.codigo,100,s.estado_cupon,ctx.admin_id,2,FALSE
FROM _demo_coupon_seed s
JOIN campania_descuento c ON c.nombre=s.nombre
CROSS JOIN _demo_ctx ctx
WHERE NOT EXISTS (SELECT 1 FROM cupon cp WHERE cp.codigo=s.codigo)
ON CONFLICT(codigo) DO NOTHING;

-- Cuentas madre/perfiles ficticios para productos CUENTA_PERFIL agotados que no tienen
-- stock manual ni cuentas previas. Se dejan expresamente agotados HBO Max y Disney+ Perfil.
CREATE TEMP TABLE _demo_profile_seed(id_producto integer,email varchar(120),cipher_master text,cipher_profile text)
ON COMMIT DROP;
INSERT INTO _demo_profile_seed VALUES
 (1,'demo-data.account.01@example.invalid','enc:v1:moVDcvdpoOFK1DFVEIWYgkLn6CptJHjsGVyZXsNJJuG7+GCaJIkNZXFCmYA1a4Jy+1H3dGK8ppc=','enc:v1:moVDcvdpoOFK1DFVEIWYgkLn6CptJHjsGVyZXsNJJuG7+GCaJIkNZXFCmYA1a4Jy+1H3dGK8ppc='),
 (3,'demo-data.account.03@example.invalid','enc:v1:RmQelFP/QDTN61VTLRZrT6J7XM9i4dWO/jS6WN+b8SdFRVu3uIOVQ/gVDLq0O1Clj4g3AX6lWJA=','enc:v1:RmQelFP/QDTN61VTLRZrT6J7XM9i4dWO/jS6WN+b8SdFRVu3uIOVQ/gVDLq0O1Clj4g3AX6lWJA='),
 (4,'demo-data.account.04@example.invalid','enc:v1:eTRovzIPEJl3T3y1xpCFJpVzQNyK1esUupHmH33u1b98A++6s2udVQ0Zgq5cqCHzFRc/MMogVFQ=','enc:v1:eTRovzIPEJl3T3y1xpCFJpVzQNyK1esUupHmH33u1b98A++6s2udVQ0Zgq5cqCHzFRc/MMogVFQ='),
 (5,'demo-data.account.05@example.invalid','enc:v1:UgUVS8k6fd03ua2vDpm1yiKvZKjJmBU8RFKlHwUC/iIiIRuUL08c+L23eyf9LLtp+iT7hqMRztw=','enc:v1:UgUVS8k6fd03ua2vDpm1yiKvZKjJmBU8RFKlHwUC/iIiIRuUL08c+L23eyf9LLtp+iT7hqMRztw='),
 (6,'demo-data.account.06@example.invalid','enc:v1:4riGIAEdYGCcfAjOoOflJg3+pvg6CIQ2mHio1fok6XOYu3snGjMuLC4tYRrRcqQ5SrIuDwvncX8=','enc:v1:4riGIAEdYGCcfAjOoOflJg3+pvg6CIQ2mHio1fok6XOYu3snGjMuLC4tYRrRcqQ5SrIuDwvncX8='),
 (8,'demo-data.account.08@example.invalid','enc:v1:AtTyCjreHSCR8YzQwj0s+nX+e35hLW+5l0/donb7PEI8sLewrECuLeqVtK8IPnSNYTZB/0rXcOs=','enc:v1:AtTyCjreHSCR8YzQwj0s+nX+e35hLW+5l0/donb7PEI8sLewrECuLeqVtK8IPnSNYTZB/0rXcOs='),
 (9,'demo-data.account.09@example.invalid','enc:v1:v7tPvLpuc0rRI6av8IvvizXZ6kVpghm1THtEIO9YTHjB5JGuNefRrk0kENCNL2g/7SrNsT28vQM=','enc:v1:v7tPvLpuc0rRI6av8IvvizXZ6kVpghm1THtEIO9YTHjB5JGuNefRrk0kENCNL2g/7SrNsT28vQM='),
 (10,'demo-data.account.10@example.invalid','enc:v1:cCg+L9hOjo/wIJKLHaYrZew1+dDcQvDa02XqCpWL4ssr3HBx3uPOR4Pk6Htvih6uS5n4HS8Pem2R','enc:v1:cCg+L9hOjo/wIJKLHaYrZew1+dDcQvDa02XqCpWL4ssr3HBx3uPOR4Pk6Htvih6uS5n4HS8Pem2R'),
 (11,'demo-data.account.11@example.invalid','enc:v1:vg6APbFzQztXcmnHo8ezANhCwWqpxQHkOHWlx+6HIip5/jIDE43QBnezUlmr7SQwK2vrRDHI+34m','enc:v1:vg6APbFzQztXcmnHo8ezANhCwWqpxQHkOHWlx+6HIip5/jIDE43QBnezUlmr7SQwK2vrRDHI+34m'),
 (13,'demo-data.account.13@example.invalid','enc:v1:m2VO5yqgKUuDFd3NByaUD7eMB2ej4cZYAaiE155A1xA8VvbC5LOeDYAqjRaB5Mw6G+wYk9NgyzPh','enc:v1:m2VO5yqgKUuDFd3NByaUD7eMB2ej4cZYAaiE155A1xA8VvbC5LOeDYAqjRaB5Mw6G+wYk9NgyzPh'),
 (14,'demo-data.account.14@example.invalid','enc:v1:203mapIWxRAkLhXFKJjfAyjq5Agdyo9IagjugQ/aualXI+i8BCH4vSQXck40JIrPxUdecUQVN3oX','enc:v1:203mapIWxRAkLhXFKJjfAyjq5Agdyo9IagjugQ/aualXI+i8BCH4vSQXck40JIrPxUdecUQVN3oX'),
 (15,'demo-data.account.15@example.invalid','enc:v1:LkoI9fqbus5WDMcZEoAipag1lsoM3WXLkm9W9uQuPLJJVjGGrjmqpTsCgJ7M7XNgMp61IhGaAy3l','enc:v1:LkoI9fqbus5WDMcZEoAipag1lsoM3WXLkm9W9uQuPLJJVjGGrjmqpTsCgJ7M7XNgMp61IhGaAy3l');

INSERT INTO cuenta_digital(id_producto,correo_cuenta,contrasena_cifrada,capacidad_perfiles,estado,observaciones,creado_por)
SELECT s.id_producto,s.email,s.cipher_master,3,'disponible',
       'DEMO_DATA: cuenta y perfiles ficticios; no pertenecen a una cuenta comercial real.',ctx.admin_id
FROM _demo_profile_seed s
JOIN producto p ON p.id_producto=s.id_producto
JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto AND t.codigo='CUENTA_PERFIL'
JOIN inventario i ON i.id_producto=p.id_producto
CROSS JOIN _demo_ctx ctx
WHERE p.estado='publicado' AND i.cantidad_disponible=0 AND COALESCE(i.cantidad_reservada,0)=0
  AND p.id_producto NOT IN (2,12)
  AND NOT EXISTS (SELECT 1 FROM cuenta_digital old WHERE old.id_producto=p.id_producto)
  AND NOT EXISTS (SELECT 1 FROM inventario_unidad_digital u WHERE u.id_producto=p.id_producto);

INSERT INTO perfil_digital(id_cuenta,nombre_perfil,usuario_perfil,contrasena_perfil_cifrada,estado)
SELECT a.id_cuenta,'Perfil demo '||lpad(n::text,2,'0'),'demo-profile-'||lpad(n::text,2,'0'),
       s.cipher_profile,'disponible'
FROM _demo_profile_seed s
JOIN cuenta_digital a ON a.id_producto=s.id_producto AND a.correo_cuenta=s.email
CROSS JOIN generate_series(1,3) n
WHERE a.observaciones LIKE 'DEMO_DATA:%'
  AND NOT EXISTS (SELECT 1 FROM perfil_digital pd
                  WHERE pd.id_cuenta=a.id_cuenta AND pd.nombre_perfil='Perfil demo '||lpad(n::text,2,'0'));

WITH profile_counts AS (
    SELECT a.id_producto,COUNT(*)::integer AS qty
    FROM cuenta_digital a JOIN perfil_digital p USING(id_cuenta)
    WHERE a.observaciones LIKE 'DEMO_DATA:%' AND p.nombre_perfil LIKE 'Perfil demo %'
      AND p.estado='disponible'
    GROUP BY a.id_producto
), bumped AS (
    UPDATE inventario i SET cantidad_disponible=i.cantidad_disponible+x.qty
    FROM profile_counts x
    WHERE i.id_producto=x.id_producto
      AND NOT EXISTS (SELECT 1 FROM inventario_movimiento m
                      WHERE m.id_producto=i.id_producto
                        AND m.motivo='DEMO_DATA: entrada inicial de perfiles ficticios')
    RETURNING i.id_producto,x.qty
)
INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,observaciones)
SELECT b.id_producto,'entrada',b.qty,'DEMO_DATA: entrada inicial de perfiles ficticios',ctx.admin_id,
       'Stock de perfiles sintéticos; no es disponibilidad de un proveedor real.'
FROM bumped b CROSS JOIN _demo_ctx ctx;

-- Cuentas completas para suscripciones agotadas: DH-37..DH-40. DH-41 queda agotado;
-- DH-02 y DH-16 conservan intactas sus unidades manuales existentes.
CREATE TEMP TABLE _demo_digital_seed(sku varchar(50),clase varchar(24),cipher text,fingerprint char(64))
ON COMMIT DROP;
INSERT INTO _demo_digital_seed VALUES
 ('DH-37','cuenta_completa','enc:v1:Np4rL9z8Vd1wv7jhOrhgXQD0vXcCoRJIPxJ5PWBR/46S9vTOuU74ZWi5fL1fZ+NMlKFJ9lw80akcnSo2N/EBT5+U90HlE0/V44/J9neOU4brlFA9qDPsesPI5Wb5qQE3UdpCVg5//H9tIOa/','db9f6c8b8350c9bbfa1bf9332f65876e65153418c0ff4b2b545932fe93e38f1a'),
 ('DH-38','cuenta_completa','enc:v1:wur36FR+Vu2g5APQcDsSKjeXvK6kC/LdzT3NWCTZpKZ05PALp3aOUUrasAHb31UPhgKR8vjSgemFNyWrKXIlLwmhHa803z7wp7TWF+thBwLkbAl6dTDUb/69k6Iae73cBRGCaEuPw7DY+urq','d92d57692c374655c92ceedecff176d01a8e5b25da8e843b47e3241791782a3f'),
 ('DH-39','cuenta_completa','enc:v1:iylQHNg12WuBCT0lQWPKxfgYpdsz8WDegmMoq4DXmaZ+lsRk82VsN6EVzxfzrzCTHyR+ChLwKSx5E2QhXyBzX/WOO0eIIuHJm2g/+OJXpc0v1fbjzrDwVEfMFZfCvaessdXff05E0cxneWpY','c63b63b56e972130359a69350514bd799a4f44428a6eb306ec4b2b537d4dfef1'),
 ('DH-40','cuenta_completa','enc:v1:6Jp/9g1o70uyu5G4qNnQ43njEr6JFhNhMY7aceSv3mDkDpUBwcrnPunSFhtCZL6Y2IQM+GLgXudRiPVpLtm3lwzCx41qVT29ORNd89rINXylQWW4L4Z4j2mkwwR9tY/UW8k2m5Pv83v3vpAA','af7fe937d46fa7bac382888d01df36f95ad6904faa8ccebfba3071619b2c0d1c');

WITH inserted AS (
    INSERT INTO inventario_unidad_digital(id_producto,clase,credencial_cifrada,huella_unica,estado,creado_por,es_demo)
    SELECT p.id_producto,s.clase,s.cipher,s.fingerprint,'disponible',ctx.admin_id,TRUE
    FROM _demo_digital_seed s
    JOIN producto p ON p.sku=s.sku AND p.estado='publicado'
    JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto AND t.codigo='SUSCRIPCION'
    JOIN inventario i ON i.id_producto=p.id_producto
    CROSS JOIN _demo_ctx ctx
    WHERE i.cantidad_disponible=0 AND COALESCE(i.cantidad_reservada,0)=0
      AND NOT EXISTS (SELECT 1 FROM inventario_unidad_digital old WHERE old.id_producto=p.id_producto)
    ON CONFLICT(id_producto,huella_unica) DO NOTHING
    RETURNING id_producto
), counts AS (SELECT id_producto,COUNT(*)::integer qty FROM inserted GROUP BY id_producto),
bumped AS (
    UPDATE inventario i SET cantidad_disponible=i.cantidad_disponible+x.qty
    FROM counts x WHERE i.id_producto=x.id_producto
    RETURNING i.id_producto,x.qty
)
INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,observaciones)
SELECT b.id_producto,'entrada',b.qty,'DEMO_DATA: entrada de cuenta completa ficticia',ctx.admin_id,
       'Unidad digital cifrada y ficticia para la sustentacion; no representa acceso comercial real.'
FROM bumped b CROSS JOIN _demo_ctx ctx;

-- Si DEMO_DATA ya existía antes de agregar el marcador, identifica solo los
-- hashes sintéticos de este seed; nunca marca credenciales manuales del producto.
UPDATE inventario_unidad_digital u SET es_demo=TRUE
FROM _demo_digital_seed s JOIN producto p ON p.sku=s.sku
WHERE u.id_producto=p.id_producto AND u.huella_unica=s.fingerprint
  AND u.es_demo IS DISTINCT FROM TRUE;

-- Códigos ficticios para tarjetas/licencias de demostración en borrador y sin existencias previas.
INSERT INTO _demo_digital_seed VALUES
 ('DH-27','tarjeta','enc:v1:mS+7EHn6lOGeSScs/MMgioQX8C/z+SXI3RVuZvG+HdIx4Bl0TewJEVTXdKd8YhYc6dgXjI4=','ddddb13c3b782e5a2ebfd3b0c5954f5d9272c77d76ab270b359c060e2df5d5e8'),
 ('DH-28','tarjeta','enc:v1:lo0nCwEjUbnaFXFBIPgqV5oCt024EEgppk4A8sLrMtL/X2pL2JVPUy32Gr8DP2alNQgLM5o=','f2c01a41d524982f605eecf6f1ad4ec4fd40e8113a20d592703515b2bbabb3ce'),
 ('DH-29','tarjeta','enc:v1:t7zxggY0VbMmvjH6n3nUM7Dhtzqax0WEiPdxw6MYZnolJErvgKZHuRn4BXWPX/CL1jO/d68=','d18150c9219c217b1c5761a48b4ea8395fa63c4ba253d9f04f5bd747442ff5ef'),
 ('DH-30','tarjeta','enc:v1:nVh/cGlwJ7sGUJNs9POL/ZKaTkYtMXQbAgrI3Nvh9k6c5OKZ0QZDoV0y7FcpDSwV0f+woVY=','be77686e990ebb09dfabbc5c4c7fff2b54f46341a5b690749ed9aa77e20005f4'),
 ('DH-45','licencia','enc:v1:oiGwQj8NslQeYNtBEge6i80yo4NszIbLX3D7VoZz81y2SYVs2zxwHn+ucCx1YvudhVq/C0E=','1f8c23b7c780d42bf41f93f935c126b859f11bd40d3e09a60275a064432cc1b9');

WITH inserted AS (
    INSERT INTO inventario_unidad_digital(id_producto,clase,credencial_cifrada,huella_unica,estado,creado_por,es_demo)
    SELECT p.id_producto,s.clase,s.cipher,s.fingerprint,'disponible',ctx.admin_id,TRUE
    FROM _demo_digital_seed s
    JOIN producto p ON p.sku=s.sku AND p.estado<>'borrado'
    JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto
      AND ((s.clase='tarjeta' AND t.codigo='TARJETA_DIGITAL') OR (s.clase='licencia' AND t.codigo='LICENCIA_DIGITAL'))
    JOIN inventario i ON i.id_producto=p.id_producto
    CROSS JOIN _demo_ctx ctx
    WHERE i.cantidad_disponible=0 AND COALESCE(i.cantidad_reservada,0)=0
      AND NOT EXISTS (SELECT 1 FROM inventario_unidad_digital old WHERE old.id_producto=p.id_producto)
    ON CONFLICT(id_producto,huella_unica) DO NOTHING
    RETURNING id_producto
), counts AS (SELECT id_producto,COUNT(*)::integer qty FROM inserted GROUP BY id_producto),
bumped AS (
    UPDATE inventario i SET cantidad_disponible=i.cantidad_disponible+x.qty
    FROM counts x WHERE i.id_producto=x.id_producto
    RETURNING i.id_producto,x.qty
)
INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,observaciones)
SELECT b.id_producto,'entrada',b.qty,'DEMO_DATA: entrada de codigo digital ficticio',ctx.admin_id,
       'Codigo cifrado generado exclusivamente para pruebas; no tiene valor de canje real.'
FROM bumped b CROSS JOIN _demo_ctx ctx;

UPDATE inventario_unidad_digital u SET es_demo=TRUE
FROM _demo_digital_seed s JOIN producto p ON p.sku=s.sku
WHERE u.id_producto=p.id_producto AND u.huella_unica=s.fingerprint
  AND s.sku IN ('DH-27','DH-28','DH-29','DH-30','DH-37','DH-38','DH-39','DH-40')
  AND u.es_demo IS DISTINCT FROM TRUE;

-- El producto DH-21 es el articulo top-up marcado como demo en el catalogo.
-- Se suma stock una sola vez; el stock manual previo se conserva.
DO $stock$
DECLARE
    v_product_id integer;
    v_state varchar(20);
    v_demo boolean;
    v_type varchar(30);
BEGIN
    SELECT p.id_producto,p.estado,p.es_demo,t.codigo
      INTO v_product_id,v_state,v_demo,v_type
      FROM producto p JOIN tipo_producto t USING(id_tipo_producto)
     WHERE p.sku='DH-21' FOR UPDATE OF p;
    IF v_product_id IS NULL OR v_state<>'publicado' OR NOT v_demo OR v_type<>'RECARGA' THEN
        RAISE EXCEPTION 'El producto de recarga demo DH-21 cambio; se cancela el seed';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM inventario_movimiento
                   WHERE id_producto=v_product_id AND motivo='DEMO_DATA: stock ficticio para 50 pedidos') THEN
        UPDATE inventario SET cantidad_disponible=cantidad_disponible+50 WHERE id_producto=v_product_id;
        INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,observaciones)
        SELECT v_product_id,'entrada',50,'DEMO_DATA: stock ficticio para 50 pedidos',ctx.admin_id,
               'Stock reservado solo para pedidos ficticios; no equivale a recargas ejecutadas.'
        FROM _demo_ctx ctx;
    END IF;
END;
$stock$;

-- El plan solo referencia 20 clientes sintéticos, el producto de recarga demo y precios PostgreSQL.
CREATE TEMP TABLE _demo_order_plan ON COMMIT DROP AS
SELECT n::integer AS n,
       'DEMO-DATA-2026-'||lpad(n::text,4,'0') AS numero_venta,
       u.id_usuario AS client_id,p.id_producto,
       p.nombre AS nombre_producto,p.precio::numeric(10,2) AS precio,
       (CURRENT_TIMESTAMP-make_interval(days=>((n-1)%30),hours=>((n*5)%24)))::timestamp AS order_date,
       CASE WHEN n<=10 THEN 'entregada' WHEN n<=20 THEN 'pago_en_revision'
            WHEN n<=30 THEN 'en_proceso' WHEN n<=40 THEN 'observada' ELSE 'cancelada' END AS sale_state,
       CASE WHEN n<=10 THEN 'aprobado' WHEN n<=20 THEN 'en_revision'
            WHEN n<=30 THEN 'aprobado' WHEN n<=40 THEN 'rechazado' ELSE 'cancelado' END AS payment_state,
       CASE WHEN n<=10 THEN 'completada' WHEN n<=20 THEN 'pendiente'
            WHEN n<=30 THEN 'en_proceso' ELSE 'cancelada' END AS service_state,
       CASE WHEN n%3=1 THEN 'yape' WHEN n%3=2 THEN 'plin' ELSE 'transferencia_bbva' END AS payment_method,
       promo.id_cupon,
       CASE WHEN n<=5 AND promo.id_cupon IS NOT NULL
            THEN round(p.precio*promo.porcentaje_descuento/100.0,2)::numeric(10,2)
            ELSE 0::numeric(10,2) END AS discount
FROM generate_series(1,50) AS n
JOIN producto p ON p.sku='DH-21'
JOIN usuario u ON u.correo='demo.seed.client'||lpad((((n-1)%20)+1)::text,2,'0')||'@example.invalid'
LEFT JOIN LATERAL (
    SELECT cp.id_cupon,cd.porcentaje_descuento
    FROM cupon cp JOIN campania_descuento cd USING(id_campania)
    WHERE cp.codigo='DEMO_DATA_ACTIVA_10' AND cp.estado='activo' AND cd.estado='activa'
      AND cd.fecha_inicio<=CURRENT_TIMESTAMP AND cd.fecha_fin>CURRENT_TIMESTAMP
      AND cd.tipo_descuento='porcentaje'
) promo ON n<=5;

DO $plan_guard$
DECLARE n integer;
BEGIN
    SELECT COUNT(*) INTO n FROM _demo_order_plan;
    IF n<>50 THEN RAISE EXCEPTION 'DEMO_DATA no pudo preparar los 50 pedidos (% preparados)',n; END IF;
    IF EXISTS (SELECT 1 FROM _demo_order_plan WHERE precio<=0 OR discount<0 OR discount>=precio) THEN
        RAISE EXCEPTION 'DEMO_DATA detecto un precio o descuento no valido';
    END IF;
END;
$plan_guard$;

CREATE TEMP TABLE _demo_new_sales ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO venta(numero_venta,id_cliente,id_empleado_responsable,estado,subtotal,descuento_total,total,
                      fecha_creacion,fecha_confirmacion,id_cupon,observaciones)
    SELECT p.numero_venta,p.client_id,
           CASE WHEN p.sale_state IN ('entregada','en_proceso') THEN ctx.employee_id ELSE NULL END,
           p.sale_state,p.precio,p.discount,p.precio-p.discount,p.order_date,
           CASE WHEN p.sale_state IN ('entregada','en_proceso') THEN p.order_date+INTERVAL '20 minutes' ELSE NULL END,
           p.id_cupon,
           'DEMO_DATA: pedido ficticio. No se realizo, recibio ni valido ningun pago real.'
    FROM _demo_order_plan p CROSS JOIN _demo_ctx ctx
    WHERE NOT EXISTS (SELECT 1 FROM venta v WHERE v.numero_venta=p.numero_venta)
    ON CONFLICT(numero_venta) DO NOTHING
    RETURNING id_venta,numero_venta
)
SELECT p.*,i.id_venta FROM inserted i JOIN _demo_order_plan p USING(numero_venta);

CREATE TEMP TABLE _demo_new_details ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO detalle_venta(id_venta,id_producto,nombre_producto_snapshot,precio_unitario,cantidad,subtotal,descuento,total_linea)
    SELECT s.id_venta,s.id_producto,s.nombre_producto,s.precio,1,s.precio,s.discount,s.precio-s.discount
    FROM _demo_new_sales s
    RETURNING id_detalle,id_venta
)
SELECT s.*,i.id_detalle FROM inserted i JOIN _demo_new_sales s USING(id_venta);

CREATE TEMP TABLE _demo_new_payments ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO pago(id_venta,metodo_pago,monto,estado,referencia_transaccion,fecha_pago,validado_por,fecha_validacion,fecha_creacion)
    SELECT s.id_venta,s.payment_method,s.precio-s.discount,s.payment_state,
           'DEMO_DATA_SIN_PAGO_REAL_'||lpad(s.n::text,4,'0'),s.order_date,
           CASE WHEN s.payment_state IN ('aprobado','rechazado') THEN ctx.admin_id ELSE NULL END,
           CASE WHEN s.payment_state IN ('aprobado','rechazado') THEN s.order_date+INTERVAL '10 minutes' ELSE NULL END,
           s.order_date
    FROM _demo_new_sales s CROSS JOIN _demo_ctx ctx
    RETURNING id_pago,id_venta
)
SELECT s.*,d.id_detalle,i.id_pago FROM inserted i
JOIN _demo_new_sales s USING(id_venta)
JOIN _demo_new_details d USING(id_venta);

INSERT INTO comprobante_pago(id_pago,url_archivo,nombre_archivo,fecha_subida,tipo_mime,sha256,observacion_revision)
SELECT p.id_pago,'/comprobantes/DEMO_DATA_NO_PAGO_REAL.html','DEMO_DATA_NO_PAGO_REAL.html',p.order_date,
       'text/html',NULL,'DEMO_DATA: pantalla de aviso; no es recibo bancario y no hubo pago.'
FROM _demo_new_payments p
WHERE NOT EXISTS (SELECT 1 FROM comprobante_pago cp WHERE cp.id_pago=p.id_pago);

INSERT INTO solicitud_servicio(id_detalle,tipo_solicitud,datos_solicitud,estado,fecha_creacion,fecha_actualizacion)
SELECT p.id_detalle,'RECARGA',
       'DEMO_DATA_PLAYER_'||lpad(p.n::text,4,'0')||' | region DEMO | sin recarga externa real',
       p.service_state,p.order_date,
       CASE WHEN p.service_state='pendiente' THEN NULL ELSE p.order_date+INTERVAL '10 minutes' END
FROM _demo_new_payments p
ON CONFLICT(id_detalle) DO NOTHING;

INSERT INTO validacion_pago(id_pago,id_usuario_validador,resultado,fecha_validacion)
SELECT p.id_pago,ctx.admin_id,p.payment_state,p.order_date+INTERVAL '10 minutes'
FROM _demo_new_payments p CROSS JOIN _demo_ctx ctx
WHERE p.payment_state IN ('aprobado','rechazado')
  AND NOT EXISTS (SELECT 1 FROM validacion_pago vp WHERE vp.id_pago=p.id_pago);

-- Historial ficticio coherente con cada estado, fechado con la compra.
INSERT INTO historial_estado_venta(id_venta,estado_anterior,estado_nuevo,id_actor,nota,fecha)
SELECT s.id_venta,h.previous_state,h.next_state,ctx.admin_id,
       'DEMO_DATA: transicion ficticia; no acredita una operacion real.',s.order_date+h.offset_value
FROM _demo_new_sales s CROSS JOIN _demo_ctx ctx
CROSS JOIN LATERAL (
    SELECT 'pendiente_pago'::varchar AS previous_state,'pago_en_revision'::varchar AS next_state,INTERVAL '0 minutes' AS offset_value
    WHERE s.sale_state<>'cancelada'
    UNION ALL
    SELECT 'pago_en_revision','en_proceso',INTERVAL '5 minutes'
    WHERE s.sale_state IN ('entregada','en_proceso')
    UNION ALL
    SELECT 'en_proceso','entregada',INTERVAL '10 minutes'
    WHERE s.sale_state='entregada'
    UNION ALL
    SELECT 'pago_en_revision','observada',INTERVAL '10 minutes'
    WHERE s.sale_state='observada'
    UNION ALL
    SELECT 'pendiente_pago','cancelada',INTERVAL '0 minutes'
    WHERE s.sale_state='cancelada'
) h;

-- Reservar los 50 top-ups ficticios y registrar cada movimiento enlazado al pedido.
DO $reserve$
DECLARE n integer;
BEGIN
    SELECT COUNT(*) INTO n FROM _demo_new_details;
    IF n=0 THEN RETURN; END IF;
    IF n<>50 THEN RAISE EXCEPTION 'DEMO_DATA preparo un grupo parcial de detalles (%); se revierte',n; END IF;
    UPDATE inventario i
       SET cantidad_disponible=i.cantidad_disponible-n,
           cantidad_reservada=COALESCE(i.cantidad_reservada,0)+n
      FROM producto p
     WHERE p.id_producto=i.id_producto AND p.sku='DH-21'
       AND i.cantidad_disponible>=n;
    IF NOT FOUND THEN RAISE EXCEPTION 'No hay stock para reservar los 50 pedidos DEMO_DATA'; END IF;
    INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,id_venta,id_detalle,fecha,observaciones)
    SELECT d.id_producto,'reserva',1,'DEMO_DATA: reserva de pedido ficticio',ctx.admin_id,d.id_venta,d.id_detalle,d.order_date,
           'Reserva local de demostracion; sin recarga o pago real.'
    FROM _demo_new_details d CROSS JOIN _demo_ctx ctx;
END;
$reserve$;

-- Entregados: consume reserva sin volverla disponible; atencion ficticia, no recarga real.
DO $deliver$
DECLARE n integer;
BEGIN
    SELECT COUNT(*) INTO n FROM _demo_new_details WHERE sale_state='entregada';
    IF n=0 THEN RETURN; END IF;
    UPDATE inventario i SET cantidad_reservada=COALESCE(i.cantidad_reservada,0)-n
      FROM producto p WHERE p.id_producto=i.id_producto AND p.sku='DH-21'
        AND COALESCE(i.cantidad_reservada,0)>=n;
    IF NOT FOUND THEN RAISE EXCEPTION 'Reserva demo insuficiente para los pedidos entregados'; END IF;
    INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,id_venta,id_detalle,fecha,observaciones)
    SELECT d.id_producto,'asignacion',1,'DEMO_DATA: solicitud manual marcada completada',ctx.admin_id,d.id_venta,d.id_detalle,
           d.order_date+INTERVAL '10 minutes','Entrega de demostracion; no se ejecuto una recarga externa.'
    FROM _demo_new_details d CROSS JOIN _demo_ctx ctx WHERE d.sale_state='entregada';
END;
$deliver$;

-- Rechazados/cancelados: liberar reserva una sola vez y devolver unidades disponibles.
DO $release$
DECLARE n integer;
BEGIN
    SELECT COUNT(*) INTO n FROM _demo_new_details WHERE sale_state IN ('observada','cancelada');
    IF n=0 THEN RETURN; END IF;
    UPDATE inventario i
       SET cantidad_disponible=i.cantidad_disponible+n,
           cantidad_reservada=COALESCE(i.cantidad_reservada,0)-n
      FROM producto p WHERE p.id_producto=i.id_producto AND p.sku='DH-21'
        AND COALESCE(i.cantidad_reservada,0)>=n;
    IF NOT FOUND THEN RAISE EXCEPTION 'Reserva demo insuficiente para liberar pedidos rechazados/cancelados'; END IF;
    INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,id_venta,id_detalle,fecha,observaciones)
    SELECT d.id_producto,'liberacion',1,'DEMO_DATA: liberacion por rechazo o cancelacion ficticia',ctx.admin_id,d.id_venta,d.id_detalle,
           d.order_date+INTERVAL '10 minutes','No se recibio dinero; stock demo liberado para mantener coherencia.'
    FROM _demo_new_details d CROSS JOIN _demo_ctx ctx WHERE d.sale_state IN ('observada','cancelada');
END;
$release$;

DO $final_guard$
DECLARE n_orders integer; n_clients integer; n_status integer;
BEGIN
    SELECT COUNT(*) INTO n_orders FROM venta WHERE numero_venta LIKE 'DEMO-DATA-2026-%';
    SELECT COUNT(*) INTO n_clients FROM usuario WHERE correo LIKE 'demo.seed.client%@example.invalid';
    SELECT COUNT(*) INTO n_status FROM (
        SELECT v.estado,COUNT(*) c FROM venta v WHERE v.numero_venta LIKE 'DEMO-DATA-2026-%'
        GROUP BY v.estado
    ) q;
    IF n_orders<>50 OR n_clients<>20 OR n_status<5 THEN
        RAISE EXCEPTION 'DEMO_DATA verifico cantidades inesperadas: pedidos %, clientes %, estados %',n_orders,n_clients,n_status;
    END IF;
END;
$final_guard$;

COMMIT;

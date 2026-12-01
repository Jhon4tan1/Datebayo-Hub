-- Datebayo Hub V4 — administración, libro de inventario y límites comerciales.
-- Aditiva, transaccional e idempotente. Aplicar después de V2 y V3,
-- únicamente sobre una copia/base de pruebas Datebayo Hub.
BEGIN;

CREATE TABLE IF NOT EXISTS inventario_movimiento (
    id_movimiento BIGSERIAL PRIMARY KEY,
    id_producto INT NOT NULL REFERENCES producto(id_producto) ON DELETE RESTRICT,
    tipo VARCHAR(16) NOT NULL CHECK (tipo IN ('entrada','salida','reserva','liberacion','asignacion','ajuste')),
    cantidad INT NOT NULL CHECK (cantidad > 0),
    motivo VARCHAR(500) NOT NULL CHECK (length(btrim(motivo)) > 0),
    fecha TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    id_responsable INT NOT NULL REFERENCES usuario(id_usuario) ON DELETE RESTRICT,
    id_venta INT REFERENCES venta(id_venta) ON DELETE RESTRICT,
    id_detalle INT REFERENCES detalle_venta(id_detalle) ON DELETE RESTRICT,
    observaciones TEXT
);
CREATE INDEX IF NOT EXISTS ix_inventario_movimiento_producto_fecha
    ON inventario_movimiento(id_producto, fecha DESC);

-- Un código/licencia/tarjeta/cuenta completa representa una unidad exclusiva.
-- El secreto cifrado nunca se almacena en claro en esta tabla.
CREATE TABLE IF NOT EXISTS inventario_unidad_digital (
    id_unidad BIGSERIAL PRIMARY KEY,
    id_producto INT NOT NULL REFERENCES producto(id_producto) ON DELETE RESTRICT,
    clase VARCHAR(24) NOT NULL CHECK (clase IN ('cuenta_completa','licencia','tarjeta')),
    credencial_cifrada TEXT NOT NULL,
    huella_unica CHAR(64) NOT NULL,
    estado VARCHAR(16) NOT NULL DEFAULT 'disponible'
        CHECK (estado IN ('disponible','reservada','asignada','bloqueada')),
    id_detalle INT REFERENCES detalle_venta(id_detalle) ON DELETE RESTRICT,
    creado_por INT NOT NULL REFERENCES usuario(id_usuario) ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    asignado_en TIMESTAMPTZ,
    CONSTRAINT ux_inventario_unidad_producto_huella UNIQUE(id_producto, huella_unica)
);
-- Las unidades sintéticas pueden venderse únicamente en la ruta local de demo.
-- Las unidades agregadas desde administración heredan el indicador del producto.
ALTER TABLE inventario_unidad_digital
    ADD COLUMN IF NOT EXISTS es_demo BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE detalle_venta
    ADD COLUMN IF NOT EXISTS solo_inventario_demo BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX IF NOT EXISTS ix_inventario_unidad_disponible
    ON inventario_unidad_digital(id_producto, estado, id_unidad);
CREATE INDEX IF NOT EXISTS ix_inventario_unidad_demo_disponible
    ON inventario_unidad_digital(id_producto, es_demo, estado, id_unidad);

CREATE TABLE IF NOT EXISTS entrega_unidad_digital (
    id_entrega BIGSERIAL PRIMARY KEY,
    id_unidad BIGINT NOT NULL UNIQUE REFERENCES inventario_unidad_digital(id_unidad) ON DELETE RESTRICT,
    id_detalle INT NOT NULL REFERENCES detalle_venta(id_detalle) ON DELETE RESTRICT,
    asignado_por INT NOT NULL REFERENCES usuario(id_usuario) ON DELETE RESTRICT,
    asignado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    estado VARCHAR(16) NOT NULL DEFAULT 'asignada'
        CHECK (estado IN ('asignada','entregada','revocada'))
);
CREATE INDEX IF NOT EXISTS ix_entrega_unidad_detalle ON entrega_unidad_digital(id_detalle);

INSERT INTO tipo_producto(codigo,nombre,requiere_datos_cliente,requiere_asignacion_inventario)
SELECT 'CUENTA_COMPLETA','Cuenta completa',FALSE,TRUE
WHERE NOT EXISTS (SELECT 1 FROM tipo_producto WHERE codigo='CUENTA_COMPLETA');

-- Protege nuevas asignaciones sin borrar ni reescribir históricos. Si la base
-- conserva duplicados heredados, se omite el índice y la reserva se serializa
-- por fila en DispatchDAO; la migración puede continuar sin perder historial.
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM asignacion_producto
         WHERE id_perfil IS NOT NULL
         GROUP BY id_perfil HAVING COUNT(*) > 1
    ) THEN
        CREATE UNIQUE INDEX IF NOT EXISTS ux_asignacion_producto_perfil_unica
            ON asignacion_producto(id_perfil) WHERE id_perfil IS NOT NULL;
    ELSE
        RAISE WARNING 'Hay asignaciones de perfil históricas duplicadas; se conservan y se omite el índice único.';
    END IF;
END $$;

ALTER TABLE campania_descuento
    ADD COLUMN IF NOT EXISTS tipo_descuento VARCHAR(12) NOT NULL DEFAULT 'porcentaje';
ALTER TABLE campania_descuento
    ADD COLUMN IF NOT EXISTS monto_descuento NUMERIC(10,2);
ALTER TABLE campania_descuento
    ADD COLUMN IF NOT EXISTS actualizado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE campania_descuento
    ADD COLUMN IF NOT EXISTS actualizado_por INT REFERENCES usuario(id_usuario) ON DELETE SET NULL;
-- V2 heredó el CHECK original (porcentaje_descuento > 0), que impedía
-- guardar campañas de monto fijo. Sustituye solo los CHECK de esa columna.
DO $$
DECLARE constraint_row RECORD;
BEGIN
    FOR constraint_row IN
        SELECT conname FROM pg_constraint
         WHERE conrelid = 'campania_descuento'::regclass
           AND contype = 'c'
           AND pg_get_constraintdef(oid) ILIKE '%porcentaje_descuento%'
    LOOP
        EXECUTE format('ALTER TABLE campania_descuento DROP CONSTRAINT %I', constraint_row.conname);
    END LOOP;
END $$;
ALTER TABLE campania_descuento DROP CONSTRAINT IF EXISTS ck_campania_descuento_tipo_v4;
ALTER TABLE campania_descuento ADD CONSTRAINT ck_campania_descuento_tipo_v4 CHECK (
    (tipo_descuento = 'porcentaje' AND porcentaje_descuento > 0 AND porcentaje_descuento <= 100)
    OR (tipo_descuento = 'monto_fijo' AND monto_descuento > 0)
);
ALTER TABLE campania_descuento DROP CONSTRAINT IF EXISTS ck_campania_descuento_fechas_v4;
ALTER TABLE campania_descuento ADD CONSTRAINT ck_campania_descuento_fechas_v4
    CHECK (fecha_fin > fecha_inicio) NOT VALID;

ALTER TABLE cupon
    ADD COLUMN IF NOT EXISTS actualizado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE cupon
    ADD COLUMN IF NOT EXISTS actualizado_por INT REFERENCES usuario(id_usuario) ON DELETE SET NULL;
ALTER TABLE cupon DROP CONSTRAINT IF EXISTS ck_cupon_limites_v4;
ALTER TABLE cupon ADD CONSTRAINT ck_cupon_limites_v4 CHECK (
    (limite_usos IS NULL OR limite_usos > 0)
    AND (usos_por_cliente IS NULL OR usos_por_cliente > 0)
) NOT VALID;

CREATE TABLE IF NOT EXISTS configuracion_app (
    clave VARCHAR(80) PRIMARY KEY,
    valor VARCHAR(200) NOT NULL,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizado_por INT REFERENCES usuario(id_usuario) ON DELETE SET NULL
);
INSERT INTO configuracion_app(clave, valor) VALUES ('empleados_habilitados', 'true')
ON CONFLICT (clave) DO NOTHING;

-- Secuencia separada: preserva los códigos históricos y continúa desde el mayor EMP-n.
CREATE SEQUENCE IF NOT EXISTS empleado_codigo_seq;
DO $$
DECLARE max_code BIGINT;
BEGIN
    SELECT COALESCE(MAX(substring(codigo_empleado FROM 5)::BIGINT), 0)
      INTO max_code
      FROM empleado
     WHERE codigo_empleado ~ '^EMP-[0-9]{3,}$';
    PERFORM setval('empleado_codigo_seq', GREATEST(max_code, 1), max_code > 0);
END $$;

-- Restricciones ligeras para no permitir duplicar una unidad/código entregable.
CREATE UNIQUE INDEX IF NOT EXISTS ux_entrega_unidad_detalle_unidad
    ON entrega_unidad_digital(id_detalle, id_unidad);

COMMIT;

-- Migración no destructiva para una base creada con el esquema JSF anterior.
-- Crea el registro de solicitudes gaming; no elimina ni modifica ventas existentes.
BEGIN;

CREATE TABLE IF NOT EXISTS solicitud_servicio (
    id_solicitud        SERIAL PRIMARY KEY,
    id_detalle          INT NOT NULL UNIQUE REFERENCES detalle_venta(id_detalle) ON DELETE CASCADE,
    tipo_solicitud      VARCHAR(30) NOT NULL,
    datos_solicitud     TEXT NOT NULL,
    estado              VARCHAR(20) NOT NULL DEFAULT 'pendiente'
                        CHECK (estado IN ('pendiente','en_proceso','completada','cancelada')),
    fecha_creacion      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_actualizacion TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_solicitud_servicio_estado ON solicitud_servicio (estado);

COMMIT;

-- Datebayo Hub V5 — destinos de pago configurables y comprobantes deduplicados.
-- Aditiva, transaccional e idempotente. Aplicar solo después de respaldo verificado.
-- No crea cuentas ni QR reales; los nuevos métodos comienzan inactivos y en modo demo.
BEGIN;

ALTER TABLE configuracion_pago ADD COLUMN IF NOT EXISTS telefono VARCHAR(32);
ALTER TABLE configuracion_pago ADD COLUMN IF NOT EXISTS cuenta_bancaria VARCHAR(40);
ALTER TABLE configuracion_pago ADD COLUMN IF NOT EXISTS cci VARCHAR(24);
ALTER TABLE configuracion_pago ADD COLUMN IF NOT EXISTS qr_path VARCHAR(300);

ALTER TABLE configuracion_pago DROP CONSTRAINT IF EXISTS configuracion_pago_metodo_pago_check;
ALTER TABLE configuracion_pago ADD CONSTRAINT configuracion_pago_metodo_pago_check
    CHECK (metodo_pago IN ('yape','plin','transferencia','transferencia_bbva','transferencia_bcp'));

INSERT INTO configuracion_pago(metodo_pago,habilitado,instrucciones,modo_prueba)
VALUES
    ('transferencia_bbva',FALSE,'Completa los datos de destino desde Administración. Modo demostración; no realices transferencias.',TRUE),
    ('transferencia_bcp',FALSE,'Completa los datos de destino desde Administración. Modo demostración; no realices transferencias.',TRUE)
ON CONFLICT (metodo_pago) DO NOTHING;

ALTER TABLE comprobante_pago ADD COLUMN IF NOT EXISTS sha256 CHAR(64);
ALTER TABLE comprobante_pago DROP CONSTRAINT IF EXISTS ck_comprobante_pago_sha256_v5;
ALTER TABLE comprobante_pago ADD CONSTRAINT ck_comprobante_pago_sha256_v5
    CHECK (sha256 IS NULL OR sha256 ~ '^[0-9a-f]{64}$') NOT VALID;
CREATE UNIQUE INDEX IF NOT EXISTS ux_comprobante_pago_sha256_v5
    ON comprobante_pago(sha256) WHERE sha256 IS NOT NULL;

COMMIT;
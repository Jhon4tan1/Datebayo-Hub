-- Incremental, idempotent patch to distinguish synthetic digital units from
-- manually entered/commercial credentials. Test database only.
BEGIN;
DO $$
BEGIN
    IF current_database() <> 'datebayo_hub_v3_prueba' THEN
        RAISE EXCEPTION 'DEMO_STOCK_ELIGIBILITY bloqueado: base distinta de datebayo_hub_v3_prueba';
    END IF;
END $$;

ALTER TABLE inventario_unidad_digital
    ADD COLUMN IF NOT EXISTS es_demo BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE detalle_venta
    ADD COLUMN IF NOT EXISTS solo_inventario_demo BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX IF NOT EXISTS ix_inventario_unidad_demo_disponible
    ON inventario_unidad_digital(id_producto, es_demo, estado, id_unidad);

-- Solo los ocho fingerprints incluidos en DEMO_DATA se identifican como seed.
-- No se actualizan contraseñas, cuentas de pago, stock ni otros inventarios.
UPDATE inventario_unidad_digital u
   SET es_demo=TRUE
  FROM producto p
 WHERE p.id_producto=u.id_producto
   AND p.sku IN ('DH-27','DH-28','DH-29','DH-30','DH-37','DH-38','DH-39','DH-40')
   AND u.huella_unica IN (
       'db9f6c8b8350c9bbfa1bf9332f65876e65153418c0ff4b2b545932fe93e38f1a',
       'd92d57692c374655c92ceedecff176d01a8e5b25da8e843b47e3241791782a3f',
       'c63b63b56e972130359a69350514bd799a4f44428a6eb306ec4b2b537d4dfef1',
       'af7fe937d46fa7bac382888d01df36f95ad6904faa8ccebfba3071619b2c0d1c',
       'ddddb13c3b782e5a2ebfd3b0c5954f5d9272c77d76ab270b359c060e2df5d5e8',
       'f2c01a41d524982f605eecf6f1ad4ec4fd40e8113a20d592703515b2bbabb3ce',
       'd18150c9219c217b1c5761a48b4ea8395fa63c4ba253d9f04f5bd747442ff5ef',
       'be77686e990ebb09dfabbc5c4c7fff2b54f46341a5b690749ed9aa77e20005f4'
   )
   AND u.es_demo IS DISTINCT FROM TRUE;

COMMIT;

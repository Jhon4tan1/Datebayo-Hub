-- Datebayo Hub V6 — cancelación del cliente antes de validar el pago.
-- Aditiva: amplía el catálogo de estados; no cambia ni elimina transacciones existentes.
BEGIN;
ALTER TABLE pago DROP CONSTRAINT IF EXISTS pago_estado_check;
ALTER TABLE pago ADD CONSTRAINT pago_estado_check
    CHECK (estado IN ('pendiente','en_revision','aprobado','observado','rechazado','cancelado','reembolsado'));
COMMIT;
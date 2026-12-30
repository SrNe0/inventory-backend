-- Libro mayor de movimientos de inventario: cada fila es un hecho que ya ocurrió y no se modifica.
-- Un error se corrige con otro movimiento, nunca editando o borrando el original.
--
-- Reglas de negocio que la BASE DE DATOS debe imponer (no solo el código):
--   ENTRY       quantity > 0   new_stock = previous_stock + quantity
--   EXIT        quantity > 0   new_stock = previous_stock - quantity
--   ADJUSTMENT  quantity >= 0  new_stock = quantity (valor absoluto contado), reason obligatorio y no vacío

CREATE TABLE stock_movement (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES product (id) ON DELETE RESTRICT,
    type VARCHAR(20) NOT NULL,
    quantity INTEGER NOT NULL,
    previous_stock INTEGER NOT NULL,
    new_stock INTEGER NOT NULL,
    reason VARCHAR(255),
    created_by VARCHAR(50) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_stock_movement_type CHECK (type IN ('ENTRY', 'EXIT', 'ADJUSTMENT')),
    CONSTRAINT ck_stock_movement_stocks CHECK (previous_stock >= 0 AND new_stock >= 0),
    CONSTRAINT ck_stock_movement_quantity CHECK (
        (type IN ('ENTRY', 'EXIT') AND quantity > 0)
        OR (type = 'ADJUSTMENT' AND quantity >= 0)
    ),
    CONSTRAINT ck_stock_movement_arithmetic CHECK (
        (type = 'ENTRY' AND new_stock = previous_stock + quantity)
        OR (type = 'EXIT' AND new_stock = previous_stock - quantity)
        OR (type = 'ADJUSTMENT' AND new_stock = quantity)
    ),
    CONSTRAINT ck_stock_movement_reason CHECK (
        type <> 'ADJUSTMENT' OR (reason IS NOT NULL AND btrim(reason) <> '')
    )
);

CREATE INDEX ix_stock_movement_product_created
    ON stock_movement (product_id, created_at DESC);

-- Inmutabilidad en base de datos: rechaza UPDATE y DELETE por fila.
-- Nota: un trigger FOR EACH ROW no bloquea TRUNCATE (las pruebas lo usan para limpiar);
-- en producción el usuario de BD de la aplicación no debe tener privilegio TRUNCATE.
CREATE FUNCTION reject_stock_movement_change()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Los movimientos de inventario son inmutables: no se permite % sobre stock_movement', TG_OP;
END;
$$;

CREATE TRIGGER trg_stock_movement_immutable
    BEFORE UPDATE OR DELETE ON stock_movement
    FOR EACH ROW
    EXECUTE FUNCTION reject_stock_movement_change();

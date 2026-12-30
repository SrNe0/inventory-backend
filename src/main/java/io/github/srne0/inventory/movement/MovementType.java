package io.github.srne0.inventory.movement;

/**
 * Tipo de movimiento. ENTRY suma, EXIT resta y ADJUSTMENT fija el stock a un valor absoluto
 * (por ejemplo, tras un conteo físico).
 */
public enum MovementType {
    ENTRY,
    EXIT,
    ADJUSTMENT
}

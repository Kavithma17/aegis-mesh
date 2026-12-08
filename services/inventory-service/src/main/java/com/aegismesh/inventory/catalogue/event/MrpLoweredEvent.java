package com.aegismesh.inventory.catalogue.event;

import java.math.BigDecimal;
import java.util.UUID;

/*
 * Published (in-process, inside the same transaction) when a
 * medicine's MRP is set or lowered. The stock module listens
 * and caps any pharmacy price above it, so the catalogue never
 * has to depend on the stock module.
 */
public record MrpLoweredEvent(
                UUID medicineId,
                String medicineCode,
                BigDecimal newMaxRetailPrice) {
}

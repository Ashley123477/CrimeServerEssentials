package uk.co.crimecraft.crimeserveressentials.module.audit;

/** Immutable server-side snapshots; amounts use integer currency units. */
public record AuditRecord(long id, long time, String actor, String name, String action,
                          String dimension, int x, int y, int z, String target,
                          String details, String before, String after, String transaction) {}

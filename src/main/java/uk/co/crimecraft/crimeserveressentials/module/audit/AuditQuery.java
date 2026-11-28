package uk.co.crimecraft.crimeserveressentials.module.audit;

public record AuditQuery(long since, String actor, String action, String dimension,
                         Integer x, Integer y, Integer z, Integer chunkX, Integer chunkZ,
                         String transaction, int limit, int offset) {
    public AuditQuery {
        if (since < 0 || limit < 1 || limit > 20001 || offset < 0) throw new IllegalArgumentException("Invalid query bounds");
    }
}

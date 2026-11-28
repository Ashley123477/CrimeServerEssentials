package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Nested, exception-safe scopes; never infer an actor from nearby players. */
public final class AuditContext implements AutoCloseable {
    public record Actor(String uuid,String name,String cause,String transaction,BlockPos anchor) {}
    private static final ThreadLocal<Actor> CURRENT=new ThreadLocal<>();
    private final Actor previous;
    private AuditContext(Actor value) { previous=CURRENT.get(); CURRENT.set(value); }
    public static AuditContext open(ServerPlayer player,String cause,BlockPos anchor) {
        var existing=CURRENT.get();
        return new AuditContext(new Actor(player.getUUID().toString(),player.getGameProfile().getName(),cause,
                existing==null?UUID.randomUUID().toString():existing.transaction(),anchor));
    }
    public static Actor current() { return CURRENT.get(); }
    public static AuditContext system(String cause) {
        var existing=CURRENT.get();
        return new AuditContext(existing==null?new Actor("","#environment",cause,UUID.randomUUID().toString(),BlockPos.ZERO):existing);
    }
    @Override public void close() { if(previous==null) CURRENT.remove(); else CURRENT.set(previous); }
}

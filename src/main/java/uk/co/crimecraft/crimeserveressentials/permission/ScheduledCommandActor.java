package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;

/** Persist player provenance with vanilla scheduled callbacks, including function tags. */
public interface ScheduledCommandActor {
    String NBT_KEY = "CrimeServerEssentialsActor";
    ThreadLocal<UUID> SCHEDULING = new ThreadLocal<>();
    UUID cse$getActor();
    void cse$setActor(UUID actor);

    /** Source copies must retain provenance even if the timer enqueues into an existing queue. */
    record Output(CommandSource delegate, UUID actor) implements CommandSource {
        @Override public void sendSystemMessage(Component message) { delegate.sendSystemMessage(message); }
        @Override public boolean acceptsSuccess() { return delegate.acceptsSuccess(); }
        @Override public boolean acceptsFailure() { return delegate.acceptsFailure(); }
        @Override public boolean shouldInformAdmins() { return delegate.shouldInformAdmins(); }
        @Override public boolean alwaysAccepts() { return delegate.alwaysAccepts(); }
    }

    static UUID sourceActor(CommandSourceStack source) {
        return source.source instanceof Output output ? output.actor : null;
    }

    static void schedule(CommandSourceStack source, Runnable action) {
        UUID previous = SCHEDULING.get();
        UUID actor = CommandGate.schedulingActor(source);
        if (actor == null) SCHEDULING.remove(); else SCHEDULING.set(actor);
        try { action.run(); }
        finally { if (previous == null) SCHEDULING.remove(); else SCHEDULING.set(previous); }
    }

    static void save(Object callback, CompoundTag tag) {
        if (callback instanceof ScheduledCommandActor tracked && tracked.cse$getActor() != null)
            tag.putUUID(NBT_KEY, tracked.cse$getActor());
    }

    static void load(Object callback, CompoundTag tag) {
        if (callback instanceof ScheduledCommandActor tracked)
            tracked.cse$setActor(tag.hasUUID(NBT_KEY) ? tag.getUUID(NBT_KEY) : null);
    }
}

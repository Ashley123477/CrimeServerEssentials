package uk.co.crimecraft.crimeserveressentials.mixin;

import com.google.gson.JsonObject;
import net.minecraft.server.players.StoredUserEntry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StoredUserEntry.class)
public interface StoredUserEntryAccessor {
    @Invoker("serialize") void cse$serialize(JsonObject target);
}

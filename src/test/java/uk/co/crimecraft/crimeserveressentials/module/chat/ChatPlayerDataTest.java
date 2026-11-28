package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatPlayerDataTest {
    @Test void roundTripRetainsIndependentUuidProfilesAndStyles() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var data = new ChatPlayerData();
        data.nickname(first, "&6Boss");
        data.tag(first, "criminal");
        data.nickname(second, "Other");
        var loaded = ChatPlayerData.load(data.save(new CompoundTag(), null), null);
        assertEquals("&6Boss", loaded.nickname(first));
        assertEquals("criminal", loaded.tag(first));
        assertEquals("Other", loaded.nickname(second));
        assertEquals("", loaded.tag(second));
        assertFalse(loaded.isDirty());
    }

    @Test void resetRemovesPersistedSelectionsAndMarksDirty() {
        var uuid = UUID.randomUUID();
        var data = new ChatPlayerData();
        data.nickname(uuid, "Boss");
        data.tag(uuid, "vip");
        data.setDirty(false);
        data.nickname(uuid, "Boss");
        assertFalse(data.isDirty());
        data.nickname(uuid, "");
        data.tag(uuid, "");
        assertTrue(data.isDirty());
        var nbt = data.save(new CompoundTag(), null);
        assertTrue(nbt.getCompound("nicknames").isEmpty());
        assertTrue(nbt.getCompound("tags").isEmpty());
    }

    @Test void malformedEntryDoesNotEraseValidProfiles() {
        var valid = UUID.randomUUID();
        var nbt = new CompoundTag();
        var nicknames = new CompoundTag();
        nicknames.putString(valid.toString(), "Boss");
        nicknames.putString("broken-id", "Bad");
        nbt.put("nicknames", nicknames);
        assertEquals("Boss", ChatPlayerData.load(nbt, null).nickname(valid));
    }
}

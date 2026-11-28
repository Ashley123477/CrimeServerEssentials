package uk.co.crimecraft.crimeserveressentials.module.afk;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ManualAfkStateTest {
    @Test void togglesAndAutomaticReturnCannotSpamAnnouncements() {
        var state = new ManualAfkState();
        UUID player = UUID.randomUUID();
        assertEquals(new ManualAfkState.Change(true, true, true), state.toggle(player, 0));
        assertFalse(state.toggle(player, 1).accepted());
        assertEquals(new ManualAfkState.Change(true, false, false), state.activity(player, 2));
        assertFalse(state.isAway(player));
        assertFalse(state.toggle(player, ManualAfkState.COOLDOWN - 1).accepted());
        assertTrue(state.toggle(player, ManualAfkState.COOLDOWN).announce());
        assertTrue(state.activity(player, ManualAfkState.COOLDOWN * 2).announce());
        assertFalse(state.activity(player, ManualAfkState.COOLDOWN * 3).accepted());
    }
    @Test void manualReturnTogglesOffAndPlayersHaveIndependentBudgets() {
        var state = new ManualAfkState();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        state.toggle(first, 0);
        assertTrue(state.toggle(second, 1).accepted());
        assertEquals(new ManualAfkState.Change(true, false, true), state.toggle(first, ManualAfkState.COOLDOWN));
        state.remove(second);
        assertFalse(state.isAway(second));
        assertTrue(state.toggle(second, 2).accepted());
        state.clear();
        assertFalse(state.isAway(second));
    }
}

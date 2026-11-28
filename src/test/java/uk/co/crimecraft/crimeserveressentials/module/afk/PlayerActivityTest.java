package uk.co.crimecraft.crimeserveressentials.module.afk;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlayerActivityTest {
    @Test void walkingJumpingAndLookingCount() {
        assertTrue(PlayerActivity.movement(.1, 0, 0, 0, 0, false, false, true, true));
        assertTrue(PlayerActivity.movement(0, .42, 0, 0, 0, false, false, true, false));
        assertTrue(PlayerActivity.looking(0, 0, 10, 0));
        assertTrue(PlayerActivity.looking(0, 0, 0, 10));
    }
    @Test void passiveMotionAndUnchangedPacketsDoNotCount() {
        assertFalse(PlayerActivity.movement(.1, 0, 0, 0, 0, true, false, true, true));
        assertFalse(PlayerActivity.movement(.1, 0, 0, 0, 0, false, true, true, true));
        assertFalse(PlayerActivity.movement(.1, 0, 0, .1, 0, false, false, true, true));
        assertFalse(PlayerActivity.movement(0, -.1, 0, 0, 0, false, false, false, false));
        assertFalse(PlayerActivity.movement(0, 0, 0, 0, 0, false, false, true, true));
        assertFalse(PlayerActivity.looking(0, 0, 0, 0));
        assertFalse(PlayerActivity.looking(180, 0, -180, 0));
        assertFalse(PlayerActivity.looking(0, 0, Float.NaN, 0));
    }
}

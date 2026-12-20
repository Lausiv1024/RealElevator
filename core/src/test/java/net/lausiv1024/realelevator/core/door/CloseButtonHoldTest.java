package net.lausiv1024.realelevator.core.door;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class CloseButtonHoldTest {
    @Test
    void onlyAnUninterruptedHoldOnTheSameButtonCounts() {
        CloseButtonHold hold = new CloseButtonHold();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        hold.press(a, 0, 0);
        for (int tick = 4; tick < 100; tick += 4) {
            assertFalse(hold.repeat(a, 0, tick));
        }
        assertFalse(hold.repeat(b, 0, 100));
        assertFalse(hold.repeat(a, 1, 100));
        assertTrue(hold.repeat(a, 0, 100));
        hold.release(b, 0);
        hold.release(a, 1);
        assertTrue(hold.isHeld(101));
        hold.release(a, 0);
        assertFalse(hold.isHeld(101));
        assertFalse(hold.repeat(a, 0, 104));
    }

    @Test
    void repeatedPressesAndMissingReleaseCannotLeaveTheBeamDisabled() {
        CloseButtonHold hold = new CloseButtonHold();
        UUID player = UUID.randomUUID();
        for (int tick = 0; tick <= 200; tick += 4) {
            hold.press(player, 0, tick);
            assertFalse(hold.repeat(player, 0, tick + 1));
        }
        for (int tick = 204; tick <= 300; tick += 4) {
            hold.repeat(player, 0, tick);
        }
        assertTrue(hold.isHeld(300));
        assertFalse(hold.isHeld(309));
        assertFalse(hold.repeat(player, 0, 310));
    }
}

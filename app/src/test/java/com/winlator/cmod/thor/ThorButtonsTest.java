package com.winlator.cmod.thor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The prompt labels the ThorButtons mod reads come from the controller layout itself. */
public class ThorButtonsTest {
    @Test
    public void labelsFollowTheLayout() {
        Map<String, String> m = VotvGamepad.promptLabels();
        for (VotvGamepad.Control c : VotvGamepad.BUTTONS) assertEquals(c.label, m.get(c.key));
        assertEquals("X", m.get("E"));
        assertEquals("A", m.get("SpaceBar"));
        assertEquals("RT", m.get("LeftMouseButton"));
        assertEquals("L3", m.get("LeftShift"));
        assertEquals("LS", m.get("W"));
    }

    @Test
    public void everyButtonIsUsedOnce() {
        Set<Integer> codes = new HashSet<>();
        Set<String> keys = new HashSet<>();
        for (VotvGamepad.Control c : VotvGamepad.BUTTONS) {
            assertTrue("button listed twice: " + c.label, codes.add(c.keycode));
            assertTrue("key listed twice: " + c.key, keys.add(c.key));
        }
    }

    @Test
    public void buttonsFileIsTabSeparated() {
        String f = ThorLink.buttonsFile();
        assertTrue(f.startsWith("#"));
        assertTrue(f.contains("\nE\tX\n"));
        assertTrue(f.contains("\nLeftControl\tB\n"));
        for (String line : f.split("\n")) {
            if (line.startsWith("#")) continue;
            assertEquals(line, 2, line.split("\t").length);
        }
    }
}

package app.rewind;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class CompactChipTest {
    @Test public void focusRevealsNameAndLeavingRestoresIconOnly() {
        CompactChip service = new CompactChip("K", "Kick");
        assertEquals("K", service.display(false));
        assertEquals("Kick", service.display(true));
        assertEquals("K", service.display(false));
        CompactChip drawable = new CompactChip("", "  Refresh");
        assertEquals("  Refresh", drawable.display(true));
        assertEquals("", drawable.display(false));
    }
}

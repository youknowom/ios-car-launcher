package app.carhome.launcher;

import org.junit.Test;
import static org.junit.Assert.*;

public class NavigationParserTest {
    @Test public void parsesExplicitSummaryAndTurn() {
        NavigationParser.State s = NavigationParser.parse(false, true, "18 min · 12 km", "Turn right onto Main Road", "In 300 m", "Navigating to Nashik");
        assertNotNull(s);
        assertEquals("18 min", s.eta);
        assertEquals("12 km", s.remaining);
        assertEquals("Turn right onto Main Road", s.instruction);
        assertEquals("300 m", s.turnDistance);
        assertEquals("Nashik", s.destination);
    }
    @Test public void keepsOnlyExposedFields() {
        NavigationParser.State s = NavigationParser.parse(true, true, "Turn left in 500 m");
        assertNotNull(s);
        assertEquals("", s.eta);
        assertEquals("", s.remaining);
        assertEquals("", s.destination);
        assertEquals("500 m", s.turnDistance);
        assertEquals("Turn left in 500 m", s.instruction);
    }
    @Test public void ignoresUnrelatedMapsNotifications() {
        assertNull(NavigationParser.parse(false, false, "18 min · 12 km", "Turn right"));
        assertNull(NavigationParser.parse(false, true, "Location shared", "Updated 3 min ago", "Continue in Maps"));
        assertNull(NavigationParser.parse(false, true, "Explore nearby places"));
    }
    @Test public void handlesHoursAndLocalUnits() {
        NavigationParser.State s = NavigationParser.parse(true, true, "1 hr 5 min · 45 km", "Keep left in 1 km");
        assertEquals("1 hr 5 min", s.eta);
        assertEquals("45 km", s.remaining);
        NavigationParser.State local = NavigationParser.parse(true, true, "१८ मिनिटे · १२ किमी", "डावीकडे वळा");
        assertEquals("१८ मिनिटे", local.eta);
        assertEquals("१२ किमी", local.remaining);
        assertEquals("डावीकडे वळा", local.instruction);
    }
    @Test public void emptyNavigationCategoryDoesNotInventDetails() {
        NavigationParser.State s = NavigationParser.parse(true, true);
        assertNotNull(s);
        assertEquals("", s.eta);
        assertEquals("", s.instruction);
    }
}

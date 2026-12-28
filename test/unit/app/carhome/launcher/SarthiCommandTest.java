package app.carhome.launcher;

import org.junit.Test;
import static org.junit.Assert.*;

public class SarthiCommandTest {
    private static void check(String text, SarthiCommand.Kind kind, String value) {
        SarthiCommand c = SarthiCommand.parse(text);
        assertEquals(text, kind, c.kind);
        assertEquals(text, value, c.value);
    }
    @Test public void navigation() {
        check("Nashik cha map lavto", SarthiCommand.Kind.NAV, "nashik");
        check("Nashik jane ka map lagao", SarthiCommand.Kind.NAV, "nashik");
        check("Take me to Nashik", SarthiCommand.Kind.NAV, "nashik");
        check("ghari gheun chal", SarthiCommand.Kind.HOME, "");
        check("office gheun chal", SarthiCommand.Kind.WORK, "");
    }
    @Test public void musicAndControls() {
        check("music play karo", SarthiCommand.Kind.PLAY, "");
        check("Play Midnight Drive", SarthiCommand.Kind.PLAY, "midnight drive");
        check("awaaz kami kar", SarthiCommand.Kind.DOWN, "");
        check("volume up", SarthiCommand.Kind.UP, "");
        check("next song", SarthiCommand.Kind.NEXT, "");
        check("mute kar", SarthiCommand.Kind.MUTE, "");
        check("something unrelated", SarthiCommand.Kind.UNKNOWN, "");
    }
}

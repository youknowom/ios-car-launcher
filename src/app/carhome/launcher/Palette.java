package app.carhome.launcher;

/** CarPlay-inspired translucent glass palette for Day and Night. */
final class Palette {
    final boolean light;
    final int bg, panel, glass, glassAlt, stroke, chip, line, dot, lit, ink, soft, accent, alert, warn, warnInk, over;

    Palette(boolean light) {
        this.light = light;
        bg          = light ? 0xFFEAF0FA : 0xFF0A0D22;
        panel       = light ? 0xFFFFFFFF : 0xFF1C1C22;
        glass       = light ? 0xD8FFFFFF : 0x9E191C30;
        glassAlt    = light ? 0xEBF4F7FF : 0xB821243C;
        stroke      = light ? 0x99FFFFFF : 0x2EFFFFFF;
        chip        = light ? 0x80E5EAF5 : 0x33FFFFFF;
        line        = light ? 0x261C1C1E : 0x26FFFFFF;
        dot         = light ? 0x381C1C1E : 0x45FFFFFF;
        lit         = light ? 0xFF007AFF : 0xFF0A84FF;
        ink         = light ? 0xFF14161F : 0xFFFFFFFF;
        soft        = light ? 0xFF4F5466 : 0xCCDFE4F5;
        accent      = light ? 0xFF007AFF : 0xFF0A84FF;
        alert       = light ? 0xFFFF3B30 : 0xFFFF453A;
        warn        = light ? 0xFFFF9500 : 0xFFFF9F0A;
        warnInk     = light ? 0xFFFFFFFF : 0xFF1C1C1E;
        over        = light ? 0xFFFF3B30 : 0xFFFF453A;
    }

    int lowDots() { return light ? 0xFFFF9500 : warn; }
}

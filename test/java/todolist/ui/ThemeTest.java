package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;

import org.junit.jupiter.api.Test;

class ThemeTest {

    @Test
    void darkPaletteChangesCoreColorsAndRestoresLight() {
        boolean previous = Theme.isDark();
        try {
            Theme.setDark(false);
            Color lightBackground = Theme.BG;
            Color lightCard = Theme.CARD;
            Color lightText = Theme.TEXT_MAIN;
            assertFalse(Theme.isDark());

            Theme.setDark(true);
            assertTrue(Theme.isDark());
            assertNotEquals(lightBackground, Theme.BG);
            assertNotEquals(lightCard, Theme.CARD);
            assertNotEquals(lightText, Theme.TEXT_MAIN);
            assertTrue(Theme.BG.getRed() < 80, "dark background should be dark");
            assertTrue(Theme.TEXT_MAIN.getRed() > 180, "dark theme text should be light");
            assertTrue(Theme.tint(Theme.PRIMARY).getRed() < Theme.CARD.getRed() + 80);

            Theme.setDark(false);
            assertEquals(lightBackground, Theme.BG);
            assertEquals(lightCard, Theme.CARD);
            assertEquals(lightText, Theme.TEXT_MAIN);
            assertFalse(Theme.isDark());
        } finally {
            Theme.setDark(previous);
        }
    }
}

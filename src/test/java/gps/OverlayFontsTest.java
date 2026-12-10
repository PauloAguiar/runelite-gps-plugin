package gps;

import java.awt.Font;
import java.io.InputStream;
import net.runelite.client.config.FontType;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The directions overlay's three fonts (current step, next step, the rest): the native RuneScape
 * faces by default, or a custom font from RuneLite's font editor on every line with the current
 * step still bold (feature request 2026-11-04; the size presets went with it to save hub tokens).
 */
public class OverlayFontsTest
{
	@Test
	public void directionMarkersFitRuneLitesOwnFonts() throws Exception
	{
		// RuneLite's composed fonts may gain extra glyphs from the operating system.
		for (Font font : RouteDirectionsOverlay.fontsFor(null))
		{
			assertReadableMarkers(font);
		}
		// The bundled faces also exercise the fallback on systems with complete glyph coverage.
		for (String file : new String[]{"runescape.ttf", "runescape_bold.ttf", "runescape_small.ttf"})
		{
			try (InputStream stream = FontManager.class.getResourceAsStream(file))
			{
				assertReadableMarkers(Font.createFont(Font.TRUETYPE_FONT, stream));
			}
		}
	}

	private static void assertReadableMarkers(Font font)
	{
		String[][] rows = {
			{"      • Use Construct. cape(t)", "      - Use Construct. cape(t)"},
			{"✓ 1. Construction cape: Tele to POH", "1. Construction cape: Tele to POH"},
			{"2. 🍄 Fairy ring to AIR → DLR", "2. Fairy ring to AIR -> DLR"},
			{"3. ⛵ Embark at Port Sarim", "3. Embark at Port Sarim"}
		};
		for (String[] row : rows)
		{
			String rendered = RouteDirectionsOverlay.labelFor(font, row[0]);
			assertEquals(font.canDisplayUpTo(row[0]) < 0 ? row[0] : row[1], rendered);
			assertEquals(-1, font.canDisplayUpTo(rendered));
		}
	}

	@Test
	public void aFontThatSupportsTheDetailMarkerKeepsIt()
	{
		Font font = new Font(Font.DIALOG, Font.PLAIN, 14);
		String original = "      • Use Construct. cape(t)";
		assertEquals(-1, font.canDisplayUpTo(original));
		assertEquals(original, RouteDirectionsOverlay.labelFor(font, original));
	}

	@Test
	public void theNativeFacesKeepTheirHierarchy()
	{
		Font[] fonts = RouteDirectionsOverlay.fontsFor(null);
		assertEquals(FontManager.getRunescapeBoldFont(), fonts[0]);
		assertEquals(FontManager.getRunescapeFont(), fonts[1]);
		assertEquals(FontManager.getRunescapeSmallFont(), fonts[2]);
	}

	@Test
	public void aCustomFontDrawsEveryLineWithTheCurrentStepBold()
	{
		Font[] fonts = RouteDirectionsOverlay.fontsFor(FontType.REGULAR.withFamily("Dialog").withSize(14));
		assertEquals("Dialog", fonts[0].getFamily());
		assertEquals(14, fonts[0].getSize());
		assertTrue("the current step keeps its bold weight", fonts[0].isBold());
		assertEquals(14, fonts[1].getSize());
		assertEquals(14, fonts[2].getSize());
	}
}

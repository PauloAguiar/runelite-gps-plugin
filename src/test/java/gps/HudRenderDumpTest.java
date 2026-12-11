package gps;

import gps.pathfinder.PathStep;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import net.runelite.api.Client;
import org.junit.Test;
import org.mockito.Mockito;

/**
 * Scratch harness: renders the directions HUD's "Finding the best route" panel headlessly to a
 * PNG (GPS_HUD_DUMP=path) so its layout can be inspected without a client. The pickup regression below also runs without an output path.
 */
public class HudRenderDumpTest
{
	@Test
	public void packedWithdrawalsStayOnTheHudAtTheBankEvenWithoutAWalkingStep()
	{
		var plugin = Mockito.mock(ShortestPathPlugin.class);
		Mockito.when(plugin.display()).thenReturn(OverlaySettings.from(new TestShortestPathConfig()));
		var overlay = new RouteDirectionsOverlay(Mockito.mock(Client.class), plugin);
		overlay.setClearChildren(false);
		var g = new BufferedImage(420, 160, BufferedImage.TYPE_INT_ARGB).createGraphics();
		try
		{
			RouteOption bankTile = new RouteOption(List.of(new PathStep(42, false, 0)), List.of(), List.of(), List.of(), 0, 0, true, Set.of(), List.of(), 0);
			for (RouteOption atBank : java.util.Arrays.asList(null, bankTile))
			{
				Mockito.when(plugin.getDisplayedRoute()).thenReturn(atBank);
				Mockito.when(plugin.packingList()).thenReturn(List.of("2 x law rune"));
				overlay.getPanelComponent().getChildren().clear();
				org.junit.Assert.assertNotNull(overlay.render(g));
				int oneItem = overlay.getPanelComponent().getChildren().size();
				overlay.getPanelComponent().getChildren().clear();
				Mockito.when(plugin.packingList()).thenReturn(List.of("2 x law rune", "Earth staff"));
				org.junit.Assert.assertNotNull(overlay.render(g));
				org.junit.Assert.assertEquals(oneItem + 1, overlay.getPanelComponent().getChildren().size());
				Mockito.when(plugin.packingList()).thenReturn(List.of());
				org.junit.Assert.assertNull(overlay.render(g));
			}
		}
		finally
		{
			g.dispose();
		}
	}

	@Test
	public void dumpFindingPanel() throws Exception
	{
		if (System.getenv("GPS_HUD_DUMP") == null)
		{
			return;
		}
		ShortestPathPlugin plugin = Mockito.mock(ShortestPathPlugin.class, Mockito.withSettings().lenient());
		Mockito.when(plugin.isFindingRoute()).thenReturn(true);
		Mockito.when(plugin.getDisplayedRoute()).thenReturn(null);
		// The overlay reads its settings through the plugin's snapshot: the shipped defaults.
		Mockito.when(plugin.display()).thenReturn(OverlaySettings.from(new TestShortestPathConfig()));

		RouteDirectionsOverlay overlay = new RouteDirectionsOverlay(Mockito.mock(Client.class), plugin);
		// Plain, an ordinary destination line, and a bank trip that will resume a route.
		String[][] cases = {{"plain", null}, {"source", "Destination set by Slayer gear advisor"},
			{"place", BankDetour.headerLine("search", "Dwarven Mine", null, false)},
			{"detour", BankDetour.headerLine("nearest bank", null,
				BankDetour.Route.of(java.util.Set.of(1), "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED), false)}};
		for (String[] variant : cases)
		{
			Mockito.when(plugin.getDestinationLine()).thenReturn(variant[1]);
			Mockito.when(plugin.isBankDetour()).thenReturn("detour".equals(variant[0]));
			BufferedImage image = new BufferedImage(420, 160, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
			// A game-like backdrop so the translucent panel reads as it does in the client.
			g.setColor(new Color(0x4A, 0x6B, 0x3A));
			g.fillRect(0, 0, image.getWidth(), image.getHeight());
			g.setFont(net.runelite.client.ui.FontManager.getRunescapeFont());
			g.translate(10, 10);
			// The panel component sizes itself from the previous frame: render twice, keep the second.
			overlay.render(g);
			g.setColor(new Color(0x4A, 0x6B, 0x3A));
			g.fillRect(-10, -10, image.getWidth(), image.getHeight());
			Dimension size = overlay.render(g);
			g.dispose();
			File out = new File(System.getenv("GPS_HUD_DUMP") + "-" + variant[0] + ".png");
			ImageIO.write(image, "png", out);
			System.out.println("wrote " + out.getAbsolutePath() + " panel=" + size
				+ " children=" + overlay.getPanelComponent().getChildren().size());
		}
	}
}

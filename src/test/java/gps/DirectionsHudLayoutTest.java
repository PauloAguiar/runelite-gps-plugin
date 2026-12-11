package gps;

import gps.pathfinder.PathStep;
import gps.pathfinder.PathfinderConfig;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.awt.AlphaComposite;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import net.runelite.api.Client;
import net.runelite.client.config.FontType;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class DirectionsHudLayoutTest
{
	private final ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
	private final RouteDirectionsOverlay hud = new RouteDirectionsOverlay(mock(Client.class), plugin);

	private void settings(boolean compact, boolean large)
	{
		when(plugin.display()).thenReturn(OverlaySettings.from(new TestShortestPathConfig()
		{
			@Override public boolean compactOverlay() { return compact; }
			@Override public boolean useCustomOverlayFont() { return large; }
			@Override public FontType overlayFont() { return FontType.REGULAR.withFamily("Dialog").withSize(32); }
		}));
	}

	private void route(int wait, int travel)
	{
		int origin = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int landing = WorldPointUtil.packWorldPoint(2440, 3090, 0);
		var teleport = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_MINIGAME)
			.displayInfo("Castle Wars").destination(landing).duration(travel).build();
		var path = List.of(new PathStep(origin, false), new PathStep(landing, false, 0, false, teleport, wait));
		var route = new RouteOption(path, List.of(teleport.method()), List.of(1), List.of(travel), 0, 0, true, Set.of(), List.of(0), 0);
		when(plugin.getPathfinderConfig()).thenReturn(mock(PathfinderConfig.class));
		when(plugin.getPlayerLocation()).thenReturn(WorldPointUtil.UNDEFINED);
		when(plugin.getDisplayedRoute()).thenReturn(route);
		var steps = RouteDirections.build(plugin, route);
		when(plugin.getRouteDirections(route)).thenReturn(steps);
	}

	@Test
	public void onlyTheTopRightEtaReactsToTimingChanges() throws IOException
	{
		for (boolean compact : List.of(false, true))
		{
			settings(compact, false);
			route(10, 20);
			BufferedImage initial = render("To Castle Wars");
			route(0, 30);
			assertTrue("The cooldown instruction takes its own row", render("To Castle Wars").getHeight() < initial.getHeight());
			route(20, 10);
			assertNull("Changing individual step times with the same total must not change the HUD",
				difference(initial, render("To Castle Wars")));
			route(20, 20);
			Rectangle changed = difference(initial, render("To Castle Wars"));
			if (compact)
			{
				assertNull(changed);
				assertNull("Compact mode hides the destination", difference(initial, render("To a different destination")));
			}
			else
			{
				assertNotNull("Changing the total must update the ETA", changed);
				assertTrue("Only the top-right ETA may change: " + changed,
					changed.x > initial.getWidth() / 2 && changed.getMaxY() <= divider(initial));
				String dump = System.getenv("GPS_HUD_DUMP");
				if (dump != null) ImageIO.write(initial, "png", new File(dump + "-active.png"));
			}
		}
	}

	@Test
	public void destinationAndEtaFitAboveTheDividerAtNativeAndLargeFontSizes()
	{
		for (boolean large : List.of(false, true))
		{
			settings(false, large);
			for (int repetitions : List.of(1, 20))
			{
				String destination = "To " + "Draynor ".repeat(repetitions).stripTrailing();
				// An anagram keeps the panel width constant while changing ink across the title.
				String replacement = "To " + "Dornyar ".repeat(repetitions).stripTrailing();
				route(0, 20);
				BufferedImage initial = render(destination);
				Rectangle title = difference(initial, render(replacement));
				assertAboveDivider(initial, title);
				route(0, 30);
				Rectangle eta = difference(initial, render(destination));
				assertAboveDivider(initial, eta);
				assertTrue("Destination and ETA must occupy separate columns: " + title + ", " + eta,
					title.getMaxX() < eta.x);
			}
		}
	}

	@Test
	public void destinationAppearsAboveTheDividerWhileFindingPickingUpAndAfterArrival()
	{
		settings(false, false);
		String first = "To East Bank", second = "To Eats Bank";
		when(plugin.isFindingRoute()).thenReturn(true);
		assertNull("An unnamed destination uses the GPS title", difference(render(null), render("GPS")));
		BufferedImage finding = render(first);
		assertAboveDivider(finding, difference(finding, render(second)));

		when(plugin.isFindingRoute()).thenReturn(false);
		when(plugin.packingList()).thenReturn(List.of("Law rune"));
		BufferedImage pickups = render(first);
		assertAboveDivider(pickups, difference(pickups, render(second)));

		when(plugin.packingList()).thenReturn(List.of());
		hud.markArrived(first, 25000);
		BufferedImage arrived = render(null);
		hud.markArrived(second, 25000);
		assertAboveDivider(arrived, difference(arrived, render(null)));
		hud.markArrived(first, 35000);
		Rectangle elapsed = difference(arrived, render(null));
		assertNotNull("Arrival still displays elapsed journey time", elapsed);
		assertTrue(elapsed.y > divider(arrived));
	}

	private BufferedImage render(String destination)
	{
		when(plugin.getDestinationLine()).thenReturn(destination);
		BufferedImage canvas = new BufferedImage(1000, 400, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = canvas.createGraphics();
		try
		{
			graphics.setFont(FontManager.getRunescapeFont());
			hud.render(graphics); // RuneLite lays out the panel background using the previous frame.
			graphics.setComposite(AlphaComposite.Clear);
			graphics.fillRect(0, 0, canvas.getWidth(), canvas.getHeight());
			graphics.setComposite(AlphaComposite.SrcOver);
			Dimension size = hud.render(graphics);
			assertNotNull(size);
			return canvas.getSubimage(0, 0, size.width, size.height);
		}
		finally
		{
			graphics.dispose();
		}
	}

	private static void assertAboveDivider(BufferedImage image, Rectangle changed)
	{
		assertNotNull("The label must be visible", changed);
		assertTrue("The label must be entirely above the divider: " + changed, changed.getMaxY() <= divider(image));
	}

	private static int divider(BufferedImage image)
	{
		// The blue divider runs across the panel. The pin, badge and highlighted step cover only part of a row.
		for (int y = 0; y < image.getHeight(); y++)
		{
			boolean blue = true;
			for (int x = 8; x < image.getWidth() - 8 && blue; x++)
			{
				int rgb = image.getRGB(x, y);
				blue = (rgb & 255) > ((rgb >> 16) & 255) + 40;
			}
			if (blue) return y;
		}
		throw new AssertionError("No blue divider in the rendered HUD");
	}

	private static Rectangle difference(BufferedImage before, BufferedImage after)
	{
		assertEquals("Panel width", before.getWidth(), after.getWidth());
		assertEquals("Panel height", before.getHeight(), after.getHeight());
		Rectangle changed = null;
		for (int y = 0; y < before.getHeight(); y++)
		{
			for (int x = 0; x < before.getWidth(); x++)
			{
				if (before.getRGB(x, y) == after.getRGB(x, y)) continue;
				if (changed == null) changed = new Rectangle(x, y, 1, 1);
				else changed.add(new Rectangle(x, y, 1, 1));
			}
		}
		return changed;
	}
}

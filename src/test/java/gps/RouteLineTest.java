package gps;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The scene line is translucent, so a pixel painted twice comes out more opaque than the colour. Drawn
 * onto a transparent image, the alpha of each pixel tells how often the line went over it.
 */
public class RouteLineTest
{
	private static final Color LIVE = new Color(0, 255, 255, 127);
	private static final Color DONE = new Color(128, 128, 128, 127);
	// Ripple centres sit on steps 0, 60, ... at time zero, so a route starting at step 21 shows none.
	private static final int NO_RIPPLE = 21;

	@Test
	public void joinsAreNotPaintedTwice()
	{
		BufferedImage image = draw(line -> addRoute(line, NO_RIPPLE, LIVE, false, false, 20, 50, 60, 50, 100, 50, 140, 90, 140, 130));
		assertEquals(127, maxAlpha(image));
		for (int x = 25; x <= 100; x++)
		{
			assertEquals("x=" + x, 127, alpha(image, x, 50));
		}
	}

	@Test
	public void arrowheadsMergeIntoTheLine()
	{
		BufferedImage image = draw(line -> addRoute(line, NO_RIPPLE, LIVE, true, false, 20, 50, 60, 50, 100, 50, 140, 90, 140, 130));
		assertEquals(127, maxAlpha(image));
		// On the line under the arrowhead, and on the arrowhead beside the line.
		assertEquals(127, alpha(image, 92, 50));
		assertEquals(127, alpha(image, 90, 46));
	}

	@Test
	public void aRouteCrossingItselfIsNotPaintedTwice()
	{
		BufferedImage image = draw(line -> addRoute(line, NO_RIPPLE, LIVE, false, false, 20, 50, 120, 50, 120, 100, 70, 100, 70, 20));
		assertEquals(127, maxAlpha(image));
		assertEquals(127, alpha(image, 70, 50));
	}

	@Test
	public void aColourChangeMeetsOnTheTileWithoutOverlapping()
	{
		BufferedImage image = draw(line ->
		{
			addRoute(line, NO_RIPPLE, DONE, false, false, 20, 50, 60, 50, 100, 50);
			addRoute(line, NO_RIPPLE + 2, LIVE, false, false, 100, 50, 140, 50, 180, 50);
		});
		assertEquals(127, maxAlpha(image));
		// Reading a translucent pixel back can round its colour by one.
		assertEquals(DONE.getRed(), new Color(image.getRGB(97, 50), true).getRed(), 1);
		assertEquals(LIVE.getRed(), new Color(image.getRGB(103, 50), true).getRed(), 1);
		for (int x = 25; x <= 175; x++)
		{
			assertEquals("x=" + x, 127, alpha(image, x, 50), 2);
		}
	}

	@Test
	public void aGapInTheRouteStaysOpen()
	{
		BufferedImage image = draw(line ->
		{
			addRoute(line, NO_RIPPLE, LIVE, false, false, 20, 50, 60, 50);
			addRoute(line, NO_RIPPLE + 2, LIVE, false, false, 120, 50, 160, 50);
		});
		assertEquals(127, alpha(image, 40, 50));
		assertEquals(0, alpha(image, 90, 50));
		assertEquals(127, alpha(image, 140, 50));
	}

	@Test
	public void ripplesFadeOutFromTheirCentre()
	{
		// Steps 50 to 70, ten pixels each: the ripple centred on step 60 is at x=120 and reaches 40 pixels.
		int[] route = new int[42];
		for (int i = 0; i <= 20; i++)
		{
			route[i * 2] = 20 + i * 10;
			route[i * 2 + 1] = 50;
		}
		BufferedImage image = draw(line -> addRoute(line, 51, LIVE, false, true, route));
		assertEquals(127, alpha(image, 60, 50));
		assertEquals(127, alpha(image, 180, 50));
		assertTrue(alpha(image, 85, 50) > 127);
		assertTrue(alpha(image, 105, 50) > alpha(image, 85, 50));
		assertTrue(alpha(image, 120, 50) > alpha(image, 105, 50));
		assertEquals(alpha(image, 105, 50), alpha(image, 135, 50));
	}

	/** Adds a run of edges through the given x, y pairs, the first one arriving at the given step. */
	private static void addRoute(RouteLine line, int step, Color color, boolean arrowHeads, boolean glow, int... xy)
	{
		for (int i = 2; i < xy.length; i += 2)
		{
			line.add(step++, new Point2D.Double(xy[i - 2], xy[i - 1]), new Point2D.Double(xy[i], xy[i + 1]), color, arrowHeads, glow);
		}
	}

	private static BufferedImage draw(Consumer<RouteLine> route)
	{
		BufferedImage image = new BufferedImage(240, 150, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = image.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		RouteLine line = new RouteLine(graphics, 0);
		route.accept(line);
		line.flush();
		graphics.dispose();
		return image;
	}

	private static int alpha(BufferedImage image, int x, int y)
	{
		return image.getRGB(x, y) >>> 24;
	}

	private static int maxAlpha(BufferedImage image)
	{
		int max = 0;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				max = Math.max(max, alpha(image, x, y));
			}
		}
		return max;
	}
}

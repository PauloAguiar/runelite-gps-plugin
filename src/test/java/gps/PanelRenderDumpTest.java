package gps;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.Test;
import org.mockito.Mockito;

/**
 * Scratch harness: renders the side panel headlessly to a PNG so layout changes (label wrapping,
 * new sections, the warning toggle row) can be inspected without a client. Not a regression test.
 */
public class PanelRenderDumpTest
{
	@Test
	public void dump() throws Exception
	{
		if (System.getenv("GPS_PANEL_DUMP") == null)
		{
			return;
		}
		boolean visited = Boolean.parseBoolean(System.getenv("GPS_PANEL_BALLOON_VISITED"));
		ShortestPathConfig config = new ShortestPathConfig() {
			@Override public boolean hideWarningBanners()
			{
				return Boolean.parseBoolean(System.getenv("GPS_PANEL_HIDDEN"));
			}
		};
		ShortestPathPlugin plugin = Mockito.mock(ShortestPathPlugin.class);
		Mockito.when(plugin.getGpsConfig()).thenReturn(config);
		Mockito.when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
		Mockito.when(plugin.isSpiritTreeSynced()).thenReturn(true);
		Mockito.when(plugin.configItem(Mockito.anyString())).thenAnswer(call -> TestConfigKeys.item(call.getArgument(0)));
		Mockito.when(plugin.visitedBalloonStation()).thenReturn(visited);
		Mockito.when(plugin.getBalloonStoredCounts()).thenReturn(visited ? new int[5] : new int[]{-1, -1, -1, -1, -1});
		Mockito.when(plugin.balloonWarning()).thenReturn(visited ? "no logs" : null);

		BufferedImage image = new BufferedImage(242, 760, BufferedImage.TYPE_INT_RGB);
		SwingUtilities.invokeAndWait(() ->
		{
			ShortestPathPanel panel = new ShortestPathPanel(plugin);
			panel.displayRoutes(List.of(), List.of(), Map.of(), Set.of(), false, false);
			panel.setSize(image.getWidth(), image.getHeight());
			layoutTree(panel);
			Graphics2D graphics = image.createGraphics();
			panel.paint(graphics);
			graphics.dispose();
		});
		ImageIO.write(image, "png", new File(System.getenv("GPS_PANEL_DUMP")));
	}

	private static void layoutTree(java.awt.Component c)
	{
		c.doLayout();
		if (c instanceof java.awt.Container)
		{
			for (java.awt.Component child : ((java.awt.Container) c).getComponents())
			{
				layoutTree(child);
			}
		}
	}
}

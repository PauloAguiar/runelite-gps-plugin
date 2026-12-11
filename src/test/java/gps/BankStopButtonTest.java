package gps;

import java.awt.Color;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;

/**
 * The panel's Bank quick button says when a click adds a stop (a player suggestion): with a route
 * under way, the route resumes after the bank, so the icon carries a "+" badge and the tooltip
 * says so; otherwise it reads as before.
 */
public class BankStopButtonTest
{
	@Test
	public void bankShortcutAndRoundTripMenuInvokeTheirOwnActions() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			DestinationSearchView view = new DestinationSearchView(plugin);
			Container row = (Container) view.getComponent(view.getComponentCount() - 1);
			assertEquals(2, row.getComponentCount());
			JButton findNearest = (JButton) row.getComponent(0);
			assertEquals("Find nearest…", findNearest.getText());
			JButton direct = (JButton) row.getComponent(1);
			assertEquals("Nearest bank", direct.getToolTipText());
			direct.doClick(0);
			verify(plugin).goToNearest(Destinations.parseNearest("bank"));

			JPopupMenu menu = findNearest.getComponentPopupMenu();
			assertEquals(Destinations.NEAREST_OPTIONS.size(), menu.getComponentCount());
			JMenuItem loop = Arrays.stream(menu.getComponents()).map(JMenuItem.class::cast)
				.filter(i -> "Bank and return here".equals(i.getText())).findFirst().orElseThrow(AssertionError::new);
			loop.doClick(0);
			verify(plugin).goToNearest(Destinations.parseNearest("nearest bank (and back)"));
		});
	}

	@Test
	public void theTooltipSaysWhenAClickAddsAStop()
	{
		assertEquals("Nearest bank", DestinationSearchView.bankButtonTooltip(false));
		String stop = DestinationSearchView.bankButtonTooltip(true);
		assertTrue(stop, stop.contains("Add a stop") && stop.contains("resumes after the bank"));
	}

	@Test
	public void theIconCarriesAPlusBadgeWhenAClickAddsAStop()
	{
		ImageIcon plain = RouteIcons.bankButtonIcon(false);
		ImageIcon stop = RouteIcons.bankButtonIcon(true);
		assertSame("without a stop the button keeps its icon", RouteIcons.destinationIcon("bank"), plain);
		assertNotSame(plain, stop);
		assertEquals(plain.getIconWidth(), stop.getIconWidth());
		assertEquals(plain.getIconHeight(), stop.getIconHeight());
		// The badge sits in the top-right corner: green there, off the plus's arms.
		Color badge = new Color(((BufferedImage) stop.getImage()).getRGB(10, 2), true);
		assertTrue("badge pixel " + badge, badge.getAlpha() > 200
			&& badge.getGreen() > badge.getRed() && badge.getGreen() > badge.getBlue());
	}
}

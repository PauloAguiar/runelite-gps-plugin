package gps;

import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import javax.swing.text.Document;
import javax.swing.text.View;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.ui.FontManager;
import org.junit.Test;

import static gps.transport.TransportType.TELEPORTATION_ITEM;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class RouteBankTooltipTest
{
	@Test
	public void bothBankMarkersRenderTheResolvedSuppliesAndBankStatus() throws Exception
	{
		var plugin = mock(ShortestPathPlugin.class);
		var clientThread = mock(ClientThread.class);
		var client = mock(Client.class);
		var item = mock(ItemComposition.class);
		when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
		when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
		when(plugin.routeReachesTarget(any())).thenReturn(true);
		when(plugin.getClient()).thenReturn(client);
		when(plugin.getClientThread()).thenReturn(clientThread);
		when(client.getItemDefinition(8007)).thenReturn(item);
		when(item.getName()).thenReturn("Varrock teleport");
		doAnswer(call -> { ((Runnable) call.getArgument(0)).run(); return null; })
			.when(clientThread).invokeLater(any(Runnable.class));

		var tablet = new TeleportMethod(TELEPORTATION_ITEM, "Varrock tablet", 123);
		var trip = new RouteOption(List.of(), List.of(tablet), List.of(), List.of(), 28, 28, true, Set.of(tablet), List.of(0), 0);
		trip.setRoundTripPickups(Map.of(8007, 1));
		trip.markUsableNow();
		Font font;
		try (var resource = FontManager.class.getResourceAsStream("runescape.ttf"))
		{
			font = Font.createFont(Font.TRUETYPE_FONT, resource).deriveFont(16f);
		}
		for (boolean packed : new boolean[]{false, true})
		{
			if (packed)
			{
				trip.markOncePacked();
				when(plugin.isGearPlanningOpen()).thenReturn(true);
				when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			}
			when(plugin.isBankRestored()).thenReturn(!packed);
			when(plugin.needsBankSync()).thenReturn(packed);
			List<JLabel> markers = new ArrayList<>();
			SwingUtilities.invokeAndWait(() -> {
				var view = new RouteListView(plugin, (c, m) -> { });
				view.show(List.of(trip), trip, false, true, Map.of());
				String time = "9s" + (packed ? " if packed" : " with bank stop");
				assertTrue("The time states which trip it covers", hasLabel(view, time));
				findMarkers(view, markers);
			});
			// The client callback queues the resolved item names for the next pass on the EDT.
			SwingUtilities.invokeAndWait(() -> {
				assertEquals("The header and method row both show the withdrawal", 2, markers.size());
				for (JLabel marker : markers)
				{
					var tip = marker.createToolTip();
					tip.setFont(font);
					tip.setTipText(marker.getToolTipText());
					Document doc = ((View) tip.getClientProperty(BasicHTML.propertyKey)).getDocument();
					String rendered;
					try
					{
						rendered = doc.getText(0, doc.getLength());
					}
					catch (javax.swing.text.BadLocationException e)
					{
						throw new AssertionError(e);
					}
					String status = PanelWidgets.sidebarText(!packed ? "savedItems" : "partialItems");
					assertTrue(rendered.contains(packed ? "Supplies to bring:" : "Withdraws at a bank:"));
					assertTrue(rendered.contains("Varrock teleport"));
					assertTrue(rendered.contains(status));
					assertEquals("All text must have glyphs in the bundled tooltip face", -1, font.canDisplayUpTo(rendered));
					assertTrue("The status wraps inside the tooltip", tip.getPreferredSize().width < tip.getFontMetrics(font).stringWidth(status));
				}
			});
		}
	}

	private static boolean hasLabel(Container root, String text)
	{
		for (Component child : root.getComponents())
		{
			if (!child.isVisible()) continue;
			if (child instanceof JLabel && text.equals(((JLabel) child).getText())) return true;
			if (child instanceof Container && hasLabel((Container) child, text)) return true;
		}
		return false;
	}

	private static void findMarkers(Container root, List<JLabel> markers)
	{
		for (Component child : root.getComponents())
		{
			if (child instanceof JLabel && ((JLabel) child).getIcon() == RouteIcons.Glyph.IN_BANK.icon)
				markers.add((JLabel) child);
			if (child instanceof Container) findMarkers((Container) child, markers);
		}
	}
}

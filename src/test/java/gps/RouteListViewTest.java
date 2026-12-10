package gps;

import java.awt.Component;
import java.awt.Container;
import gps.pathfinder.PathStep;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;
import static gps.transport.TransportType.*;
import static org.mockito.Mockito.*;

/**
 * Panel series P4: the route list's text rules, out of the panel class. A duration reads as
 * seconds under a minute and minutes plus seconds above; the busy note switches to "longer
 * routes" once the found routes span more than three times the cheapest (so the good ones are
 * in); an empty list is never in that state.
 */
public class RouteListViewTest
{
	private static RouteOption costing(int cost)
	{
		return new RouteOption(List.of(), List.of(), List.of(), List.of(), cost, cost, true, Set.of(), List.of(), 0);
	}

	@Test
	public void durationsReadAsSecondsThenMinutes()
	{
		assertEquals("0s", RouteDirections.formatDuration(0));
		assertEquals("59s", RouteDirections.formatDuration(59));
		assertEquals("1m 0s", RouteDirections.formatDuration(60));
		assertEquals("2m 5s", RouteDirections.formatDuration(125));
	}

	@Test
	public void onlyThePreparedEstimateSaysOncePackedEvenWhenItIsSelected() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			RouteOption actual = costing(16);
			actual.markUsableNow();
			RouteOption prepared = costing(10);
			prepared.markOncePacked();
			RouteListView view = new RouteListView(plugin, (parent, method) -> { });
			view.show(List.of(actual, prepared), prepared, false, true, Map.of());
			List<String> labels = new ArrayList<>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Usable now"));
			assertTrue(labels.contains("5s"));
			assertTrue(labels.contains("3s once packed"));
			assertFalse(labels.contains("3s"));
		});
	}

	@Test
	public void groupedChoicesKeepTheirOwnMapAndPriorityActionsAcrossRefresh() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			int landing = WorldPointUtil.packWorldPoint(3165, 3479, 0);
			when(plugin.getPathTargets()).thenReturn(Set.of(landing + 8));
			var path = List.of(new PathStep(PlayerOwnedHouse.LANDING, false, 0), new PathStep(landing, false, 8));
			var spell = new TeleportMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE", landing);
			var tablet = new TeleportMethod(TELEPORTATION_ITEM, "Varrock tablet: GE", landing);
			var cast = new RouteOption(path, List.of(spell), List.of(1), List.of(4), 16, 16, true, Set.of(), List.of(0), 8);
			var tab = new RouteOption(path, List.of(tablet), List.of(1), List.of(4), 16, 16, true, Set.of(), List.of(0), 8);
			cast.markOncePacked();
			tab.markOncePacked();
			var selectedMethods = new ArrayList<TeleportMethod>();
			var view = new RouteListView(plugin, (parent, method) -> selectedMethods.add(method));
			List<RouteOption> routes = List.of(costing(10), cast, costing(22), tab);
			var banked = Map.of(spell, MethodAvailability.IN_BANK, tablet, MethodAvailability.IN_BANK);
			view.show(routes, routes.get(0), false, true, banked);
			List<String> labels = new ArrayList<>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Routes (3)"));
			assertTrue(labels.contains("3"));
			assertFalse(labels.contains("4"));
			assertEquals(1, Collections.frequency(labels, "5s once packed"));
			assertNull(visibleButton(view, "Cast spell"));
			visibleButton(view, PanelWidgets.sidebarText("spellOrTablet", "Varrock teleport to GE")).doClick(0);
			verify(plugin, never()).selectRoute(anyInt());
			visibleButton(view, "Cast spell").doClick(0);
			visibleButton(view, "Use tablet").doClick(0);
			verify(plugin).selectRoute(1);
			verify(plugin).selectRoute(3);
			view.show(routes, tab, false, true, banked);
			JButton useTablet = visibleButton(view, "Use tablet");
			assertSame(RouteIcons.Glyph.SHOW_ACTIVE.icon, useTablet.getIcon());
			clickPriority(useTablet.getParent());
			clickPriority(visibleButton(view, "Cast spell").getParent());
			assertEquals(List.of(tablet, spell), selectedMethods);
			verify(plugin, times(2)).selectRoute(anyInt());
			view.show(List.of(), null, false, false, Map.of());
			view.show(routes, null, false, true, banked);
			assertNull(visibleButton(view, "Use tablet"));
		});
	}

	private static JButton visibleButton(Container root, String title)
	{
		for (Component child : root.getComponents()) {
			if (!child.isVisible()) continue;
			if (child instanceof JButton && title.equals(((JButton) child).getText())) return (JButton) child;
			if (child instanceof Container) {
				JButton found = visibleButton((Container) child, title);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static void clickPriority(Container root)
	{
		for (Component child : root.getComponents()) {
			if (child instanceof IconActionLabel) {
				child.dispatchEvent(new MouseEvent(child, MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1));
			}
			else if (child instanceof Container) clickPriority((Container) child);
		}
	}

	@Test
	public void prospectiveHostIsConditionalEvenWhenItIsFirstOrALaterAlternative() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			var entry = new TeleportMethod(gps.transport.TransportType.TELEPORTATION_PORTAL, HostedHouse.ENTER, HostedHouse.LANDING);
			var house = new RouteOption(List.of(), List.of(entry), List.of(), List.of(), 10, 10, true, Set.of(), List.of(0), 0);
			assertTrue(house.needsHost());
			var direct = costing(20);
			direct.markUsableNow();
			assertSame(direct, RouteOption.fastestUsable(List.of(house, direct), r -> true));
			for (List<RouteOption> routes : List.of(List.of(house, direct), List.of(direct, house))) {
				var view = new RouteListView(plugin, (parent, method) -> { });
				view.show(routes, house, false, true, Map.of());
				List<String> labels = new ArrayList<>();
				collectLabels(view, labels);
				assertTrue(labels.contains("Needs host"));
				assertEquals(routes.get(0) == direct, labels.contains("Usable now"));
			}
		});
	}

	private static void collectLabels(Container container, List<String> labels)
	{
		for (Component child : container.getComponents())
		{
			if (child instanceof JLabel) labels.add(((JLabel) child).getText());
			if (child instanceof Container) collectLabels((Container) child, labels);
		}
	}

	@Test
	public void theBusyNoteSaysLongerRoutesOnceTheSpreadPassesTheMultiple()
	{
		assertFalse(RouteListView.searchingLongerRoutes(List.of()));
		assertFalse(RouteListView.searchingLongerRoutes(List.of(costing(100))));
		assertFalse("three times exactly is not past the multiple",
			RouteListView.searchingLongerRoutes(List.of(costing(100), costing(300))));
		assertTrue(RouteListView.searchingLongerRoutes(List.of(costing(100), costing(200), costing(301))));
	}
}

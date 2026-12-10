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
import javax.swing.JCheckBox;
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
	public void readyAndPackedEstimatesAreSeparateAndBankingRequiresAnExplicitClick() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			RouteOption actual = costing(16);
			actual.markUsableNow();
			RouteOption prepared = costing(10);
			prepared.markOncePacked();
			RouteListView view = new RouteListView(plugin, (parent, method) -> { });
			view.show(List.of(actual, prepared), prepared, false, true, Map.of());
			List<String> labels = new ArrayList<>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Fastest from here"));
			assertTrue(visibleButton(view, PanelWidgets.sidebarText("gearTitle")) != null);
			assertTrue(labels.contains("5s"));
			assertTrue(labels.contains("3s if packed"));
			assertFalse(labels.contains("3s"));
			when(plugin.needsBankSync()).thenReturn(true);
			view.show(List.of(actual, prepared), actual, false, true, Map.of());
			assertTrue(visibleButton(view, "Bank for this route").getToolTipText().contains("partially"));
			when(plugin.needsBankSync()).thenReturn(false);
			when(plugin.isBankRestored()).thenReturn(true);
			view.show(List.of(actual, prepared), actual, false, true, Map.of());
			JButton bank = visibleButton(view, "Bank for this route");
			assertTrue(bank.getToolTipText().contains("saved bank"));
			assertEquals("pressed", bank.getInputMap().get(javax.swing.KeyStroke.getKeyStroke("ENTER")));
			bank.doClick(0);
			verify(plugin).selectRoute(prepared, Set.of());
		});
	}

	@Test
	public void planningControlsWorkWithoutAnyRoutesAndLeaveNavigationAlone() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(List.of(), null, false, true, Map.of());
			String title = PanelWidgets.sidebarText("gearTitle");
			assertNull(visibleCheck(view));
			visibleButton(view, title).doClick(0);
			verify(plugin).setGearPlanningOpen(true);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			view.show(List.of(), null, false, true, Map.of());
			JCheckBox missing = visibleCheck(view);
			assertEquals("Include items and unlocks I'm missing", missing.getAccessibleContext().getAccessibleName());
			assertFalse(missing.isSelected());
			for (int width : new int[]{192, 225, 242})
			{
				view.setSize(width, 250);
				layoutTree(view);
				assertTrue(missing.getWidth() >= missing.getPreferredSize().width);
				assertTrue(missing.getHeight() >= missing.getPreferredSize().height);
			}
			missing.doClick(0);
			verify(plugin).setMissingGearIncluded(true);
			visibleButton(view, title).doClick(0);
			verify(plugin).setGearPlanningOpen(false);
			verify(plugin, never()).selectRoute(any(), anySet());
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			view.show(List.of(), null, false, true, Map.of());
			assertNull(visibleButton(view, title));
		});
	}

	@Test
	public void missingUnlocksAreOptInAndComeAfterOwnedGearEvenIfFaster() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.ALL_EVERYTHING);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var prepared = costing(70);
			prepared.markOncePacked();
			var jewelleryBox = costing(80);
			jewelleryBox.markUsableNow();
			var missing = costing(13);
			var view = new RouteListView(plugin, (parent, method) -> { });
			List<RouteOption> routes = List.of(jewelleryBox, missing, prepared);
			view.show(routes, jewelleryBox, false, true, Map.of());
			var labels = new ArrayList<String>();
			collectLabels(view, labels);
			assertTrue(labels.contains("24s"));
			assertTrue(labels.contains("21s if packed"));
			assertFalse(labels.contains("4s"));
			when(plugin.isMissingGearIncluded()).thenReturn(true);
			view.show(routes, jewelleryBox, false, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.indexOf("4s") > labels.indexOf("21s if packed"));
			assertTrue(labels.contains(PanelWidgets.sidebarText("gearUnavailable")));
		});
	}

	private static JCheckBox visibleCheck(Container parent)
	{
		for (Component c : parent.getComponents())
		{
			if (!c.isVisible()) continue;
			if (c instanceof JCheckBox) return (JCheckBox) c;
			if (c instanceof Container)
			{
				var found = visibleCheck((Container) c);
				if (found != null) return found;
			}
		}
		return null;
	}

	@Test
	public void groupedChoicesKeepTheirOwnMapAndPriorityActionsAcrossRefresh() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			int landing = WorldPointUtil.packWorldPoint(3165, 3479, 0);
			when(plugin.getPathTargets()).thenReturn(Set.of(landing + 8));
			var path = List.of(new PathStep(PlayerOwnedHouse.LANDING, false, 0), new PathStep(landing, false, 8));
			var spell = new TeleportMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE", landing);
			var tablet = new TeleportMethod(TELEPORTATION_ITEM, "Varrock tablet: GE", landing);
			var cast = new RouteOption(path, List.of(spell), List.of(1), List.of(4), 16, 16, true, Set.of(), List.of(0), 8);
			var tab = new RouteOption(path, List.of(tablet), List.of(1), List.of(4), 16, 16, true, Set.of(), List.of(0), 8);
			cast.markUsableNow();
			tab.markUsableNow();
			var selectedMethods = new ArrayList<TeleportMethod>();
			var view = new RouteListView(plugin, (parent, method) -> selectedMethods.add(method));
			List<RouteOption> routes = List.of(costing(10), cast, costing(22), tab);
			var banked = Map.of(spell, MethodAvailability.IN_BANK, tablet, MethodAvailability.IN_BANK);
			view.show(routes, routes.get(0), false, true, banked);
			List<String> labels = new ArrayList<>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Routes (3)"));
			assertEquals(1, Collections.frequency(labels, "5s"));
			assertNull(visibleButton(view, "Cast spell"));
			visibleButton(view, PanelWidgets.sidebarText("spellOrTablet", "Varrock teleport to GE")).doClick(0);
			verify(plugin, never()).selectRoute(any(), anySet());
			visibleButton(view, "Cast spell").doClick(0);
			visibleButton(view, "Use tablet").doClick(0);
			verify(plugin).selectRoute(cast, Set.of(landing + 8));
			verify(plugin).selectRoute(tab, Set.of(landing + 8));
			view.show(routes, tab, false, true, banked);
			JButton useTablet = visibleButton(view, "Use tablet");
			assertSame(RouteIcons.Glyph.SHOW_ACTIVE.icon, useTablet.getIcon());
			clickPriority(useTablet.getParent());
			clickPriority(visibleButton(view, "Cast spell").getParent());
			assertEquals(List.of(tablet, spell), selectedMethods);
			verify(plugin, times(2)).selectRoute(any(), anySet());
			view.show(List.of(), null, false, false, Map.of());
			view.show(routes, null, false, true, banked);
			assertNull(visibleButton(view, "Use tablet"));
		});
	}

	@Test
	public void slowerRecommendationAndPartialPathHaveAccurateHeadings() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			var primary = costing(35);
			var alternate = costing(12);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(List.of(primary, alternate), primary, false, true, Map.of());
			var labels = new ArrayList<String>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Recommended"));
			when(plugin.routeReachesTarget(any())).thenReturn(false);
			view.show(List.of(primary, alternate), primary, false, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.contains("Closest point found"));
			assertFalse(labels.contains("Fastest from here"));
		});
	}

	@Test
	public void packedTeleportTitleLinesUpWithTheWalkingRowInANarrowSidebar() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			int ge = WorldPointUtil.packWorldPoint(3165, 3479, 0);
			var path = List.of(new PathStep(PlayerOwnedHouse.LANDING, false, 0), new PathStep(ge, false, 8));
			var ready = costing(22);
			ready.markUsableNow();
			var routes = new ArrayList<>(List.of(ready));
			for (var method : List.of(new TeleportMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE", ge),
				new TeleportMethod(TELEPORTATION_ITEM, "Varrock tablet: GE", ge))) {
				var packed = new RouteOption(path, List.of(method), List.of(1), List.of(4), 16, 16, true, Set.of(), List.of(0), 8);
				packed.markOncePacked();
				routes.add(packed);
			}
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(routes, ready, false, true, Map.of());
			var group = visibleButton(view, PanelWidgets.sidebarText("spellOrTablet", "Varrock teleport to GE"));
			for (int width : new int[]{225, 242}) {
				view.setSize(width, 260);
				for (int click = 0; click < 2; click++) {
					layoutTree(view);
					var rows = group.getParent();
					assertEquals("Teleport disclosure starts at the card's content inset", rows.getInsets().left, group.getX());
					assertTrue("The whole two-line label fits",
						group.getWidth() >= group.getPreferredSize().width && group.getHeight() >= group.getPreferredSize().height);
					Integer readyClock = clockX(view, view, "7s");
					assertTrue("Ready route clock is visible", readyClock != null);
					assertEquals("The clocks share a column", readyClock, clockX(view, view, "5s if packed"));
					assertEquals(click == 1, visibleButton(view, "Bank for spell") != null);
					group.doClick(0);
				}
			}
		});
	}

	private static void layoutTree(Container parent)
	{
		parent.doLayout();
		for (Component child : parent.getComponents())
			if (child instanceof Container && child.isVisible()) layoutTree((Container) child);
	}

	private static Integer clockX(Container root, Container parent, String text)
	{
		for (Component child : parent.getComponents()) {
			if (!child.isVisible()) continue;
			if (child instanceof JLabel && text.equals(((JLabel) child).getText())) {
				JLabel clock = (JLabel) child;
				return SwingUtilities.convertPoint(clock, clock.getInsets().left, 0, root).x;
			}
			if (child instanceof Container) {
				Integer x = clockX(root, (Container) child, text);
				if (x != null) return x;
			}
		}
		return null;
	}

	@Test
	public void usableAlternativesExpandInTimeOrderAboveTheGearSection() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var primary = costing(10);
			var slower = costing(100);
			var quicker = costing(70);
			for (var route : List.of(primary, slower, quicker)) route.markUsableNow();
			var packed = costing(5);
			packed.markOncePacked();
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(List.of(primary, packed, slower, quicker), primary, false, true, Map.of());
			var labels = new ArrayList<String>();
			collectLabels(view, labels);
			assertTrue(visibleButton(view, PanelWidgets.sidebarText("gearTitle")) != null);
			assertFalse(labels.contains("21s"));
			assertFalse(labels.contains("30s"));
			visibleButton(view, "Other routes from here (2)").doClick(0);
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.contains("21s"));
			assertTrue(labels.indexOf("30s") > labels.indexOf("21s"));
			assertTrue("Usable alternatives precede packing estimates", labels.indexOf("2s if packed") > labels.indexOf("30s"));
		});
	}

	@Test
	public void keyboardCanOpenMethodPriorityWithEnterOrSpace()
	{
		java.util.concurrent.atomic.AtomicInteger clicks = new java.util.concurrent.atomic.AtomicInteger();
		var action = new IconActionLabel(null, null, "Priority", () -> clicks.incrementAndGet());
		assertTrue(action.isFocusable());
		assertEquals("Priority", action.getAccessibleContext().getAccessibleName());
		for (int key : new int[]{java.awt.event.KeyEvent.VK_ENTER, java.awt.event.KeyEvent.VK_SPACE})
		{
			Object binding = action.getInputMap().get(javax.swing.KeyStroke.getKeyStroke(key, 0));
			action.getActionMap().get(binding).actionPerformed(new java.awt.event.ActionEvent(action, 0, ""));
		}
		assertEquals(2, clicks.get());
	}

	@Test
	public void priorityStaysBrightWhenThePointerMovesFromTheIconToTheRestOfItsRow()
	{
		var base = RouteIcons.Glyph.PRIORITY_NEUTRAL.icon;
		var hover = RouteIcons.Glyph.PRIORITY_NEUTRAL_HOVER.icon;
		var icon = new IconActionLabel(base, hover, "Priority", () -> { });
		var row = new javax.swing.JPanel(null);
		row.setSize(100, 18);
		row.add(icon);
		icon.setBounds(75, 0, 18, 18);
		icon.highlightWithin(row);
		icon.dispatchEvent(new MouseEvent(icon, MouseEvent.MOUSE_ENTERED, 0, 0, 2, 2, 0, false));
		assertSame(hover, icon.getIcon());
		icon.dispatchEvent(new MouseEvent(icon, MouseEvent.MOUSE_EXITED, 0, 0, -5, 2, 0, false));
		assertSame(hover, icon.getIcon());
		row.dispatchEvent(new MouseEvent(row, MouseEvent.MOUSE_EXITED, 0, 0, -1, 2, 0, false));
		assertSame(base, icon.getIcon());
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
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			var entry = new TeleportMethod(gps.transport.TransportType.TELEPORTATION_PORTAL, HostedHouse.ENTER, HostedHouse.LANDING);
			var house = new RouteOption(List.of(), List.of(entry), List.of(), List.of(), 10, 10, true, Set.of(), List.of(0), 0);
			assertTrue(house.needsHost());
			var direct = costing(20);
			direct.markUsableNow();
			assertSame(direct, TestRoutePages.fastestUsable(List.of(house, direct), r -> true));
			for (List<RouteOption> routes : List.of(List.of(house, direct), List.of(direct, house))) {
				var view = new RouteListView(plugin, (parent, method) -> { });
				view.show(routes, house, false, true, Map.of());
				List<String> labels = new ArrayList<>();
				collectLabels(view, labels);
				assertTrue(labels.contains("Fastest from here"));
				assertFalse(labels.contains("Needs host"));
				visibleButton(view, "Needs a host (1)").doClick(0);
				labels.clear();
				collectLabels(view, labels);
				assertTrue(labels.contains("Needs host"));
			}
		});
	}

	private static void collectLabels(Container container, List<String> labels)
	{
		for (Component child : container.getComponents())
		{
			if (!child.isVisible()) continue;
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

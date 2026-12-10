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
			assertTrue(labels.contains("From here"));
			assertTrue(labels.contains("Fastest"));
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
			var list = missing.getParent();
			assertSame("The checkbox follows the empty results hint", missing, list.getComponent(list.getComponentCount() - 1));
			var labels = new ArrayList<String>();
			collectLabels(list, labels);
			assertTrue(labels.stream().anyMatch(label -> label.contains(PanelWidgets.sidebarText("gearNone"))));
			for (int width : new int[]{192, 225, 242})
			{
				view.setSize(width, 250);
				layoutTree(view);
				assertTrue(missing.getWidth() >= missing.getPreferredSize().width);
				assertTrue(missing.getHeight() >= missing.getPreferredSize().height);
			}
			missing.doClick(0);
			verify(plugin).setMissingGearIncluded(true);
			view.show(List.of(), null, true, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.stream().anyMatch(label -> label.contains(PanelWidgets.sidebarText("gearSearching"))));
			assertTrue(visibleCheck(view).isEnabled());
			visibleButton(view, title).doClick(0);
			verify(plugin).setGearPlanningOpen(false);
			verify(plugin, never()).selectRoute(any(), anySet());
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			view.show(List.of(), null, false, true, Map.of());
			assertNull(visibleButton(view, title));
		});
	}

	@Test
	public void missingRoutesFoldIndependentlyOfOwnedRoutesAndRememberTheirStateDuringRefresh() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.ALL_EVERYTHING);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var prepared = costing(70);
			var secondPacked = costing(90);
			var thirdPacked = costing(110);
			prepared.markOncePacked();
			secondPacked.markOncePacked();
			thirdPacked.markOncePacked();
			var jewelleryBox = costing(80);
			jewelleryBox.markUsableNow();
			var missing = costing(13);
			var view = new RouteListView(plugin, (parent, method) -> { });
			List<RouteOption> routes = List.of(jewelleryBox, missing, prepared, secondPacked, thirdPacked);
			view.show(routes, jewelleryBox, false, true, Map.of());
			var labels = new ArrayList<String>();
			collectLabels(view, labels);
			assertTrue(labels.contains("24s"));
			assertTrue(labels.contains("21s if packed"));
			assertFalse(labels.contains("4s"));
			String title = "Missing items or unlocks";
			assertNull(visibleButton(view, title + " (1)"));
			when(plugin.isMissingGearIncluded()).thenReturn(true);
			view.show(routes, jewelleryBox, false, true, Map.of());
			var header = visibleButton(view, title + " (1)");
			assertTrue("Missing routes have their own disclosure", header != null);
			var overflow = visibleButton(view, "More packed routes (1)");
			overflow.doClick(0);
			var list = header.getParent();
			var checkbox = visibleCheck(list);
			int checkIndex = list.getComponentZOrder(checkbox);
			assertTrue("Packed overflow is above the checkbox", list.getComponentZOrder(overflow) < checkIndex);
			assertTrue("All owned cards precede the checkbox",
				clockX(view, (Container) list.getComponent(checkIndex - 1), "33s if packed") != null);
			assertSame("The checkbox is immediately above its disclosure", header, list.getComponent(checkIndex + 1));
			assertNull(clockX(view, view, "4s"));
			view.setSize(210, 150);
			layoutTree(view);
			assertTrue("The full heading fits beside the scrollbar", header.getWidth() >= header.getPreferredSize().width);
			header.doClick(0);
			var extra = costing(19);
			var refreshed = List.of(jewelleryBox, extra, missing, prepared);
			view.show(refreshed, jewelleryBox, false, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.indexOf("4s") > labels.indexOf("21s if packed"));
			assertTrue(labels.indexOf("6s") > labels.indexOf("4s"));
			visibleButton(view, title + " (2)").doClick(0);
			view.show(refreshed, jewelleryBox, false, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.containsAll(List.of("24s", "21s if packed")));
			assertFalse(labels.contains("4s"));
			assertFalse(labels.contains("6s"));
			assertTrue(visibleCheck(view).isSelected());
			verify(plugin, never()).selectRoute(any(), anySet());
			verify(plugin, never()).setMissingGearIncluded(anyBoolean());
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
			var winner = costing(5);
			var runnerUp = costing(8);
			winner.markUsableNow();
			runnerUp.markUsableNow();
			view.show(List.of(winner, runnerUp, cast, tab), tab, false, true, banked);
			assertNull(visibleButton(view, "Use tablet"));
			visibleButton(view, "More routes from here (1)").doClick(0);
			assertSame("The tablet keeps its pin in the correctly ranked group", RouteIcons.Glyph.SHOW_ACTIVE.icon,
				visibleButton(view, "Use tablet").getIcon());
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
			assertFalse(labels.contains("Fastest"));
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
					assertEquals(click == 1, visibleButton(view, "Spell") != null);
					group.doClick(0);
				}
			}
		});
	}

	@Test
	public void previewHighlightsTheWholeCardAndOnlyTheExplicitBankActionChangesDirections() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			when(plugin.getPathTargets()).thenReturn(Set.of(120));
			var ready = costing(22);
			ready.markUsableNow();
			var spell = packedMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE");
			var tablet = packedMethod(TELEPORTATION_ITEM, "Varrock tablet: GE");
			var solo = packedMethod(TELEPORTATION_ITEM, "Lassar tablet");
			var view = new RouteListView(plugin, (parent, method) -> { });
			var page = List.of(ready, spell, tablet, solo);
			String title = PanelWidgets.sidebarText("spellOrTablet", "Varrock teleport to GE");
			view.show(page, ready, false, true, Map.of());
			view.setSize(225, 175);
			var group = visibleButton(view, title);
			group.doClick(0);
			var member = visibleButton(view, "Tablet");
			assertTrue(member != null && member.isFocusable());
			member.doClick(0);
			verify(plugin, never()).selectRoute(any(), anySet());
			assertEquals(net.runelite.client.ui.ColorScheme.BRAND_ORANGE, member.getForeground());
			var bank = visibleButton(group.getParent(), "Bank for this route");
			assertTrue(bank != null && bank.isVisible());
			var card = (javax.swing.JPanel) group.getParent().getParent();
			layoutTree(view);
			var scroll = (javax.swing.JScrollPane) java.util.Arrays.stream(view.getComponents())
				.filter(javax.swing.JScrollPane.class::isInstance).findFirst().get();
			assertTrue("Content overflows and exercises the actual scrollbar", scroll.getVerticalScrollBar().isVisible());
			var viewport = scroll.getViewport();
			var bounds = SwingUtilities.convertRectangle(card.getParent(), card.getBounds(), viewport);
			assertEquals(0, bounds.x);
			assertTrue("The card's right border is visible", bounds.x + bounds.width <= viewport.getWidth());
			var image = new java.awt.image.BufferedImage(card.getWidth(), card.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
			var graphics = image.createGraphics();
			card.paint(graphics);
			graphics.dispose();
			for (int x : new int[]{0, card.getWidth() - 1})
				for (int y : new int[]{0, card.getHeight() - 1})
					assertEquals("Gold outline surrounds the whole card", net.runelite.client.ui.ColorScheme.BRAND_ORANGE.getRGB(), image.getRGB(x, y));
			for (var button : List.of(bank, member, group)) {
				assertTrue(button.getWidth() >= button.getPreferredSize().width);
				assertTrue(button.getHeight() >= button.getPreferredSize().height);
			}
			// A full physical click must run only the child's explicit action.
			clickMouse(bank);
			verify(plugin).selectRoute(tablet, Set.of(120));
			assertTrue(member.getParent().getParent().isVisible());
			// Click the solo card outside its bank button, then click the tablet row itself.
			var soloBank = java.util.Arrays.stream(((Container) card.getParent()).getComponents())
				.filter(c -> c instanceof Container && c != card)
				.map(c -> visibleButton((Container) c, "Bank for this route")).filter(java.util.Objects::nonNull).findFirst().get();
			var soloCard = soloBank.getParent().getParent();
			clickMouse(soloCard);
			verify(plugin, times(1)).selectRoute(any(), anySet());
			var soloLabels = new ArrayList<String>();
			collectLabels(soloCard, soloLabels);
			assertTrue(soloLabels.contains("Preview"));
			clickMouse(member.getParent());
			assertEquals(net.runelite.client.ui.ColorScheme.BRAND_ORANGE, member.getForeground());
			assertTrue(member.getParent().getParent().isVisible());
			verify(plugin, times(1)).selectRoute(any(), anySet());
			var freshTablet = packedMethod(TELEPORTATION_ITEM, "Varrock tablet: GE");
			view.show(List.of(ready, spell, freshTablet, solo), ready, false, true, Map.of());
			assertEquals(net.runelite.client.ui.ColorScheme.BRAND_ORANGE, visibleButton(view, "Tablet").getForeground());
			var labels = new ArrayList<String>();
			collectLabels(view, labels);
			assertTrue(labels.contains("Preview"));
			when(plugin.getPathTargets()).thenReturn(Set.of(125));
			view.show(page, ready, false, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertFalse(labels.contains("Preview"));
			assertNull(visibleButton(view, "Tablet"));
		});
	}

	private static void clickMouse(Component target)
	{
		for (int event : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED})
			target.dispatchEvent(new MouseEvent(target, event, 1, 0, 1, 1, 1, false, MouseEvent.BUTTON1));
	}

	@Test
	public void switchingBetweenPackedAndLiveCardsTransfersTheOutlineAndKeepsTheChosenJourney() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getClientThread()).thenReturn(mock(net.runelite.client.callback.ClientThread.class));
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var cast = teleportMethod(TELEPORTATION_SPELL, "Varrock Teleport: GE");
			var tab = teleportMethod(TELEPORTATION_ITEM, "Varrock tablet: GE");
			var box = costing(40);
			for (var usable : List.of(cast, tab, box)) usable.markUsableNow();
			var packed = packedMethod(TELEPORTATION_ITEM, "Lassar tablet");
			var page = List.of(cast, tab, box, packed);
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(page, box, false, true, Map.of());
			var list = visibleButton(view, PanelWidgets.sidebarText("gearTitle")).getParent();
			var boxCard = (javax.swing.JPanel) list.getComponent(3);
			var packedCard = (javax.swing.JPanel) visibleButton(view, "Bank for this route").getParent().getParent();
			clickMouse(packedCard);
			assertTrue(visiblePreview(packedCard));
			clickMouse(boxCard);
			assertFalse("Returning to the current directions dismisses the packed preview", visiblePreview(view));
			verify(plugin, never()).selectRoute(any(), anySet());
			var group = visibleButton(view, PanelWidgets.sidebarText("spellOrTablet", "Varrock teleport to GE"));
			clickMouse(packedCard);
			group.doClick(0);
			assertFalse(visiblePreview(view));
			clickMouse(packedCard);
			visibleButton(view, "Use tablet").doClick(0);
			verify(plugin).selectRoute(tab, Set.of());
			assertFalse(visiblePreview(view));
			view.show(page, tab, false, true, Map.of());
			var bank = visibleButton(view, "Bank for this route");
			clickMouse(bank.getParent().getParent());
			bank.doClick(0);
			verify(plugin).selectRoute(packed, Set.of());
			assertFalse(visiblePreview(view));
			clickMouse(bank.getParent().getParent());
			view.show(List.of(cast, tab, box), tab, false, true, Map.of());
			view.show(page, tab, false, true, Map.of());
			assertFalse("A removed preview must not reselect itself", visiblePreview(view));
		});
	}

	private static boolean visiblePreview(Container parent)
	{
		var labels = new ArrayList<String>();
		collectLabels(parent, labels);
		return labels.contains("Preview");
	}

	private static RouteOption packedMethod(gps.transport.TransportType type, String name)
	{
		var option = teleportMethod(type, name);
		option.markOncePacked();
		return option;
	}

	private static RouteOption teleportMethod(gps.transport.TransportType type, String name)
	{
		var method = new TeleportMethod(type, name, 100);
		var path = List.of(new PathStep(80, false, 0), new PathStep(100, false, 8));
		return new RouteOption(path, List.of(method), List.of(1), List.of(4), 16, 16, true, Set.of(), List.of(0), 8);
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
	public void twoReachableRoutesAndTwoOwnedEstimatesAreVisibleBeforeTheirOverflow() throws Exception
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
			var partial = costing(1);
			for (var route : List.of(primary, slower, quicker, partial)) route.markUsableNow();
			when(plugin.routeReachesTarget(partial)).thenReturn(false);
			var fastestPacked = costing(5);
			var nextPacked = costing(15);
			var lastPacked = costing(25);
			for (var route : List.of(fastestPacked, nextPacked, lastPacked)) route.markOncePacked();
			var page = List.of(primary, slower, partial, quicker, lastPacked, fastestPacked, nextPacked);
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(page, primary, false, true, Map.of());
			var labels = new ArrayList<String>();
			collectLabels(view, labels);
			assertTrue(labels.containsAll(List.of("From here", "Fastest", "3s", "21s", "2s if packed", "5s if packed")));
			assertFalse(labels.contains("30s"));
			assertFalse(labels.contains("1s"));
			assertFalse(labels.contains("8s if packed"));
			visibleButton(view, "More routes from here (2)").doClick(0);
			visibleButton(view, "More packed routes (1)").doClick(0);
			labels.clear();
			collectLabels(view, labels);
			assertTrue(labels.indexOf("30s") > labels.indexOf("21s"));
			assertTrue(labels.indexOf("1s") > labels.indexOf("30s"));
			assertTrue(labels.indexOf("2s if packed") > labels.indexOf("1s"));
			assertTrue(labels.indexOf("8s if packed") > labels.indexOf("5s if packed"));
			visibleButton(view, "More routes from here (2)").doClick(0);
			view.show(page, slower, false, true, Map.of());
			labels.clear();
			collectLabels(view, labels);
			assertFalse(labels.contains("30s"));
			assertTrue(labels.contains("21s"));
			view.show(List.of(primary, partial, fastestPacked), primary, false, true, Map.of());
			assertNull(visibleButton(view, "More packed routes (1)"));
			assertTrue(visibleButton(view, "More routes from here (1)") != null);
			verify(plugin, never()).selectRoute(any(), anySet());
		});
	}

	@Test
	public void selectingAVisibleOverflowRouteKeepsItsSlotScrollAndWholeCardHighlight() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			when(plugin.getPathTargets()).thenReturn(Set.of(120));
			var page = new ArrayList<RouteOption>();
			for (int i = 1; i <= 8; i++) page.add(costing(i * 10));
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(page, page.get(0), false, true, Map.of());
			view.setSize(225, 175);
			String header = "More routes from here (6)";
			visibleButton(view, header).doClick(0);
			layoutTree(view);
			var scroll = (javax.swing.JScrollPane) java.util.Arrays.stream(view.getComponents())
				.filter(javax.swing.JScrollPane.class::isInstance).findFirst().get();
			var viewport = scroll.getViewport();
			var card = overflowCard(view, header, 3);
			var before = SwingUtilities.convertRectangle(card.getParent(), card.getBounds(), viewport.getView());
			scroll.getVerticalScrollBar().setValue(before.y - 10);
			var scrollPosition = viewport.getViewPosition();
			assertTrue(scrollPosition.y > 0);
			clickMouse(card);
			verify(plugin).selectRoute(page.get(5), Set.of(120));
			// The controller reports the selection to the panel on the next update.
			view.show(page, page.get(5), false, true, Map.of());
			layoutTree(view);
			card = overflowCard(view, header, 3);
			var labels = new ArrayList<String>();
			collectLabels(card, labels);
			assertTrue("The sixth result is still fourth within the expanded list", labels.contains("18s"));
			assertEquals(before, SwingUtilities.convertRectangle(card.getParent(), card.getBounds(), viewport.getView()));
			assertEquals(scrollPosition, viewport.getViewPosition());
			var image = new java.awt.image.BufferedImage(card.getWidth(), card.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
			var graphics = image.createGraphics();
			card.paint(graphics);
			graphics.dispose();
			for (int x : new int[]{0, card.getWidth() - 1})
				for (int y : new int[]{0, card.getHeight() - 1})
					assertEquals(net.runelite.client.ui.ColorScheme.BRAND_ORANGE.getRGB(), image.getRGB(x, y));
		});
	}

	private static javax.swing.JPanel overflowCard(Container view, String title, int index)
	{
		var button = visibleButton(view, title);
		var list = button.getParent();
		var body = (Container) list.getComponent(list.getComponentZOrder(button) + 1);
		assertTrue(body.isVisible());
		return (javax.swing.JPanel) body.getComponent(2 * index);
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
				assertTrue(labels.contains("From here"));
			assertTrue(labels.contains("Fastest"));
				assertFalse(labels.contains("Needs host"));
				visibleButton(view, "Needs a host (1)").doClick(0);
				labels.clear();
				collectLabels(view, labels);
				assertTrue(labels.contains("Needs host"));
			}
		});
	}

	@Test
	public void missingAndHostCardsPreviewWithoutStartingTravelOrOfferingBankPickup() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.ALL_EVERYTHING);
			when(plugin.isGearPlanningOpen()).thenReturn(true);
			when(plugin.isMissingGearIncluded()).thenReturn(true);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var first = costing(10);
			var second = costing(20);
			var third = costing(30);
			for (var route : List.of(first, second, third)) route.markUsableNow();
			var missing = teleportMethod(TELEPORTATION_ITEM, "Max cape");
			var host = new RouteOption(List.of(), List.of(HostedHouse.BOARD_ENTRY), List.of(), List.of(),
				10, 10, true, Set.of(), List.of(0), 0);
			var page = List.of(first, second, third, missing, host);
			var view = new RouteListView(plugin, (parent, method) -> { });
			view.show(page, first, false, true, Map.of());
			view.setSize(225, 400);
			String liveHeader = "More routes from here (1)";
			visibleButton(view, liveHeader).doClick(0);
			for (String header : List.of("Missing items or unlocks (1)", "Needs a host (1)")) {
				visibleButton(view, header).doClick(0);
				layoutTree(view);
				var card = overflowCard(view, header, 0);
				clickMouse(card);
				assertTrue("Selecting " + header + " previews its route", visiblePreview(card));
				assertNull(visibleButton(card, "Bank for this route"));
				verify(plugin, never()).selectRoute(any(), anySet());
				layoutTree(view);
				var image = new java.awt.image.BufferedImage(card.getWidth(), card.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
				var graphics = image.createGraphics();
				card.paint(graphics);
				graphics.dispose();
				for (int x : new int[]{0, card.getWidth() - 1})
					for (int y : new int[]{0, card.getHeight() - 1})
						assertEquals(header, net.runelite.client.ui.ColorScheme.BRAND_ORANGE.getRGB(), image.getRGB(x, y));
			}
			assertFalse(visiblePreview(overflowCard(view, "Missing items or unlocks (1)", 0)));
			clickMouse(overflowCard(view, liveHeader, 0));
			verify(plugin).selectRoute(third, Set.of());
			assertFalse(visiblePreview(view));
			visibleButton(view, liveHeader).doClick(0);
			var hostCard = overflowCard(view, "Needs a host (1)", 0);
			clickMouse(hostCard);
			visibleButton(view, "Needs a host (1)").doClick(0);
			visibleButton(view, "Needs a host (1)").doClick(0);
			assertFalse("A folded preview gives focus back to the active route", visiblePreview(hostCard));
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

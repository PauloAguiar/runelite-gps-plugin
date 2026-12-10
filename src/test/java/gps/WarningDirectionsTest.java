package gps;

import gps.pathfinder.TestPathfinderConfig;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.awt.Component;
import java.awt.Container;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.Set;
import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.QuestState;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class WarningDirectionsTest
{
	@Test
	public void previewingAnUnavailableShortcutKeepsTheLiveRouteWarning() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.ALL_EVERYTHING);
			when(plugin.getUnreachableCause()).thenReturn(AlternativeRoutesService.UnreachableCause.MISSING_UNLOCKS);
			RouteOption partial = new RouteOption(List.of(), List.of(), List.of(), List.of(), 14, 14, false, Set.of(), List.of(), 0);
			RouteOption missing = new RouteOption(List.of(), List.of(), List.of(), List.of(), 10, 10, true, Set.of(), List.of(), 0);
			partial.markUsableNow();
			when(plugin.routeReachesTarget(missing)).thenReturn(true);
			NoticesView notices = new NoticesView(plugin, () -> { });
			notices.show(List.of(partial, missing), false, true);
			assertNotNull(label(notices, "Not reachable with what you have."));
			when(plugin.routeReachesTarget(partial)).thenReturn(true);
			notices.show(List.of(partial, missing), false, true);
			assertNull(label(notices, "Not reachable with what you have."));
		});
	}

	@Test
	public void directionsStayVisibleUntilTheBalloonStationIsVisited() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			ShortestPathConfig config = mock(ShortestPathConfig.class);
			when(plugin.getGpsConfig()).thenReturn(config);
			when(config.useHotAirBalloons()).thenReturn(true);
			when(config.balloonSmartMode()).thenReturn(true);
			NoticesView view = new NoticesView(plugin, () -> { });
			view.show(List.of(), false, false);
			AbstractButton route = button(view, "Route to a balloon station");
			assertNotNull(route);
			route.doClick(0);
			verify(plugin).routeToBalloon();
			view.show(List.of(), false, false);
			assertNotNull(button(view, "Route to a balloon station"));
			when(plugin.visitedBalloonStation()).thenReturn(true);
			when(plugin.balloonWarning()).thenReturn("no logs");
			view.show(List.of(), false, false);
			assertNull(button(view, "Route to a balloon station"));
		});
	}

	@Test
	public void aHouseWarningRoutesOutsideAndRescansOnlyOnAnExplicitClickInside() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			ShortestPathConfig config = mock(ShortestPathConfig.class);
			when(plugin.getGpsConfig()).thenReturn(config);
			when(config.usePoh()).thenReturn(true);
			when(config.pohSmartDetect()).thenReturn(true);
			NoticesView view = new NoticesView(plugin, () -> { });
			view.show(List.of(), false, false);
			assertNull(button(view, "Route to my house portal"));
			when(plugin.getHouseLocationName()).thenReturn("Rimmington");
			view.show(List.of(), false, false);
			button(view, "Route to my house portal").doClick(0);
			verify(plugin).routeToHousePortal();
			var visit = new HostedHouseVisit();
			when(plugin.hostedHouseVisit()).thenReturn(visit);
			visit.locate(true, false, true, 1);
			view.show(List.of(), false, false);
			verify(plugin, never()).rescanPoh();
			button(view, "Scan my house").doClick(0);
			verify(plugin).rescanPoh();
			when(plugin.isPohScanned()).thenReturn(true);
			view.show(List.of(), false, false);
			assertNotNull("A passive visit still needs an explicit house scan", button(view, "Scan my house"));
			when(plugin.hasConfirmedHouse()).thenReturn(true);
			view.show(List.of(), false, false);
			assertNull(button(view, "Scan my house"));
		});
	}

	@Test
	public void bankWarningFollowsTheModeAndUsesTheExistingBankAction() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			PanelHeaderView view = new PanelHeaderView(plugin);
			assertNull(button(view, "Route to a bank")); // Character not loaded yet.
			when(plugin.needsBankSync()).thenReturn(true);
			view.refresh();
			for (String label : List.of("Inventory", "+ Bank")) assertNotNull(button(view, label));
			assertNull(button(view, "All"));
			assertNull(label(view, "Planning routes"));
			button(view, "+ Bank").doClick(0);
			verify(plugin, never()).setRoutesMode(any());
			button(view, "Route to a bank").doClick(0);
			verify(plugin).goToNearestBank(false);
			button(view, "Inventory").doClick(0);
			verify(plugin).setRoutesMode(AlternativeRoutesMode.OWNED_INVENTORY);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			view.refresh();
			assertNull(button(view, "Route to a bank"));
			when(plugin.getBankRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			button(view, "+ Bank").doClick(0);
			verify(plugin).setRoutesMode(AlternativeRoutesMode.OWNED_WITH_BANK);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			view.refresh();
			assertNotNull(label(view, "Bank items not fully synced"));
			when(plugin.needsBankSync()).thenReturn(false); // A full bank, saved or live, is known.
			view.refresh();
			assertNull(label(view, "Using saved bank items"));
			assertNull(button(view, "Route to a bank"));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			view.refresh();
			assertNull(button(view, "Route to a bank"));
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_WITH_BANK);
			view.refresh();
			assertNull(button(view, "Route to a bank"));
		});
	}

	@Test
	public void bothMethodCountsChangeWhenSwitchingTabsWithTheSameBankedItem() throws Exception
	{
		SwingUtilities.invokeAndWait(() -> {
			ShortestPathPlugin plugin = mock(ShortestPathPlugin.class);
			AtomicReference<AlternativeRoutesMode> mode = new AtomicReference<>(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.getRoutesMode()).thenAnswer(call -> mode.get());
			when(plugin.getBankRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_PREPARED);
			when(plugin.getGpsConfig()).thenReturn(new ShortestPathConfig() { });
			doAnswer(call -> { mode.set(call.getArgument(0)); return null; }).when(plugin).setRoutesMode(any());

			ShortestPathPanel panel = new ShortestPathPanel(plugin);
			TeleportMethod tablet = new TeleportMethod(TransportType.TELEPORTATION_ITEM, "Varrock tablet", tile(3212, 3424));
			Runnable render = () -> panel.displayRoutes(List.of(), List.of(tablet), Map.of(tablet, MethodAvailability.IN_BANK),
				Set.of(), false, false);
			render.run();
			assertMethodCounts(panel, "1/1");
			button(panel, "Inventory").doClick(0);
			render.run();
			assertMethodCounts(panel, "0/1");
			button(panel, "+ Bank").doClick(0);
			render.run();
			assertMethodCounts(panel, "1/1");
		});
	}

	private static void assertMethodCounts(Container panel, String expected)
	{
		for (String title : List.of("Travel options", "Travel methods"))
			assertNotNull(title + " should show " + expected, label(label(panel, title).getParent(), expected));
	}

	@Test
	public void setupStopsMatchTheShippedMapWithoutAssumingPlayerUnlocks()
	{
		Transport[] data = new TestPathfinderConfig(mock(Client.class), new ShortestPathConfig() { }, QuestState.NOT_STARTED, false, false)
			.getAllTransports();
		Set<Integer> stations = ShortestPathPlugin.warningStops(data, TransportType.HOT_AIR_BALLOON, null);
		assertEquals(Set.of(tile(2808, 3354), tile(2941, 3420), tile(2923, 3302), tile(3299, 3482), tile(2459, 3110), tile(2478, 3456)), stations);
		assertEquals(Set.of(tile(3185, 3508)), ShortestPathPlugin.warningStops(data, TransportType.SPIRIT_TREE, "4: Grand Exchange"));
		for (int i : new int[]{1, 2, 3, 4, 5, 6, 8, 9, 13}) {
			String name = PanelVarbits.houseLocationName(i);
			Set<Integer> portal = ShortestPathPlugin.warningStops(data, TransportType.TELEPORTATION_PORTAL, "Exit house portal (" + name + ")");
			assertEquals(name, 1, portal.size());
			if (i == 1) assertEquals(Set.of(tile(2953, 3224)), portal);
		}
		BankDetour.Route prior = BankDetour.Route.of(Set.of(tile(3212, 3424)), "map pin", null, WorldPointUtil.UNDEFINED, false, WorldPointUtil.UNDEFINED);
		assertEquals("Stop at balloon station, then the route set by map pin", BankDetour.headerLine("balloon station", null, prior, false));
	}

	private static int tile(int x, int y)
	{
		return WorldPointUtil.packWorldPoint(x, y, 0);
	}

	private static JLabel label(Container root, String text)
	{
		for (Component child : root.getComponents())
		{
			if (child instanceof JLabel && ((JLabel) child).getText() != null && ((JLabel) child).getText().contains(text)) return (JLabel) child;
			if (child instanceof Container)
			{
				JLabel found = label((Container) child, text);
				if (found != null) return found;
			}
		}
		return null;
	}

	private static AbstractButton button(Container root, String label)
	{
		for (Component child : root.getComponents())
		{
			if (child instanceof AbstractButton && label.equals(((AbstractButton) child).getText())) return (AbstractButton) child;
			if (child instanceof Container)
			{
				AbstractButton found = button((Container) child, label);
				if (found != null) return found;
			}
		}
		return null;
	}
}

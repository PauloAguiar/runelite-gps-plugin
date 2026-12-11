package gps;

import gps.pathfinder.CostUnits;
import gps.pathfinder.PathStep;
import gps.pathfinder.PathfinderConfig;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.awt.Component;
import java.awt.Container;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.gameval.VarPlayerID;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class TeleportWaitDirectionsTest
{
	private static final int ORIGIN = WorldPointUtil.packWorldPoint(3200, 3200, 0);
	private static final int LANDING = WorldPointUtil.packWorldPoint(2440, 3090, 0);
	private static final int TIMER = VarPlayerID.SLUG2_REGIONUID;
	private static final long READY = 3000000L;
	private static final Transport TELEPORT = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_MINIGAME)
		.varPlayers(TIMER + "@20").displayInfo("Castle Wars Minigame Teleport").destination(LANDING).duration(23).build();

	private RouteOption route(int start, int wait, boolean recordedCosts)
	{
		int units = CostUnits.fromTicks(wait + 23);
		List<PathStep> path = List.of(
			new PathStep(start, false, recordedCosts ? 0 : PathStep.UNKNOWN_COST),
			new PathStep(LANDING, false, recordedCosts ? units : PathStep.UNKNOWN_COST, false, TELEPORT, wait));
		return new RouteOption(path, List.of(TELEPORT.method()), List.of(1), List.of(23), units, units, true,
			Set.of(), List.of(0), 0);
	}

	@Test
	public void waitsCountDownAtTheDepartureAndTheTeleportStaysActiveUntilLanding()
	{
		var client = mock(Client.class);
		var plugin = mock(ShortestPathPlugin.class);
		when(plugin.getClient()).thenReturn(client);
		when(plugin.getPathfinderConfig()).thenReturn(mock(PathfinderConfig.class));
		when(plugin.getPlayerLocation()).thenReturn(ORIGIN);
		when(client.getVarpValue(TIMER)).thenReturn(30);
		for (boolean recordedCosts : List.of(true, false))
		{
			var hud = new RouteDirectionsOverlay(client, plugin);
			var route = route(ORIGIN, 20, recordedCosts);
			var steps = RouteDirections.build(plugin, route);
			assertEquals(2, steps.size());
			assertTrue(steps.get(0).isWait());
			assertEquals(20, steps.get(0).getTicks());
			assertEquals(23, steps.get(1).getTicks());
			when(plugin.getRouteDirections(route)).thenReturn(steps);
			hud.updateProgress(route, steps, READY - 12000);
			assertSame(steps.get(0), hud.currentStep(steps));
			assertEquals(43.0, hud.getLiveRemainingTicks(), 0.01);
			hud.updateProgress(route, steps, READY - 600);
			assertSame(steps.get(0), hud.currentStep(steps));
			assertEquals(24.0, hud.getLiveRemainingTicks(), 0.01);
			hud.updateProgress(route, steps, READY);
			assertSame(steps.get(1), hud.currentStep(steps));
			assertEquals(0, hud.reachedIndexFor(route));
			assertEquals(23.0, hud.getLiveRemainingTicks(), 0.01);
			// A late or repeated route calculation must use the live expiry, not restart a stopwatch.
			var replanned = route(ORIGIN, 10, recordedCosts);
			var again = RouteDirections.build(plugin, replanned);
			hud.updateProgress(replanned, again, READY);
			assertSame(again.get(1), hud.currentStep(again));
			when(plugin.getPlayerLocation()).thenReturn(LANDING);
			hud.updateProgress(replanned, again, READY + 13800);
			hud.updateProgress(replanned, again, READY + 15600);
			assertEquals(1, hud.reachedIndexFor(replanned));
			when(plugin.getPlayerLocation()).thenReturn(ORIGIN);
		}
	}

	@Test
	public void routeCardShowsTheWaitBeforeTheTeleportAndIncludesItOnceInTheEstimate() throws Exception
	{
		SwingUtilities.invokeAndWait(() ->
		{
			var plugin = mock(ShortestPathPlugin.class);
			when(plugin.getRoutesMode()).thenReturn(AlternativeRoutesMode.OWNED_INVENTORY);
			when(plugin.getMethodPriority(any())).thenReturn(MethodPriority.NORMAL);
			when(plugin.routeReachesTarget(any())).thenReturn(true);
			var route = route(ORIGIN, 20, true);
			var card = new RouteListView(plugin, (a, m) -> { });
			card.show(List.of(route), route, false, true, Map.of());
			assertTrue(labelContains(card, "Wait 12s"));
			assertTrue(labelContains(card, "Castle Wars"));
			assertEquals(26, route.etaSeconds());
			var noEdge = new RouteOption(List.of(), route.getMethods(), List.of(), List.of(), 0, 0, true,
				Set.of(), List.of(), 0);
			card.show(List.of(noEdge), noEdge, false, true, Map.of());
			assertTrue(labelContains(card, "Castle Wars"));
			assertFalse(labelContains(card, "for cooldown"));
			var immediate = route(ORIGIN, 0, true);
			card.show(List.of(immediate), immediate, false, true, Map.of());
			assertFalse(labelContains(card, "Wait "));
		});
	}

	private static boolean labelContains(Container parent, String text)
	{
		for (Component c : parent.getComponents())
		{
			if (c instanceof JLabel && ((JLabel) c).getText() != null && ((JLabel) c).getText().contains(text)) return true;
			if (c instanceof Container && labelContains((Container) c, text)) return true;
		}
		return false;
	}
}

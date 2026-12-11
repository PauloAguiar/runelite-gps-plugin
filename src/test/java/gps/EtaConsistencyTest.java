package gps;

import gps.pathfinder.PathStep;
import gps.pathfinder.PathfinderConfig;
import gps.pathfinder.TestPathfinderConfig;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Skill;
import net.runelite.client.callback.ClientThread;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** HUD and sidebar use one physical clock even when the search ranks by preference. */
@RunWith(MockitoJUnitRunner.class)
public class EtaConsistencyTest
{
	@Mock
	Client client;
	@Mock
	ShortestPathConfig config;
	@Mock
	ClientThread clientThread;

	private static final int LUMBRIDGE = WorldPointUtil.packWorldPoint(3222, 3218, 0);
	private static final int VARROCK = WorldPointUtil.packWorldPoint(3212, 3422, 0);

	private static int cardSeconds(RouteOption route)
	{
		return route.etaSeconds();
	}

	private static int overlaySeconds(double ticks)
	{
		return (int) Math.ceil(ticks * RouteDirections.SECONDS_PER_TICK);
	}

	@Test
	public void overlayTableUsesElapsedTimeEvenWhenSearchWeightsDiffer()
	{
		List<PathStep> path = List.of(
			new PathStep(WorldPointUtil.packWorldPoint(3200, 3200, 0), false, 0, true, null, 0, 0),
			new PathStep(WorldPointUtil.packWorldPoint(3201, 3200, 0), false, 12, true, null, 0, 3),
			new PathStep(WorldPointUtil.packWorldPoint(3202, 3200, 0), false, 40, true, null, 0, 7),
			new PathStep(WorldPointUtil.packWorldPoint(3300, 3300, 0), false, 96, true, null, 0, 14));
		RouteOption route = new RouteOption(path, List.of(), List.of(), List.of(), 96, 24, true, Set.of(), List.of(), 0);

		double[] remaining = RouteDirectionsOverlay.buildRemainingTicks(route, List.of());
		assertEquals(4, remaining.length);
		assertEquals("whole journey in ticks: 24 units / 2", 12.0, remaining[0], 1e-9);
		assertEquals("(24 - 10) / 2", 7.0, remaining[2], 1e-9);
		assertEquals(0.0, remaining[3], 1e-9);
		assertEquals("card and overlay agree on the whole journey", cardSeconds(route), overlaySeconds(remaining[0]));
	}

	@Test
	public void walkSpeedFollowsTheRunToggleAndEnergyOnTheSearchCopy()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		when(client.getLocalPlayer()).thenReturn(org.mockito.Mockito.mock(net.runelite.api.Player.class));
		when(client.getEnergy()).thenReturn(10000);
		PathfinderConfig planning = new TestPathfinderConfig(client, new ShortestPathConfig() { }).copyForPlanning();
		int from = WorldPointUtil.packWorldPoint(3165, 3487, 0), to = WorldPointUtil.dxdy(from, 1, 0);
		for (int speed : new int[]{2, 1, 2})
		{
			planning.refresh();
			var copy = planning.copyForParallelSearch();
			assertEquals(speed, copy.getUnitsPerTile());
			var search = new gps.pathfinder.Pathfinder(copy, from, Set.of(to));
			search.run();
			assertEquals(speed, search.getResult().getTotalCost());
			assertEquals(speed, search.getPath().get(1).getElapsedUnits());
			when(client.getVarpValue(net.runelite.api.gameval.VarPlayerID.OPTION_RUN)).thenReturn(1);
			if (speed == 1) when(client.getEnergy()).thenReturn(0);
		}
	}

	@Test
	public void generatedRoutesAgreeEverywhere() throws Exception
	{
		when(config.calculationCutoff()).thenReturn(120);
		when(config.currencyThreshold()).thenReturn(10000000);
		when(config.useTeleportationItems()).thenReturn(TeleportationItem.ALL);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenAnswer(i -> Thread.currentThread());
		when(client.getBoostedSkillLevel(any(Skill.class))).thenReturn(99);
		doAnswer(invocation ->
		{
			((Runnable) invocation.getArgument(0)).run();
			return null;
		}).when(clientThread).invokeLater(any(Runnable.class));

		PathfinderConfig planning = new TestPathfinderConfig(client, config).copyForPlanning();
		planning.refresh();
		AlternativeRoutesService service = new AlternativeRoutesService(clientThread, planning);
		List<RouteOption> routes;
		try
		{
			CountDownLatch latch = new CountDownLatch(1);
			AtomicReference<List<RouteOption>> out = new AtomicReference<>();
			service.generate(LUMBRIDGE, Set.of(VARROCK), Set.of(), AlternativeRoutesMode.ALL_EVERYTHING, 10, 3, false,
				(r, catalog, unavailable, done) ->
				{
					if (done)
					{
						out.set(r);
						latch.countDown();
					}
				});
			assertTrue("generation must finish", latch.await(180, TimeUnit.SECONDS));
			routes = out.get();
		}
		finally
		{
			service.shutdown();
		}
		assertTrue("routes expected", routes != null && routes.size() >= 3);
		for (RouteOption route : routes)
		{
			List<PathStep> path = route.getPath();
			assertTrue("every path step carries its cumulative cost", path.stream().allMatch(s -> s.getCost() >= 0));
			assertEquals("the route's total cost is the last step's cumulative cost: " + route.getMethods(),
				route.getTotalCost(), path.get(path.size() - 1).getCost());
			double[] remaining = RouteDirectionsOverlay.buildRemainingTicks(route, List.of());
			assertEquals("card and overlay agree at the start: " + route.getMethods(),
				cardSeconds(route), overlaySeconds(remaining[0]));
			for (int i = 1; i < remaining.length; i++)
			{
				assertTrue("remaining time never increases along the path", remaining[i] <= remaining[i - 1] + 1e-9);
			}
		}
	}
}

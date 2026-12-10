package gps.pathfinder;

import gps.WorldPointUtil;
import gps.ShortestPathConfig;
import gps.TypeOverrides;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.QuestState;
import java.util.Set;
import static org.mockito.Mockito.*;
import gps.transport.Transport;
import gps.transport.TransportType;
import net.runelite.api.gameval.VarPlayerID;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class TravelCooldownsTest
{
	private static final int START = WorldPointUtil.packWorldPoint(3200, 3200, 0);
	private static final PathStep ORIGIN = new PathStep(START, false, 0);
	private static final Transport HOME = teleport(VarPlayerID.AIDE_TELE_TIMER, 30);
	private static final Transport MINIGAME = teleport(VarPlayerID.SLUG2_REGIONUID, 20);

	private static Transport teleport(int variable, int minutes)
	{
		return new Transport.TransportBuilder().type(TransportType.TELEPORTATION_SPELL)
			.varPlayers(variable + "@" + minutes).duration(23).build();
	}

	private static PathStep used(Transport transport)
	{
		return new PathStep(START, false, 0, false, transport);
	}

	@Test
	public void liveTravelTimersRoundUpAtTheTickAndNeverDelayOtherSpells()
	{
		long expires = 125 * 60000L;
		assertEquals(2, TravelCooldowns.remainingTicks(MINIGAME, id -> 105, expires - 601));
		assertEquals(1, TravelCooldowns.remainingTicks(MINIGAME, id -> 105, expires - 600));
		assertEquals(0, TravelCooldowns.remainingTicks(MINIGAME, id -> 105, expires));
		assertEquals(100, TravelCooldowns.remainingTicks(HOME, id -> 96, expires));
	}

	@Test
	public void aCheaperArrivalWithASpentTimerCannotHideALaterReadyArrival()
	{
		CollisionMap map = mock(CollisionMap.class);
		when(map.getRegionPlaneCounts(anyInt())).thenReturn((byte) 4);
		VisitedTiles visited = new VisitedTiles(map);
		NodeGraph graph = new NodeGraph(16, null, TravelCooldowns.EMPTY);
		int start = graph.createStart(START);
		int tile = WorldPointUtil.packWorldPoint(3200, 3260, 0);
		Transport shortcut = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_MINIGAME)
			.varPlayers("888@20").destination(tile).duration(10).build();
		int quick = graph.createTransport(shortcut, start, 0, true, TravelCooldowns.timer(shortcut));
		int slow = graph.createTile(tile, start, true, 0);
		assertTrue(graph.cost(quick) < graph.cost(slow));
		visited.set(quick, graph);
		assertFalse(visited.get(slow, graph));
		int earlyMenu = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, quick, true, 0);
		visited.set(earlyMenu, graph);
		assertFalse(visited.abstractSettled(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, slow, graph));
		int directMenu = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, slow, true, 0);
		assertEquals(0, graph.getPathSteps(graph.createTransport(shortcut, directMenu, 0, true, TravelCooldowns.timer(shortcut)))
			.get(2).getWaitTicks());
		int wait = graph.createTransport(shortcut, earlyMenu, -200, true, TravelCooldowns.timer(shortcut));
		assertEquals(2000, graph.getPathSteps(wait).get(2).getWaitTicks());
		assertEquals(CostUnits.fromTicks(2000), graph.cost(wait) - graph.cost(earlyMenu));
	}

	@Test
	public void coolingHomeAndMinigameTeleportsCompeteWithWalkingWhileOtherGatesStillApply()
	{
		checkLiveTimer(TransportType.TELEPORTATION_MINIGAME, VarPlayerID.SLUG2_REGIONUID, 20,
			WorldPointUtil.packWorldPoint(2442, 3093, 0), WorldPointUtil.packWorldPoint(2444, 3093, 0),
			WorldPointUtil.packWorldPoint(3222, 3218, 0));
		checkLiveTimer(TransportType.TELEPORTATION_SPELL, VarPlayerID.AIDE_TELE_TIMER, 30,
			WorldPointUtil.packWorldPoint(3221, 3218, 0), WorldPointUtil.packWorldPoint(3223, 3218, 0),
			WorldPointUtil.packWorldPoint(2662, 3305, 0));
	}

	private void checkLiveTimer(TransportType type, int variable, int minutes, int landing, int nearby, int distant)
	{
		Client client = mock(Client.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		// The real varplayer stores integer epoch minutes. Keep the live wait between 12 and 72 seconds.
		long now = System.currentTimeMillis();
		int lastUse = (int) (now / 60000) - minutes + (now % 60000 < 48000 ? 1 : 2);
		when(client.getVarpValue(variable)).thenReturn(lastUse);
		TypeOverrides.only(type);
		try
		{
			PathfinderConfig config = new TestPathfinderConfig(client, new ShortestPathConfig() { }, QuestState.NOT_STARTED, false, false)
				.copyForPlanning();
			config.setPlanningMode(false);
			config.setBypassItemPossession(false);
			config.refresh();
			for (Transport row : config.getUsableTeleports(false))
			{
				assertNotEquals("Barbarian Assault Minigame Teleport", row.getDisplayInfo());
				if ("Lumbridge Home Teleport".equals(row.getDisplayInfo())) assertEquals(23, row.getDuration());
			}
			Set<Integer> targets = Set.of(landing);
			SearchHeuristic heuristic = SearchHeuristic.buildWithField(config, DistanceField.build(config, targets));
			assertNotNull(heuristic);
			for (int start : new int[]{nearby, distant})
			{
				int cost = -1;
				for (SearchHeuristic order : new SearchHeuristic[]{null, heuristic})
				{
					Pathfinder search = new Pathfinder(config, start, targets, Integer.MAX_VALUE, order);
					search.run();
					assertTrue(search.getResult().isReached());
					int wait = search.getPath().stream().mapToInt(PathStep::getWaitTicks).sum();
					assertEquals("wrong choice for " + type + " from " + start, start == distant, wait > 0);
					assertTrue(wait <= 120);
					if (cost >= 0) assertEquals(cost, search.getResult().getTotalCost());
					cost = search.getResult().getTotalCost();
				}
			}
		}
		finally
		{
			TypeOverrides.clear();
		}
	}

	@Test
	public void bothSearchQueuesKeepTheReturnRoutePlayableAndCanUseARechargedTimer()
	{
		Client client = mock(Client.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenReturn(Thread.currentThread());
		TypeOverrides.only(TransportType.TELEPORTATION_MINIGAME);
		try
		{
			PathfinderConfig config = new TestPathfinderConfig(client, new ShortestPathConfig() { }, QuestState.FINISHED, false, false).copyForPlanning();
			config.setPlanningMode(false);
			config.setBypassItemPossession(false);
			config.refresh();
			Set<Integer> target = Set.of(WorldPointUtil.packWorldPoint(2442, 3093, 0));
			int start = WorldPointUtil.packWorldPoint(2609, 3114, 0);
			for (int ticks : new int[]{0, 1990, 2000})
			{
				PathStep journey = used(new Transport.TransportBuilder().type(TransportType.BOAT).duration(ticks).build());
				TravelCooldowns outward = new TravelCooldowns(null, List.of(ORIGIN, used(MINIGAME), journey));
				PathfinderConfig returning = config.forReturn(null, Set.of(), outward);
				SearchHeuristic heuristic = SearchHeuristic.buildWithField(returning, DistanceField.build(returning, target));
				assertNotNull(heuristic);
				int expectedCost = -1;
				for (SearchHeuristic order : new SearchHeuristic[]{null, heuristic})
				{
					Pathfinder search = new Pathfinder(returning, start, target, Integer.MAX_VALUE, order);
					search.run();
					assertTrue(search.getResult().isReached());
					assertEquals(ticks > 0, search.getPath().stream().anyMatch(step -> step.getTransport() != null
						&& step.getTransport().getType() == TransportType.TELEPORTATION_MINIGAME));
					int wait = search.getPath().stream().mapToInt(PathStep::getWaitTicks).sum();
					assertEquals(ticks == 1990 ? 10 : 0, wait);
					if (ticks > 0) assertEquals(CostUnits.fromTicks(23 + wait), search.getResult().getTotalCost());
					int cost = search.getResult().getTotalCost();
					if (expectedCost >= 0) assertEquals(expectedCost, cost);
					expectedCost = cost;
				}
			}
		}
		finally
		{
			TypeOverrides.clear();
		}
	}

	@Test
	public void homeAndMinigameTimersAreIndependentAndOnlyActualTravelRestoresThem()
	{
		TravelCooldowns outward = new TravelCooldowns(null, List.of(ORIGIN, used(MINIGAME)));
		assertTrue(outward.ready(TravelCooldowns.timer(HOME)));
		assertFalse(outward.ready(TravelCooldowns.timer(MINIGAME)));
		PathStep almost = used(new Transport.TransportBuilder().type(TransportType.BOAT).duration(1999).build());
		PathStep oneTile = new PathStep(WorldPointUtil.packWorldPoint(3201, 3200, 0), true, Integer.MAX_VALUE, true, null);
		PathStep twoTiles = new PathStep(START, true, Integer.MAX_VALUE, true, null);
		TravelCooldowns shortTrip = new TravelCooldowns(outward, List.of(ORIGIN, almost, oneTile));
		assertFalse(shortTrip.ready(TravelCooldowns.timer(MINIGAME)));
		TravelCooldowns longTrip = new TravelCooldowns(outward, List.of(ORIGIN, almost, oneTile, twoTiles));
		assertTrue(longTrip.ready(TravelCooldowns.timer(MINIGAME)));
		assertFalse(outward.ready(TravelCooldowns.timer(MINIGAME)));
		TravelCooldowns home = new TravelCooldowns(null, List.of(ORIGIN, used(HOME), almost, oneTile, twoTiles));
		assertFalse(home.ready(TravelCooldowns.timer(HOME)));
		assertTrue(home.ready(TravelCooldowns.timer(MINIGAME)));
	}
}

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
			for (int ticks : new int[]{0, 2000})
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
					assertEquals(ticks == 2000, search.getPath().stream().anyMatch(step -> step.getTransport() != null
						&& step.getTransport().getType() == TransportType.TELEPORTATION_MINIGAME));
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

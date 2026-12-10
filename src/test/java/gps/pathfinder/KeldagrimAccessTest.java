package gps.pathfinder;

import gps.ShortestPathConfig;
import gps.WorldPointUtil;
import gps.transport.Transport;
import gps.transport.TransportType;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.QuestState;
import net.runelite.api.gameval.VarbitID;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;

public class KeldagrimAccessTest
{
	private final Client client = mock(Client.class, withSettings().stubOnly());
	private final PathfinderConfig config = new TestPathfinderConfig(client, new ShortestPathConfig() { },
		QuestState.IN_PROGRESS, false, false);
	private static final int EXCHANGE = WorldPointUtil.packWorldPoint(3141, 3504, 0);
	private static final int STATION = WorldPointUtil.packWorldPoint(2909, 10174, 0);

	@Before
	public void logIn()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getClientThread()).thenAnswer(call -> Thread.currentThread());
	}

	@Test
	public void bothCartsAndBlastFurnaceOpenAfterVeldaban()
	{
		setStage(0);
		assertAccess(false);
		setStage(5);
		assertAccess(false);
		setStage(10);
		assertAccess(true);
		setStage(50);
		assertAccess(true);
	}

	@Test
	public void routesUseTheFreeCartBothWaysDuringTheQuest()
	{
		setStage(10);
		assertRoute(EXCHANGE, STATION);
		assertRoute(WorldPointUtil.packWorldPoint(2923, 10172, 0), EXCHANGE);
	}

	private void setStage(int stage)
	{
		when(client.getVarbitValue(VarbitID.GIANTDWARF_QUEST)).thenReturn(stage);
		config.refresh();
	}

	private void assertAccess(boolean expected)
	{
		for (int[] point : new int[][]{{3141, 3504}, {3140, 3503}, {3139, 3504}, {3140, 3505}, {2923, 10172}, {2923, 10170}})
		{
			int start = WorldPointUtil.packWorldPoint(point[0], point[1], 0);
			int landing = point[1] < 4000 ? STATION : EXCHANGE;
			Transport[] choices = config.getTransportsPacked(false).getOrDefault(start, TransportAvailability.EMPTY_TRANSPORTS);
			assertEquals("Cart at " + Arrays.toString(point), expected, Arrays.stream(choices)
				.anyMatch(edge -> edge.isType(TransportType.MINECART) && edge.getDestination() == landing));
		}
		assertEquals("Blast Furnace grouping teleport", expected, Arrays.stream(config.getUsableTeleports(false))
			.anyMatch(edge -> edge.hasDisplayInfo("Blast Furnace Minigame Teleport")));
	}

	private void assertRoute(int start, int landing)
	{
		Pathfinder search = new Pathfinder(config, start, Set.of(landing));
		search.run();
		List<PathStep> path = search.getPath();
		assertEquals(landing, path.get(path.size() - 1).getPackedPosition());
		assertTrue(path.stream().anyMatch(step -> step.getTransport() != null
			&& step.getTransport().isType(TransportType.MINECART) && step.getPackedPosition() == landing));
	}
}

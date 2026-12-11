package gps.pathfinder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import gps.WorldPointUtil;
import gps.transport.Transport;
import gps.transport.TransportType;
import net.runelite.api.gameval.VarPlayerID;

/**
 * Pins down the cost formulas and flag bookkeeping of the structure-of-arrays node store so a
 * regression in any of the three distinct cost rules (tile walk, transport, abstract) fails fast.
 * The expected values mirror the maths of the old {@code Node}/{@code TransportNode} classes.
 */
public class NodeGraphTest
{
	@Test
	public void walkOnlySearchCanGoAroundAnExpensiveDoor()
	{
		int start = WorldPointUtil.packWorldPoint(2549, 3274, 0);
		int end = WorldPointUtil.packWorldPoint(2550, 3273, 0);
		var config = new TestPathfinderConfig(org.mockito.Mockito.mock(net.runelite.api.Client.class), new gps.ShortestPathConfig() { });
		var search = new Pathfinder(config, start, java.util.Set.of(end));
		search.run();
		assertEquals("Two steps around the door beat one diagonal step through it", 2, search.getResult().getTotalCost());
	}

	@Test
	public void bankingDoorsWalkingAndTransportPreferencesUseOneElapsedClock()
	{
		int a = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int b = WorldPointUtil.packWorldPoint(3201, 3200, 0);
		var graph = new NodeGraph(16);
		graph.unitsPerTile = 2;
		int start = graph.createStart(a);
		int doorDelay = CostUnits.fromTicks(gps.ClosedDoors.COST_TICKS);
		int door = graph.createTile(b, start, false, doorDelay);
		int bank = graph.createTile(b, door, true, -40);
		var row = new Transport.TransportBuilder().type(TransportType.TELEPORTATION_ITEM)
			.destination(a).duration(5).build();
		int teleport = graph.createTransport(row, bank, -100, true, null, 8);
		var steps = graph.getPathSteps(teleport);
		assertEquals(2 + doorDelay, steps.get(1).getElapsedUnits());
		assertEquals(15, steps.get(2).getElapsedUnits());
		assertEquals("house approach plus actual transport", 18, steps.get(3).getElapsedUnits());
		assertEquals("preferences can waive the transport and bank score; walking remains physical",
			2 + doorDelay + 8, graph.cost(teleport));
	}

	@Test
	public void startNodeHasZeroCostAndNoPrevious()
	{
		NodeGraph graph = new NodeGraph(16);
		int start = graph.createStart(WorldPointUtil.packWorldPoint(3200, 3200, 0));

		assertEquals(0, graph.cost(start));
		assertEquals(NodeGraph.NO_NODE, graph.previous(start));
		assertTrue(graph.isTile(start));
		assertFalse(graph.isAbstract(start));
		assertFalse(graph.isTransport(start));
		assertFalse(graph.bankVisited(start));
	}

	@Test
	public void tileFromTileAddsWalkingDistance()
	{
		NodeGraph graph = new NodeGraph(16);
		int a = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int b = WorldPointUtil.packWorldPoint(3205, 3203, 0);
		int start = graph.createStart(a);
		int tile = graph.createTile(b, start, false, 0);

		assertEquals(WorldPointUtil.distanceBetween(a, b), graph.cost(tile));
		assertEquals(start, graph.previous(tile));
		assertTrue(graph.isTile(tile));
		// With no heuristic the queue-ordering key is EXACTLY the accumulated cost.
		assertEquals(graph.cost(tile), graph.orderCost(tile));
	}

	@Test
	public void tileFromAbstractAddsNoWalkingDistance()
	{
		NodeGraph graph = new NodeGraph(16);
		int a = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int b = WorldPointUtil.packWorldPoint(3300, 3300, 0);
		int start = graph.createStart(a);
		int tileBeforeAbstract = graph.createTile(WorldPointUtil.packWorldPoint(3201, 3200, 0), start, false, 0);
		int abstractNode = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, tileBeforeAbstract, true, 0);
		int tileFromAbstract = graph.createTile(b, abstractNode, true, 0);

		// Reaching a tile from an abstract node adds no travel cost: it inherits the abstract cost.
		assertEquals(graph.cost(abstractNode), graph.cost(tileFromAbstract));
		assertTrue(graph.bankVisited(tileFromAbstract));
	}

	@Test
	public void tileEdgeAddsExtraCost()
	{
		NodeGraph graph = new NodeGraph(16);
		int a = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int b = WorldPointUtil.packWorldPoint(3205, 3203, 0);
		int start = graph.createStart(a);
		// The bank-pickup surcharge is charged on the edge that first enters the banked state.
		int tile = graph.createTile(b, start, true, 50);

		assertEquals(WorldPointUtil.distanceBetween(a, b) + 50, graph.cost(tile));
		assertTrue(graph.bankVisited(tile));
	}

	@Test
	public void abstractNodeAddsExtraCost()
	{
		NodeGraph graph = new NodeGraph(16);
		int start = graph.createStart(WorldPointUtil.packWorldPoint(3200, 3200, 0));
		int tile = graph.createTile(WorldPointUtil.packWorldPoint(3210, 3200, 0), start, false, 0);
		int abstractNode = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, tile, true, 50);

		// A global teleport reached via a bank inherits the bank-pickup surcharge from the abstract node.
		assertEquals(graph.cost(tile) + 50, graph.cost(abstractNode));
		assertTrue(graph.bankVisited(abstractNode));
	}

	@Test
	public void abstractInheritsPreviousCostAndCarriesKind()
	{
		NodeGraph graph = new NodeGraph(16);
		int start = graph.createStart(WorldPointUtil.packWorldPoint(3200, 3200, 0));
		int tile = graph.createTile(WorldPointUtil.packWorldPoint(3210, 3200, 0), start, false, 0);
		int abstractNode = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_OVER_30, tile, false, 0);

		assertEquals(graph.cost(tile), graph.cost(abstractNode));
		assertTrue(graph.isAbstract(abstractNode));
		assertFalse(graph.isTile(abstractNode));
		assertEquals(AbstractNodeKind.GLOBAL_TELEPORTS_OVER_30, graph.abstractKind(abstractNode));
		assertEquals(WorldPointUtil.UNDEFINED, graph.packedPosition(abstractNode));
	}

	@Test
	public void transportCostIsPreviousPlusTravelAndAdditionalWithNoDistance()
	{
		NodeGraph graph = new NodeGraph(16);
		int origin = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int destination = WorldPointUtil.packWorldPoint(2800, 3400, 0);
		int start = graph.createStart(origin);
		int prev = graph.createTile(WorldPointUtil.packWorldPoint(3201, 3200, 0), start, false, 0);

		int travelTime = 6;
		int additionalCost = 50;
		int transport = graph.createTransport(destination, prev, travelTime, additionalCost, false);

		// No walking-distance term for transports, unlike a walked tile.
		assertEquals(graph.cost(prev) + travelTime + additionalCost, graph.cost(transport));
		// The queue-ordering key is the cost and nothing else (no heuristic attached here): an
		// ordering-only term would break the first-settle-is-optimal invariant.
		assertEquals(graph.cost(transport), graph.orderCost(transport));
		assertTrue(graph.isTransport(transport));
		assertTrue(graph.isTile(transport)); // transports are concrete tile destinations
	}

	@Test
	public void bankVisitedTransportKeepsTheFlagAndPureCostKey()
	{
		NodeGraph graph = new NodeGraph(16);
		int start = graph.createStart(WorldPointUtil.packWorldPoint(3200, 3200, 0));
		int transport = graph.createTransport(WorldPointUtil.packWorldPoint(2800, 3400, 0), start, 6, 0, true);

		assertTrue(graph.isTransport(transport));
		assertEquals(graph.cost(transport), graph.orderCost(transport));
		assertTrue(graph.bankVisited(transport));
	}

	@Test
	public void pathStepsSkipAbstractNodesInOrder()
	{
		NodeGraph graph = new NodeGraph(16);
		int a = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int b = WorldPointUtil.packWorldPoint(3201, 3200, 0);
		int c = WorldPointUtil.packWorldPoint(2800, 3400, 0);
		int start = graph.createStart(a);
		int tile = graph.createTile(b, start, false, 0);
		int abstractNode = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, tile, false, 0);
		int teleportDest = graph.createTransport(c, abstractNode, 6, 0, false);

		var steps = graph.getPathSteps(teleportDest);
		assertEquals(3, steps.size()); // start, tile, teleportDest (abstract is skipped)
		assertEquals(a, steps.get(0).getPackedPosition());
		assertEquals(b, steps.get(1).getPackedPosition());
		assertEquals(c, steps.get(2).getPackedPosition());

		assertEquals(c, graph.getClosestTilePosition(teleportDest));
		assertEquals(b, graph.getClosestTilePosition(abstractNode));
	}

	@Test
	public void traceCarriesTheTransportAndItsWaitAcrossAPageBoundary()
	{
		int origin = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		int destination = WorldPointUtil.packWorldPoint(3250, 3250, 0);
		var row = new Transport.TransportBuilder()
			.type(TransportType.TELEPORTATION_MINIGAME)
			.destination(destination).varPlayers(VarPlayerID.SLUG2_REGIONUID + "@20").duration(23).build();
		NodeGraph graph = new NodeGraph(1, null, TravelCooldowns.EMPTY);
		int start = graph.createStart(origin);
		// Fill the first page with siblings; only the last one belongs to our path.
		while (graph.size() < NodeGraph.PAGE_SIZE - 1) graph.createTile(origin, start, false, 0);
		int first = graph.createTransport(row, start, 0, false, TravelCooldowns.timer(row));
		int second = graph.createTransport(row, first, 0, true, TravelCooldowns.timer(row));
		var steps = graph.getPathSteps(second);
		assertEquals(3, steps.size());
		assertEquals(row, steps.get(1).getTransport());
		assertEquals(0, steps.get(1).getWaitTicks());
		assertEquals(row, steps.get(2).getTransport());
		assertEquals(2000, steps.get(2).getWaitTicks());
		assertEquals(destination, graph.getClosestTilePosition(second));
	}

	@Test
	public void releaseMakesChainWalksReturnEmpty()
	{
		NodeGraph graph = new NodeGraph(16);
		int start = graph.createStart(WorldPointUtil.packWorldPoint(3200, 3200, 0));
		graph.release();

		assertTrue(graph.getPathSteps(start).isEmpty());
		assertEquals(WorldPointUtil.UNDEFINED, graph.getClosestTilePosition(start));
	}
}

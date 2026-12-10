package gps.pathfinder;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static net.runelite.api.Constants.REGION_SIZE;

import org.junit.Test;
import gps.WorldPointUtil;

public class VisitedTilesTest
{
	private static CollisionMap collisionMap()
	{
		return new CollisionMap(SplitFlagMap.fromResources());
	}

	@Test
	public void outsideTheEasternMapEdgeCannotAliasTheWesternTileOnTheNextRow()
	{
		CollisionMap map = collisionMap();
		SplitFlagMap.RegionExtent bounds = SplitFlagMap.getRegionExtents();
		int west = bounds.getMinX() * REGION_SIZE;
		int beyondEast = (bounds.getMaxX() + 1) * REGION_SIZE;
		int north = 2048;
		assertTrue(map.n(west, north, 0));
		assertFalse(map.n(beyondEast, north - REGION_SIZE, 0));

		VisitedTiles visited = new VisitedTiles(map);
		assertFalse(visited.set(beyondEast, north - REGION_SIZE, 0, false));
		assertTrue(visited.set(west, north, 0, false));
	}

	@Test
	public void unallocatedAndMissingPlanesKeepTheirDifferentVisitedStates()
	{
		VisitedTiles visited = new VisitedTiles(collisionMap());
		assertFalse(visited.get(3200, 3200, 4, false));
		assertTrue(visited.set(3200, 3200, 0, false));
		assertTrue(visited.get(3200, 3200, 4, false));
		assertFalse(visited.set(3200, 3200, 4, false));
		assertFalse(visited.get(3201, 3200, 0, false));
		visited.clear();
		assertFalse(visited.get(3200, 3200, 4, false));
	}

	@Test
	public void settingBankedTileAlsoMarksUnbankedTileVisited()
	{
		VisitedTiles visited = new VisitedTiles(collisionMap());
		int tile = WorldPointUtil.packWorldPoint(3200, 3200, 0);

		assertTrue(visited.set(tile, true));

		assertTrue(visited.get(tile, true));
		assertTrue(visited.get(tile, false));
		assertFalse(visited.set(tile, false));
	}

	@Test
	public void settingBankedAbstractNodeAlsoMarksUnbankedAbstractNodeVisited()
	{
		VisitedTiles visited = new VisitedTiles(collisionMap());
		NodeGraph graph = new NodeGraph(16);
		int banked = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, NodeGraph.NO_NODE, true, 0);
		int unbanked = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, NodeGraph.NO_NODE, false, 0);

		assertTrue(visited.set(banked, graph));

		assertTrue(visited.get(banked, graph));
		assertTrue(visited.get(unbanked, graph));
		assertFalse(visited.set(unbanked, graph));
	}

	@Test
	public void settingUnbankedNodeDoesNotMarkBankedNodeVisited()
	{
		VisitedTiles visited = new VisitedTiles(collisionMap());
		int tile = WorldPointUtil.packWorldPoint(3200, 3200, 0);
		NodeGraph graph = new NodeGraph(16);
		int unbanked = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, NodeGraph.NO_NODE, false, 0);
		int banked = graph.createAbstract(AbstractNodeKind.GLOBAL_TELEPORTS_NORMAL, NodeGraph.NO_NODE, true, 0);

		assertTrue(visited.set(tile, false));
		assertTrue(visited.get(tile, false));
		assertFalse(visited.get(tile, true));

		assertTrue(visited.set(unbanked, graph));
		assertTrue(visited.get(unbanked, graph));
		assertFalse(visited.get(banked, graph));
	}
}

package gps;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.*;
import static net.runelite.api.CollisionDataFlag.*;

public class HouseApproachTest
{
	@Test
	public void walkingToFurnitureUsesItsNearestReachableFace()
	{
		var view = mock(WorldView.class);
		var collision = mock(CollisionData.class);
		int[][] flags = new int[12][12];
		when(collision.getFlags()).thenReturn(flags);
		when(view.getCollisionMaps()).thenReturn(new CollisionData[]{collision});
		when(view.getSizeX()).thenReturn(12);
		when(view.getSizeY()).thenReturn(12);
		// A solid wall between two rooms has one opening at the north end.
		for (int y = 0; y < 9; y++) flags[5][y] = BLOCK_MOVEMENT_FULL;
		var near = HouseApproach.steps(view, flags, 2, 2);
		assertEquals(0, HouseApproach.toObject(near, flags, 3, 2, 4, 3));
		int aroundWall = HouseApproach.toObject(near, flags, 7, 2, 8, 3);
		org.junit.Assert.assertTrue(aroundWall > 8);
		var opposite = HouseApproach.steps(view, flags, 8, 4);
		assertEquals(0, HouseApproach.toObject(opposite, flags, 7, 2, 8, 3));
	}

	@Test
	public void aWallBetweenThePlayerAndFurnitureDoesNotMakeThatFaceReachable()
	{
		var client = mock(Client.class);
		var player = mock(Player.class);
		var view = mock(WorldView.class);
		var scene = mock(Scene.class);
		var tile = mock(Tile.class);
		var furniture = mock(GameObject.class);
		var collision = mock(CollisionData.class);
		int size = 9;
		int[][] flags = new int[size][size];
		var tiles = new Tile[1][size][size];
		tiles[0][4][4] = tile;
		when(client.getTopLevelWorldView()).thenReturn(view);
		when(client.getLocalPlayer()).thenReturn(player);
		when(player.getLocalLocation()).thenReturn(LocalPoint.fromScene(3, 4));
		when(view.isInstance()).thenReturn(true);
		when(view.getMapRegions()).thenReturn(new int[]{7534});
		when(view.getScene()).thenReturn(scene);
		when(scene.getTiles()).thenReturn(tiles);
		when(view.getCollisionMaps()).thenReturn(new CollisionData[]{collision});
		when(view.getSizeX()).thenReturn(size);
		when(view.getSizeY()).thenReturn(size);
		when(collision.getFlags()).thenReturn(flags);
		when(tile.getGameObjects()).thenReturn(new GameObject[]{furniture});
		when(furniture.getId()).thenReturn(123);
		when(furniture.getLocalLocation()).thenReturn(LocalPoint.fromScene(4, 4));

		// The west face is blocked. Walking around the solid footprint takes two steps.
		flags[4][4] = BLOCK_MOVEMENT_OBJECT | BLOCK_MOVEMENT_WEST;
		assertEquals(Integer.valueOf(2), new HouseApproach().snapshot(client).get(123));
		// The scene can report the wall from the player's side instead.
		flags[4][4] = BLOCK_MOVEMENT_OBJECT;
		flags[3][4] = BLOCK_MOVEMENT_EAST;
		assertEquals(Integer.valueOf(2), new HouseApproach().snapshot(client).get(123));
		flags[3][4] = 0;
		assertEquals(Integer.valueOf(0), new HouseApproach().snapshot(client).get(123));
		flags[4][4] = 0;
		when(player.getLocalLocation()).thenReturn(LocalPoint.fromScene(4, 4));
		assertEquals(Integer.valueOf(0), new HouseApproach().snapshot(client).get(123));
	}
}

package gps;

import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import org.junit.Test;

import static gps.SceneObjects.Presence.*;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.*;

public class SceneObjectsTest
{
	private final Client client = mock(Client.class);
	private final WorldView world = mock(WorldView.class);
	private final Scene scene = mock(Scene.class);

	@Test
	public void anUnloadedSceneFloorColumnOrTileLeavesObjectPresenceUnknown()
	{
		int point = WorldPointUtil.packWorldPoint(1, 1, 0);
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		when(client.getTopLevelWorldView()).thenReturn(world);
		when(world.getSizeX()).thenReturn(16);
		when(world.getSizeY()).thenReturn(16);
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		when(world.getScene()).thenReturn(scene);
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		Tile[][][] tiles = new Tile[1][][];
		when(scene.getTiles()).thenReturn(tiles);
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		tiles[0] = new Tile[2][];
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		tiles[0][1] = new Tile[1];
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		tiles[0][1] = new Tile[2];
		assertEquals(OUT_OF_SCENE, SceneObjects.presence(client, point, 42));
		Tile tile = mock(Tile.class);
		tiles[0][1][1] = tile;
		assertEquals(ABSENT, SceneObjects.presence(client, point, 42));
		WallObject wall = mock(WallObject.class);
		when(wall.getId()).thenReturn(42);
		when(tile.getWallObject()).thenReturn(wall);
		assertEquals(PRESENT, SceneObjects.presence(client, point, 42));
	}

	@Test
	public void allInstanceCopiesAreCheckedWhenACopyIsMissingOrEmpty()
	{
		when(client.getTopLevelWorldView()).thenReturn(world);
		when(world.getScene()).thenReturn(scene);
		when(world.isInstance()).thenReturn(true);
		when(world.getSizeX()).thenReturn(16);
		when(world.getSizeY()).thenReturn(8);
		int template = (12 << 14) | (25 << 3);
		when(world.getInstanceTemplateChunks()).thenReturn(new int[][][]{{{template}, {template}}});
		int point = WorldPointUtil.packWorldPoint(100, 200, 0);
		Tile[][][] tiles = new Tile[1][16][];
		when(scene.getTiles()).thenReturn(tiles);
		Tile second = mock(Tile.class);
		tiles[0][12] = new Tile[]{second};
		assertEquals(ABSENT, SceneObjects.presence(client, point, 42));
		GameObject object = mock(GameObject.class);
		when(object.getId()).thenReturn(42);
		when(second.getGameObjects()).thenReturn(new GameObject[]{object});
		assertEquals(PRESENT, SceneObjects.presence(client, point, 42));
		tiles[0][4] = new Tile[]{mock(Tile.class)};
		assertEquals(PRESENT, SceneObjects.presence(client, point, 42));
	}
}

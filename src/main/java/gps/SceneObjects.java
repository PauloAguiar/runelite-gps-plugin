package gps;

import net.runelite.api.*;
import java.util.function.Consumer;
import net.runelite.api.coords.*;

/**
 * Live-scene object queries shared by the overlays, mainly the "is this door still closed"
 * check: a door is closed exactly while its closed-variant object id stands on the tile, and
 * opening it swaps the object out, so presence is the whole test.
 */
public class SceneObjects {
    /**
     * Scene knowledge about an object id on a tile: standing there, verified absent (the tile is
     * loaded and the object isn't on it — for a door's closed variant that means it stands open),
     * or unknowable because the tile isn't in the loaded scene.
     */
    public enum Presence {
        PRESENT,
        ABSENT,
        OUT_OF_SCENE
    }

    /**
     * Whether an object with this id currently stands on the tile (wall objects cover doors;
     * gates and double doors can be game objects). Only tiles inside the loaded scene can
     * match — which is fine for hints, they matter when the player is close enough to see the
     * object.
     */
    public static boolean objectPresent(Client client, int packedLocation, int objectId) {
        return presence(client, packedLocation, objectId) == Presence.PRESENT;
    }

    static Tile[][][] tiles(WorldView view) {
        Scene scene = view == null ? null : view.getScene();
        return scene == null ? null : scene.getTiles();
    }

    static Tile[][] floor(WorldView view, int plane) {
        Tile[][][] tiles = tiles(view);
        return tiles == null || plane < 0 || plane >= tiles.length ? null : tiles[plane];
    }

    /** A loading scene may provide a ragged floor before all columns and tiles arrive. */
    static Tile tile(Tile[][] floor, int x, int y) {
        if (floor == null || x < 0 || x >= floor.length) return null;
        Tile[] column = floor[x];
        return column == null || y < 0 || y >= column.length ? null : column[y];
    }

    static void visitFloor(Tile[][] floor, Consumer<TileObject> visitor) {
        if (floor != null) for (Tile[] column : floor)
            if (column != null) for (Tile tile : column) visit(tile, visitor);
    }

    static void visit(Tile tile, Consumer<TileObject> visitor) {
        if (tile == null) return;
        if (tile.getDecorativeObject() != null) visitor.accept(tile.getDecorativeObject());
        if (tile.getWallObject() != null) visitor.accept(tile.getWallObject());
        if (tile.getGroundObject() != null) visitor.accept(tile.getGroundObject());
        GameObject[] objects = tile.getGameObjects();
        if (objects != null) for (GameObject object : objects) if (object != null) visitor.accept(object);
    }

    static boolean hasGameObject(Tile tile, int id) {
        GameObject[] objects = tile == null ? null : tile.getGameObjects();
        if (objects == null) return false;
        for (GameObject object : objects)
            if (object != null && object.getId() == id) return true;
        return false;
    }

    public static Presence presence(Client client, int packedLocation, int objectId) {
        WorldView view = client.getTopLevelWorldView();
        if (view == null) return Presence.OUT_OF_SCENE;
        Tile[][] floor = floor(view, view.getPlane());
        if (floor == null) return Presence.OUT_OF_SCENE;
        boolean inScene = false;
        PrimitiveIntList points = WorldPointUtil.toLocalInstance(client, packedLocation);
        for (int i = 0; i < points.size(); i++) {
            LocalPoint lp = WorldPointUtil.toLocalPoint(client, points.get(i));
            if (lp == null) continue;
            Tile tile = tile(floor, lp.getSceneX(), lp.getSceneY());
            if (tile == null) continue;
            inScene = true;
            WallObject wall = tile.getWallObject();
            if (wall != null && wall.getId() == objectId) return Presence.PRESENT;
            if (hasGameObject(tile, objectId)) return Presence.PRESENT;
        }
        return inScene ? Presence.ABSENT : Presence.OUT_OF_SCENE;
    }
}

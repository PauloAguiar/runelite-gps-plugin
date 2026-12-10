package gps;

import java.util.List;
import net.runelite.api.Client;
import net.runelite.client.ui.overlay.*;
import gps.pathfinder.PathStep;
import gps.transport.Transport;

import static gps.WorldPointUtil.*;

/** The GPS layers drawn at game coordinates, independent of RuneLite's movable panel layout. */
abstract class GpsOverlay extends Overlay {
    final Client client;
    final ShortestPathPlugin plugin;

    GpsOverlay(Client client, ShortestPathPlugin plugin, OverlayLayer layer, float priority) {
        this.client = client;
        this.plugin = plugin;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(layer);
        setPriority(priority);
    }

    static String transportHint(Iterable<Transport> transports, String houseExit) {
        for (var transport : transports) {
            String info = transport.getDisplayInfo();
            if (info != null && !info.isEmpty()) return withExit(info, houseExit);
        }
        return null;
    }

    static String withExit(String info, String exit) { return exit == null ? info : info + " (Exit: " + exit + ")"; }

    static boolean unusedTarget(List<PathStep> path, int target) {
        return !path.isEmpty() && path.get(path.size() - 1).getPackedPosition() != target;
    }

    static boolean directionChanges(int previous, int current, int next) {
        int dx1 = unpackWorldX(current) - unpackWorldX(previous);
        int dy1 = unpackWorldY(current) - unpackWorldY(previous);
        int dx2 = unpackWorldX(next) - unpackWorldX(current);
        int dy2 = unpackWorldY(next) - unpackWorldY(current);
        return dx1 != dx2 || dy1 != dy2;
    }
}

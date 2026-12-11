package gps;

import java.io.*;
import java.util.*;
import java.util.stream.Collectors;
import net.runelite.api.Client;

import static gps.transport.parser.TsvParser.resourceRows;

/**
 * The game's boat-location registry: SAILING_BOAT_N_PORT varbit values joined to this
 * plugin's mooring tiles (shipped sailing-ports.tsv, ids adapted from the 'Dude, Where's
 * My Boat?' hub plugin). A port may span several moorings; the first is the primary
 * (teleport landing) berth. Special values: 254 = capsized, 255 = bottled — no mooring.
 */
public final class SailingPorts {
    public static final int PORT_CAPSIZED = 254;
    public static final int PORT_BOTTLED = 255;

    /** The per-boat fields used by both the berth display and the route planner. */
    public static final class BoatSlot {
        public static final List<BoatSlot> ALL = resourceRows("/sailing-boat-slots.tsv").stream()
            .map(BoatSlot::new).collect(Collectors.toUnmodifiableList());
        static final Set<Integer> TRACKED = ALL.stream().flatMapToInt(slot -> Arrays.stream(slot.fields))
            .boxed().collect(Collectors.toUnmodifiableSet());

        final int number;
        private final int[] fields;

        private BoatSlot(String[] row) {
            number = Integer.parseInt(row[0]);
            fields = Arrays.stream(row, 1, row.length).mapToInt(Integer::parseInt).toArray();
        }

        // The owned varbit alone is unreliable (Where's My Boat's field lesson); a set name
        // descriptor (name part 1) also proves ownership, and covers Port Sarim's port id 0.
        public boolean owned(Client client) { return client.getVarbitValue(fields[0]) > 0 || namePart(client, 1) > 0; }

        public int port(Client client) { return client.getVarbitValue(fields[1]); }

        int namePart(Client client, int part) { return client.getVarbitValue(fields[2 + part]); }

        BoatHull hull(Client client) { return BoatHull.fromVarbit(client.getVarbitValue(fields[5])); }
    }

    private static final SailingPorts PORTS = new SailingPorts();

    private final Map<Integer, String> names = new HashMap<>();
    /** Packed mooring land tiles per port id; first entry is the primary berth. */
    private final Map<Integer, List<Integer>> moorings = new HashMap<>();

    private SailingPorts() {
        try (InputStream in = SailingPorts.class.getResourceAsStream("/sailing-ports.tsv");
            Scanner scanner = new Scanner(in, "UTF-8")) {
            while (scanner.hasNextLine()) {
                String[] fields = scanner.nextLine().split("\t");
                if (fields.length < 4 || fields[0].startsWith("#") || "portId".equals(fields[0])) continue;
                int id = Integer.parseInt(fields[0]);
                names.putIfAbsent(id, fields[1].trim());
                moorings.computeIfAbsent(id, k -> new ArrayList<>()).add(WorldPointUtil.packWorldPoint(
                    Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), 0));
            }
        }
        catch (IOException | RuntimeException e) {
            // A missing registry only disables boat-location awareness, never routing.
        }
    }

    /** Packed mooring land tiles of the port, empty for capsized/bottled/unknown ids. */
    public static List<Integer> portMoorings(int portId) { return PORTS.moorings.getOrDefault(portId, List.of()); }

    /** Display name for a port id; capsized/bottled and unknown ids get honest fallbacks. */
    public static String portName(int portId) {
        if (portId == PORT_CAPSIZED) return "capsized";
        if (portId == PORT_BOTTLED) return "in a bottle";
        return PORTS.names.getOrDefault(portId, "port " + portId);
    }
}

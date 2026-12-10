package gps;

import gps.pathfinder.*;
import java.io.*;
import java.nio.charset.*;
import java.util.*;
import java.util.function.*;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import gps.transport.*;
import net.runelite.api.coords.WorldArea;
import static gps.transport.parser.TsvParser.forEachResourceRow;

import static gps.WorldPointUtil.packWorldPoint;
import static gps.WorldPointUtil.unpackWorldPlane;
import static gps.WorldPointUtil.unpackWorldX;
import static gps.WorldPointUtil.unpackWorldY;
import static gps.transport.TransportType.*;

/**
 * The GPS search index: named places and curated amenities (bank, altar, water source,
 * furnace, ...) a player can navigate to by name or as "nearest X". The bulk is a bundled
 * resource dumped from the cache (destinations.tsv); fairy rings and spirit trees are added
 * from the live transport data because their world objects carry no name in the cache.
 */
@Slf4j public final class Destinations {
    private static final String RESOURCE_PATH = "/destinations.tsv";
    // Hand-curated additions (agility courses, skilling spots) kept OUT of the machine-dumped
    // resource above, so regenerating the dump never erases them.
    private static final String CURATED_PATH = "/destinations-curated.tsv";
    // Locations imported from the OSRS wiki's infobox map pins (see WikiLocationDumperTest):
    // searchable places that have no in-game world-map label, deduplicated against the above.
    private static final String WIKI_PATH = "/destinations-wiki.tsv";

    /**
     * One searchable destination: a category, a display name, a representative packed world tile,
     * and every target tile it stands for (one for a place; all access tiles for a named amenity
     * such as "Falador Bank", which routes to the nearest of its booths).
     */
    public static final class Entry {
        public final String category;
        public final String name;
        public final int packedPosition;
        public final Set<Integer> tiles;
        /** The "Nearest X" option a query row was synthesized from; null for ordinary entries. */
        public final NearestOption nearest;

        Entry(String category, String name, int packedPosition) { this(category, name, packedPosition, null, null); }

        Entry(String category, String name, int packedPosition, Set<Integer> tiles, NearestOption nearest) {
            this.category = category;
            this.name = name;
            this.packedPosition = packedPosition;
            this.tiles = tiles != null ? tiles : (packedPosition == WorldPointUtil.UNDEFINED ? Set.of() : Set.of(packedPosition));
            this.nearest = nearest;
        }
    }

    /** Categories the name search lists as-is (one tile each). */
    private static final Set<String> NAMED_CATEGORIES = Set.of(
        "place", "landmark", "dungeon", "minigame", "training", "fairy_ring", "spirit_tree");
    /** Amenity categories the name search groups by site name (plan step N11). */
    private static final Set<String> AMENITY_CATEGORIES = Set.of(
        "bank", "altar", "spellbook_altar", "water", "furnace", "anvil", "range", "spinning_wheel", "pottery");

    /** A "nearest X" amenity category offered as a quick option: its id and its display label. */
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE) public static final class NearestOption {
        public final String id;
        public final String label;

    }

    /**
     * The amenity categories offered as "nearest X" options, in display order. Picking one routes
     * to ALL tiles of that category at once — the alternative-routes engine then ranks the shortest
     * paths (using available teleports), which may lead to different sites.
     */
    public static final List<NearestOption> NEAREST_OPTIONS = List.of(new NearestOption("bank", "Bank"),
        new NearestOption("bank_round_trip", "Bank (and back)"),
        new NearestOption("altar", "Altar"),
        new NearestOption("water", "Water source"),
        new NearestOption("furnace", "Furnace"),
        new NearestOption("anvil", "Anvil"),
        new NearestOption("range", "Cooking range"),
        new NearestOption("spinning_wheel", "Spinning wheel"),
        new NearestOption("pottery", "Potter's wheel"),
        new NearestOption("fairy_ring", "Fairy ring"),
        new NearestOption("spirit_tree", "Spirit tree"));

    /** The named places (cities/towns/landmarks) from the bundled resource. */
    public static List<Entry> places() {
        List<Entry> places = new ArrayList<>();
        for (var entry : resourceEntries()) {
            if ("place".equals(entry.category)) places.add(entry);
        }
        return places;
    }

    /**
     * The entries offered by the name search: named places, landmarks, dungeons, minigames and
     * training spots as they are, fairy rings and spirit trees by their code, and every amenity
     * site ONCE under its name with all of its access tiles ("Falador Bank" is one entry whose
     * route ends at whichever booth is nearest). Before plan step N11 amenities were left out and
     * "Falador bank" found nothing.
     */
    public static List<Entry> searchable(PrimitiveIntHashMap<Transport[]> transports) {
        List<Entry> out = new ArrayList<>();
        Map<String, Entry> amenityFirst = new LinkedHashMap<>();
        Map<String, List<Integer>> amenityTiles = new HashMap<>();
        for (var entry : all(transports)) {
            if (NAMED_CATEGORIES.contains(entry.category)) out.add(entry);
            else if (AMENITY_CATEGORIES.contains(entry.category)) {
                String key = entry.category + "\t" + entry.name;
                amenityFirst.putIfAbsent(key, entry);
                amenityTiles.computeIfAbsent(key, k -> new ArrayList<>()).add(entry.packedPosition);
            }
        }
        for (var grouped : amenityFirst.entrySet()) {
            Entry first = grouped.getValue();
            out.add(new Entry(first.category, first.name, first.packedPosition, Set.copyOf(amenityTiles.get(grouped.getKey())), null));
        }
        return out;
    }

    /**
     * The "nearest X" option a query asks for: a leading "nearest" followed by an option's label
     * or id ("nearest altar", "nearest bank and back"), or a bare category word ("bank"). Null for
     * anything else, including named searches ("falador bank").
     */
    public static NearestOption parseNearest(String query) {
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
        String rest = q.startsWith("nearest ") ? q.substring("nearest ".length()).trim() : q;
        if (rest.isEmpty()) return null;
        for (var option : NEAREST_OPTIONS) {
            String label = option.label.toLowerCase(Locale.ROOT);
            if (rest.equals(option.id.replace('_', ' ')) || rest.equals(label) || rest.equals(label.replace("(", "").replace(")", "")))
                return option;
        }
        return null;
    }

    /** A category as the panel names it ("range" is "Cooking range"); title-cased otherwise. */
    public static String categoryLabel(String category) {
        for (var option : NEAREST_OPTIONS) {
            if (option.id.equals(category)) return option.label;
        }
        String words = category.replace('_', ' ');
        return words.isEmpty() ? words : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    /**
     * Every target tile of an amenity category — the target set for its "nearest X" search. The
     * bundled rows ARE the access tiles: the dump emits, per amenity, the perimeter tiles whose
     * shared edge with the object carries no wall (the collision map can't make that distinction
     * at runtime — walls and object-filled neighbours clear the same edge bits — so a blind 3x3
     * perimeter let "nearest water source" routes end one tile across a wall, OUTSIDE the
     * building the trough stands in). Tiles occupied by other objects are harmless: never
     * settled. Fairy rings and spirit trees come from the live transport data; their origins are
     * the standing tiles themselves.
     */
    public static Set<Integer> tilesForCategory(String category, PrimitiveIntHashMap<Transport[]> transports) {
        // The round-trip variant targets the same sites; the routing mode differs, not the tiles.
        String effective = "bank_round_trip".equals(category) ? "bank" : category;
        Set<Integer> tiles = new HashSet<>();
        boolean transportBacked = "fairy_ring".equals(effective) || "spirit_tree".equals(effective);
        for (var entry : transportBacked ? all(transports) : resourceEntries()) {
            if (effective.equals(entry.category)) tiles.add(entry.packedPosition);
        }
        return tiles;
    }

    /**
     * The target set for an arbitrary single tile (a map pin, a Quest Helper NPC tile): the tile
     * itself when it's walkable — exact semantics preserved — otherwise the tile plus the nearest
     * ring of walkable tiles around it (radius up to {@code MAX_WALKABLE_RING}). A pin dropped on a
     * fence, a piece of furniture or an NPC's own tile can never be settled by the search, which
     * otherwise explores the entire map and falls back to a closest-tile path (the same pathology
     * the amenity perimeter fixes). If no walkable tile exists within range (a pin mid-pond), the
     * original tile is returned alone and the search keeps the old closest-tile behaviour.
     */
    public static Set<Integer> walkableTargets(CollisionMap map, int packed) {
        return walkableTargets(map, packed, null);
    }

    /**
     * As above, but when {@code transportOrigin} is given and the blocked tile has a known
     * transport ORIGIN within range, the origin tiles alone become the target set. A Quest
     * Helper target on a cave's footprint would otherwise expand to whichever adjacent tile
     * the route approaches first — including the BACK of the cave (captured at Trollheim's
     * Troll Stronghold entrance: routed behind the mouth, then the game walked the long way
     * around). The mapped transport's origin tile is, by definition, the interactable side.
     */
    public static Set<Integer> walkableTargets(CollisionMap map, int packed, IntPredicate transportOrigin) {
        packed = remapTemplateOnlyZones(packed);
        Set<Integer> land = walkableLandTargets(map, packed, transportOrigin);
        // A pin on SAILABLE water is a sea destination (a wreck, a fishing spot, an ocean
        // label): the water tile itself stays in the target set - aboard, the sea legs settle
        // it exactly (seaLegTransports + wet arrival) - alongside the land ring, which serves
        // the same pin on foot. Dropping the water tile disarmed the entire boat route: the
        // search only ever saw the shore (capture 20260827-220818).
        if (SailingSea.isSailable(packed) && !land.contains(packed)) {
            Set<Integer> both = new HashSet<>(land);
            both.add(packed);
            return both;
        }
        return land;
    }

    private static Set<Integer> walkableLandTargets(CollisionMap map, int packed, IntPredicate transportOrigin) {
        int x = unpackWorldX(packed);
        int y = unpackWorldY(packed);
        int plane = unpackWorldPlane(packed);
        if (map == null || !map.isBlocked(x, y, plane)) return Set.of(packed);
        // Any mapped approach outranks a plain walkable tile, even on a later ring.
        Set<Integer> nearest = null;
        for (int radius = 1; radius <= MAX_WALKABLE_RING; radius++) {
            Set<Integer> origins = new HashSet<>();
            Set<Integer> ring = new HashSet<>();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -radius; dy <= radius; dy++) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) != radius || map.isBlocked(x + dx, y + dy, plane)) continue;
                    int tile = packWorldPoint(x + dx, y + dy, plane);
                    if (nearest == null) ring.add(tile);
                    if (transportOrigin != null && transportOrigin.test(tile)) origins.add(tile);
                }
            }
            if (!origins.isEmpty()) return origins;
            if (nearest == null && !ring.isEmpty()) {
                nearest = ring;
                nearest.add(packed);
                if (transportOrigin == null) return nearest;
            }
        }
        return nearest == null ? Set.of(packed) : nearest;
    }

    private static final int MAX_WALKABLE_RING = 5;

    /** Both tables use inclusive tile bounds on one plane. Only remaps carry an anchor tile. */
    @RequiredArgsConstructor private static final class Zone {
        final WorldArea area;
        final int anchor;

        boolean contains(int packed) { return WorldPointUtil.distanceToArea(packed, area) == 0; }
    }

    private static final class Zones {
        static final List<Zone> REMAPS = loadZones("/destination-remaps.tsv", true);
        static final List<Zone> EXCLUSIONS = loadZones(EXCLUSIONS_PATH, false);
    }

    /**
     * Some map areas are pure scenery: instance templates visible from outside (Iban's Temple
     * interior), display-only floors. A player can never stand there, so a destination inside
     * one — a clue step, a Quest Helper tile, a curious map pin — would either error as
     * unreachable or route to fake geometry. Those targets snap to the zone's anchor: the
     * nearest known-good tile, usually the entrance. The same rows send an NPC talked to from
     * the boat (Meaty Aura Logist, the weather troll) to the water beside her, which the sea
     * legs sail to. Data: destination-remaps.tsv.
     */
    static int remapTemplateOnlyZones(int packed) {
        for (var zone : Zones.REMAPS) if (zone.contains(packed)) return zone.anchor;
        return packed;
    }

    private static List<Zone> loadZones(String path, boolean hasAnchor) {
        List<Zone> zones = new ArrayList<>();
        try (InputStream in = Destinations.class.getResourceAsStream(path)) {
            if (in == null) return zones;
            try (var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] fields = line.split("\t");
                    if (fields.length < (hasAnchor ? 9 : 5)) continue;
                    try {
                        int[] coords = new int[hasAnchor ? 8 : 5];
                        for (int i = 0; i < coords.length; i++) coords[i] = Integer.parseInt(fields[i].trim());
                        var area = new WorldArea(coords[0], coords[1], coords[2] - coords[0] + 1, coords[3] - coords[1] + 1, coords[4]);
                        zones.add(new Zone(area, hasAnchor ? packWorldPoint(coords[5], coords[6], coords[7]) : WorldPointUtil.UNDEFINED));
                    }
                    catch (NumberFormatException e) {
                        log.warn("Skipping malformed zone in {}: {}", path, line);
                    }
                }
            }
        }
        catch (IOException e) {
            log.warn("Could not read destination zones from {}", path, e);
        }
        return zones;
    }

    private static volatile List<Entry> resourceEntries;

    /** The static place + amenity entries from the bundled resource (loaded once). */
    public static List<Entry> resourceEntries() {
        List<Entry> snapshot = resourceEntries;
        if (snapshot == null) {
            synchronized (Destinations.class) {
                snapshot = resourceEntries;
                if (snapshot == null) {
                    snapshot = load();
                    resourceEntries = snapshot;
                }
            }
        }
        return snapshot;
    }

    /**
     * The static entries plus destinations derived from the live transport data: one per fairy ring
     * and spirit tree (deduplicated by origin — these objects have no cache name, so they're named by
     * their transport display info like "Fairy ring AIQ"), and one per minigame (deduplicated by name,
     * placed at the minigame's teleport destination and named from its display info, e.g. "Castle Wars").
     */
    public static List<Entry> all(PrimitiveIntHashMap<Transport[]> transports) {
        List<Entry> entries = new ArrayList<>(resourceEntries());
        if (transports == null) return entries;
        var seen = new PrimitiveIntList();
        // Seed with the bundled minigame entries (curated rows), so a transport-derived duplicate
        // of the same minigame isn't added twice.
        Set<String> seenMinigames = new HashSet<>();
        for (var entry : entries) {
            if ("minigame".equals(entry.category)) seenMinigames.add(entry.name.toLowerCase(Locale.ROOT));
        }
        for (int key : transports.keys()) {
            Transport[] set = transports.get(key);
            if (set == null) continue;
            for (var transport : set) {
                TransportType type = transport.getType();
                if (type == FAIRY_RING || type == SPIRIT_TREE) {
                    int origin = transport.getOrigin();
                    if (origin == Transport.UNDEFINED_ORIGIN || seen.contains(origin)) continue;
                    seen.add(origin);
                    String label = type == FAIRY_RING ? "Fairy ring" : "Spirit tree";
                    String info = transport.getDisplayInfo();
                    String name = info != null && !info.isEmpty() ? label + " " + info : label;
                    entries.add(new Entry(type == FAIRY_RING ? "fairy_ring" : "spirit_tree", name, origin));
                }
                else if (type == TELEPORTATION_MINIGAME) {
                    int destination = transport.getDestination();
                    String name = minigameName(transport.getDisplayInfo());
                    if (destination == WorldPointUtil.UNDEFINED || !seenMinigames.add(name.toLowerCase(Locale.ROOT)))
                        continue;
                    entries.add(new Entry("minigame", name, destination));
                }
            }
        }
        return entries;
    }

    /**
     * A clean minigame label from a minigame-teleport's display info: drops the "Minigame Teleport"
     * boilerplate and the numbered-variant prefix, e.g. "Castle Wars Minigame Teleport" -&gt;
     * "Castle Wars", and "Rat Pits Minigame Teleport: 1. Ardougne" -&gt; "Rat Pits: Ardougne".
     */
    private static String minigameName(String info) {
        if (info == null || info.isEmpty()) return "Minigame";
        String name = info.replace("Minigame Teleport", " ").replaceAll("\\s+", " ").trim();
        name = name.replace(" :", ":").replaceAll(":\\s*\\d+\\.\\s*", ": ");
        return name.trim();
    }

    /** Minigame-only interior boxes (destination-exclusions.tsv): pins inside them are dropped. */
    private static final String EXCLUSIONS_PATH = "/destination-exclusions.tsv";

    /**
     * Whether a destination pin sits inside a minigame-only interior (Trouble Brewing's water
     * sources): such amenities serve the activity, not overworld routing, so the pin is dropped
     * from search, amenity sets and the reachability audits alike (field call 2026-08-27:
     * "there is no point in routing to it").
     */
    static boolean insideExcludedZone(int packed) {
        for (var zone : Zones.EXCLUSIONS) if (zone.contains(packed)) return true;
        return false;
    }

    private static List<Entry> load() {
        List<Entry> entries = loadResource(RESOURCE_PATH);
        entries.addAll(loadResource(CURATED_PATH));
        entries.addAll(loadResource(WIKI_PATH));
        entries.removeIf(entry -> insideExcludedZone(entry.packedPosition));
        // Entries inside a template-only/minigame-arena remap zone adopt their anchor at load,
        // so search results and the reachability audits both see the real-world stand-in
        // ("Pest Control" lands on the Void outpost, not inside the lander-only arena).
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            int remapped = remapTemplateOnlyZones(entry.packedPosition);
            if (remapped != entry.packedPosition) entries.set(i, new Entry(entry.category, entry.name, remapped));
        }
        return entries;
    }

    private static List<Entry> loadResource(String path) {
        List<Entry> entries = new ArrayList<>();
        try {
            forEachResourceRow(path, fields -> {
                if (fields.length < 5) return;
                try {
                    int packed = packWorldPoint(Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), Integer.parseInt(fields[4]));
                    entries.add(new Entry(fields[0], fields[1], packed));
                }
                catch (NumberFormatException e) {
                    log.warn("Skipping malformed destination in {}: {}", path, Arrays.toString(fields));
                }
            });
        }
        catch (IOException e) {
            log.error("Failed to load destinations from {}", path, e);
        }
        return entries;
    }

    /**
     * The target set for destinations another plugin sends. Quest Helper often targets an NPC's
     * or object's own tile, which is not walkable: a search targeting only it exhausts the
     * entire map and ends "closest tile" (captured: ~880 ms per search), so each tile expands to
     * its walkable ring like a manual pin. When any expanded tile is a mapped transport ORIGIN
     * (Quest Helper caves, stairs), that origin IS the interactable side: the rest is dropped,
     * or the search ends wherever the approach is cheapest, including BEHIND the object
     * (captured at the Troll Stronghold south cave).
     */
    public static Set<Integer> externalTargets(Set<Integer> targets, CollisionMap map, IntPredicate transportOrigin) {
        Set<Integer> ends = new HashSet<>();
        for (int target : targets) ends.addAll(walkableTargets(map, target, transportOrigin));
        if (transportOrigin == null) return ends;
        Set<Integer> origins = new HashSet<>();
        for (int end : ends) {
            if (transportOrigin.test(end)) origins.add(end);
        }
        return origins.isEmpty() ? ends : origins;
    }
}

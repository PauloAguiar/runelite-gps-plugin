package gps.leagues;

import gps.pathfinder.*;
import java.io.*;
import static gps.transport.parser.TsvParser.forEachResourceRow;
import java.util.*;

import lombok.extern.slf4j.Slf4j;
import gps.*;

/**
 * Resolves a packed world point to its {@link LeagueRegion} for the Demonic
 * Pacts League.
 *
 * <p>
 * Mirrors the static-utility shape of
 * {@link WildernessChecker}. The mapping is keyed by
 * OSRS map region id (a 64x64-tile chunk identifier matching
 * {@code WorldPoint.getRegionID()}: {@code (x >> 6) << 8 | (y >> 6)}) and
 * loaded from {@code /leagues/regions.tsv} on first access.
 * </p>
 *
 * <p>
 * Tiles whose region id is absent from the mapping fall back to
 * {@link LeagueRegion#NEUTRAL}. This is deliberate: it covers instances and
 * dynamic regions (POH, raids, dungeon entrances) which are universally
 * accessible during the league regardless of unlocked areas.
 * </p>
 */
@Slf4j public class LeagueRegionChecker {
    private static final String RESOURCE_PATH = "/leagues/regions.tsv";

    private static volatile Map<Integer, LeagueRegion> regionsById = loadFromResource();

    /**
     * Returns the league region containing the supplied packed world point.
     * Never returns {@code null}; unmapped tiles resolve to
     * {@link LeagueRegion#NEUTRAL}.
     */
    public static LeagueRegion getRegion(int packedPoint) {
        int x = WorldPointUtil.unpackWorldX(packedPoint);
        int y = WorldPointUtil.unpackWorldY(packedPoint);
        int regionId = ((x >> 6) << 8) | (y >> 6);
        return regionsById.getOrDefault(regionId, LeagueRegion.NEUTRAL);
    }

    /**
     * Convenience predicate for the always-blocked region.
     */
    public static boolean isInMisthalin(int packedPoint) { return getRegion(packedPoint) == LeagueRegion.MISTHALIN; }

    /** Replaces the map for tests. A null value restores the packaged map. */
    static void reload(String tsv) {
        if (tsv == null) {
            regionsById = loadFromResource();
            return;
        }
        Map<Integer, LeagueRegion> result = new HashMap<>();
        for (String line : tsv.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) addRegion(result, trimmed.split("\\s+", 2));
        }
        regionsById = result;
    }

    private static Map<Integer, LeagueRegion> loadFromResource() {
        Map<Integer, LeagueRegion> result = new HashMap<>();
        try {
            forEachResourceRow(RESOURCE_PATH, false, row -> addRegion(result, row));
        }
        catch (IOException e) {
            log.error("Failed to load league regions from {}", RESOURCE_PATH, e);
            return Map.of();
        }
        return result;
    }

    private static void addRegion(Map<Integer, LeagueRegion> regions, String[] row) {
        if (row.length == 2) {
            try {
                regions.put(Integer.parseInt(row[0]), LeagueRegion.valueOf(row[1]));
                return;
            }
            catch (IllegalArgumentException ignored) {
                // Unknown region or nonnumeric map id.
            }
        }
        log.warn("Skipping malformed league region row {}", Arrays.toString(row));
    }
}

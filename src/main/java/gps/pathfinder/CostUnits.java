package gps.pathfinder;

/** Half-ticks of travel time. Ranking weights use the same scale and apply only to the score. */
public final class CostUnits {
    /** Cost units per game tick: one tick of transport travel time = two run-tiles of walking. */
    public static final int UNITS_PER_TICK = 2;
    /** Wall-clock seconds per cost unit (a 0.6s game tick covers 2 run-tiles). */
    public static final double SECONDS_PER_UNIT = 0.3;

    /** Time to open the bank, withdraw supplies, and close it, independent of bank preference. */
    public static final int BANK_WITHDRAW = 15;

    /** Converts a duration in game ticks to cost units. */
    public static int fromTicks(int ticks) { return UNITS_PER_TICK * ticks; }

}

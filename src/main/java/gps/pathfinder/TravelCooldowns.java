package gps.pathfinder;

import gps.WorldPointUtil;
import gps.transport.Transport;
import gps.transport.parser.VarCheckType;
import gps.transport.parser.VarRequirement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reuse the game's cooldown ID across destinations, on either leg of a route. */
public final class TravelCooldowns {
    private final Map<Integer, Long> readyAt = new HashMap<>();
    private long elapsed;

    public TravelCooldowns(TravelCooldowns earlier, List<PathStep> path) {
        if (earlier != null) {
            readyAt.putAll(earlier.readyAt);
            elapsed = earlier.elapsed;
        }
        for (int i = 1; i < path.size(); i++) {
            PathStep step = path.get(i);
            Transport row = step.getTransport();
            if (row == null) {
                // Do not count routing weights, time spent banking, or unknown connectors as travel.
                if (step.isWalking() && WorldPointUtil.distanceBetween(path.get(i - 1).getPackedPosition(), step.getPackedPosition()) == 1)
                    elapsed++;
                continue;
            }
            elapsed += CostUnits.fromTicks(row.getDuration());
            VarRequirement gate = timer(row);
            // One minute is 100 game ticks. Start the next timer when the teleport lands.
            if (gate != null) readyAt.put(gate.getId(), elapsed + CostUnits.fromTicks(100 * gate.getValue()));
        }
    }

    static VarRequirement timer(Transport row) {
        for (var gate : row.getVarRequirements())
            if (gate.isVarPlayer() && gate.getCheckType() == VarCheckType.COOLDOWN_MINUTES && gate.getAlternatives() == null) return gate;
        return null;
    }

    boolean ready(VarRequirement timer) { return elapsed >= readyAt.getOrDefault(timer.getId(), 0L); }
}

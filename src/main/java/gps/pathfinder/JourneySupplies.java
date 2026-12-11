package gps.pathfinder;

import gps.RoundTripItems;
import gps.transport.Transport;
import java.util.*;

/** A retry tracks only the resource families that the cheaper unconstrained path overspent.
 * Walks share the parent's balance; identical balances reached by different transports share a label. */
final class JourneySupplies {
    final int categories;
    private final boolean packed;
    private final List<RoundTripItems> balances = new ArrayList<>();
    private final Map<RoundTripItems, Integer> ids = new HashMap<>();
    private final List<Map<Transport, Integer>> transitions = new ArrayList<>();

    JourneySupplies(RoundTripItems start, int categories, boolean packed) {
        this.categories = categories;
        this.packed = packed;
        index(start);
    }

    private int index(RoundTripItems balance) {
        Integer prior = ids.get(balance);
        if (prior != null) return prior;
        int id = balances.size();
        ids.put(balance, id);
        balances.add(balance);
        transitions.add(new IdentityHashMap<>());
        transitions.add(new IdentityHashMap<>());
        return id;
    }

    int after(int state, Transport row, boolean bank) {
        if ((categories & RoundTripItems.category(row)) == 0) return state;
        boolean atBank = bank || packed;
        return transitions.get(2 * state + (atBank ? 1 : 0)).computeIfAbsent(row, key -> {
            var next = new RoundTripItems(balances.get(state));
            return next.debit(key, atBank) ? index(next) : -1;
        });
    }
}

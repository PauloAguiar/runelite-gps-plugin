package gps.transport.requirement;

import java.util.*;

import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Represents all item requirements for a transport.
 * All requirements must be satisfied.
 */
@Getter @EqualsAndHashCode public class TransportItems {
    private final List<ItemRequirement> requirements;

    public TransportItems(List<ItemRequirement> requirements) { this.requirements = List.copyOf(requirements); }

    /**
     * Creates TransportItems from legacy array format for backwards compatibility.
     */
    public TransportItems(int[][] items, int[][] staves, int[][] offhands, int[] quantities) {
        List<ItemRequirement> reqs = new ArrayList<>();
        for (int i = 0; i < items.length; i++) {
            reqs.add(new ItemRequirement(items[i], staves != null && i < staves.length ? staves[i] : new int[0],
                offhands != null && i < offhands.length ? offhands[i] : new int[0],
                quantities[i]));
        }
        this.requirements = Collections.unmodifiableList(reqs);
    }

    /** A single real item must be absent from the character. Slot groups and rune substitutes use other rules. */
    public boolean requiresAbsentItem() {
        if (requirements.size() != 1) return false;
        ItemRequirement req = requirements.get(0);
        return req.getQuantity() == 0 && req.getItemIds() != null && req.getItemIds().length == 1
            && req.getStaffIds() == null && req.getOffhandIds() == null;
    }

    /**
     * Merges two TransportItems, combining all requirements from both.
     * If either is null, returns the other.
     */
    public static TransportItems merge(TransportItems first, TransportItems second) {
        if (first == null) return second;
        if (second == null) return first;
        List<ItemRequirement> merged = new ArrayList<>();
        merged.addAll(first.requirements);
        merged.addAll(second.requirements);
        return new TransportItems(merged);
    }

    /**
     * Gets the number of item requirements.
     */
    public int size() { return requirements.size(); }

    // Array views of the requirements, as the transport gating and the item index read them.
    public int[][] getItems() {
        return requirements.stream().map(ItemRequirement::getItemIds).toArray(int[][]::new);
    }

    public int[][] getStaves() {
        return requirements.stream().map(ItemRequirement::getStaffIds).toArray(int[][]::new);
    }

    public int[][] getOffhands() {
        return requirements.stream().map(ItemRequirement::getOffhandIds).toArray(int[][]::new);
    }

    public int[] getQuantities() {
        return requirements.stream().mapToInt(ItemRequirement::getQuantity).toArray();
    }

    @Override public String toString() {
        return Arrays.deepToString(new Object[]{getItems(), getStaves(), getOffhands(), getQuantities()});
    }
}

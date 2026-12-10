package gps.transport;

import java.util.*;
import java.util.function.*;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import net.runelite.api.*;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.*;
import gps.*;
import gps.pathfinder.*;
import gps.transport.requirement.*;

/**
 * Determines what items need to be picked up from the bank for a given path.
 * This handles transport-specific requirements like the Dramen staff for fairy rings.
 * Multiple transports that connect the same edge are treated as alternatives (OR):
 * if the player can satisfy any one of them, no pickup is needed; otherwise the
 * cheapest single alternative that can be filled from the bank is chosen.
 */
@SuppressWarnings("unused") // Only static methods are used, incorrectly flagged
public final class BankPickupRequirements {
    private static final int[] STAVES = ItemVariations.DRAMEN_STAFF.getIds(),
        STAVES_UNTIL_LUNAR = Arrays.stream(STAVES).filter(id -> id != ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF).toArray();

    /**
     * The staves that open fairy rings for this player, none once the Lumbridge elite diary waives the staff. The
     * Lunar staff counts only past Lunar Diplomacy stage 145, where it is made and the Oneiromancer is given one:
     * until then a finished Lunar staff can't be wielded. Dramen and part-made Lunar staves always work.
     */
    public static int[] fairyRingStaves(Client client) {
        if (client.getVarbitValue(VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE) == 1) return new int[0];
        return client.getVarbitValue(VarbitID.LUNAR_QUEST_MAIN) > 145 ? STAVES : STAVES_UNTIL_LUNAR;
    }

    /** What a bank step must supply: one phrase per edge for the labels, and the bank slots to light. */
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE) public static final class Pickup {
        public final List<String> phrases;
        /** Ids as the bank holds them (a necklace at its charge), not the canonical ids the phrases name. */
        public final Set<Integer> itemIds;

    }

    /**
     * Computes what needs to be picked up from the bank at a given path step: nothing unless
     * {@code pathIndex} is a bank tile, else one pass over the remaining edges.
     *
     * @param client           The game client
     * @param bankItems        The bank's items (live or the snapshot)
     * @param pathfinderConfig The pathfinder config, for fares
     * @param edgeTransports   The transports riding a path edge, as the ROUTE takes it: the config's
     *                         own usable set leaves out exactly the banked rows this exists for
     * @param bankLocations    Set of bank location coordinates
     * @param path             The current path
     * @param pathIndex        The current step index in the path
     */
    public static Pickup compute(Client client, Item[] bankItems, PathfinderConfig pathfinderConfig,
        BiFunction<PathStep, PathStep, Set<Transport>> edgeTransports,
        Set<Integer> bankLocations,
        List<PathStep> path,
        int pathIndex) {

        List<String> requiredItems = new ArrayList<>();
        Set<Integer> itemIds = new LinkedHashSet<>();
        var result = new Pickup(requiredItems, itemIds);

        if (bankItems == null || path == null || pathIndex < 0 || pathIndex >= path.size()) return result;

        // Check if this is a bank step
        int currentPoint = path.get(pathIndex).getPackedPosition();
        if (!bankLocations.contains(currentPoint)) return result;

        // Snapshot bank contents.
        Map<Integer, Integer> bankHas = new HashMap<>();
        addItems(bankHas, bankItems);

        // Map runeId → pouchId for any rune pouch sitting in the bank.
        // Used so computeBankPickups can show "pick up rune pouch" instead of individual runes.
        Map<Integer, Integer> bankPouchRunes = buildBankPouchRunes(client, bankHas);

        // Snapshot what the player already has on them (inventory + equipment + rune pouch in hand).
        Map<Integer, Integer> playerHas = collectPlayerItems(client);

        // Each entry is one edge's pickup phrase, e.g. "Air rune (3), Law rune or Varrock teleport".
        // A LinkedHashSet preserves order while deduplicating identical phrases across edges.
        var phrases = new LinkedHashSet<String>();
        boolean usesFairyRing = false;

        // Walk each edge in the remaining path and collect alternative transports per edge.
        for (int i = pathIndex; i < path.size() - 1; i++) {
            Set<Transport> edgeAlternatives = edgeTransports.apply(path.get(i), path.get(i + 1));
            if (edgeAlternatives.isEmpty()) continue;

            // Fairy rings handled once globally via the staff requirement below.
            List<Transport> nonFairy = new ArrayList<>();
            for (var t : edgeAlternatives) {
                if (TransportType.FAIRY_RING.equals(t.getType())) usesFairyRing = true;
                else nonFairy.add(t);
            }
            if (nonFairy.isEmpty() || nonFairy.stream().anyMatch(t -> transportSatisfiedBy(t, playerHas, pathfinderConfig.farePercent(t))
                || (TransportType.CANOE.equals(t.getType()) && pathfinderConfig.isCanoeAxeStored()))) continue;

            // Otherwise, surface every alternative the bank can fully supply, joined, bankPouchRunes by " or ".
            // Deduplicate alternatives that resolve to the exact same set of bank items.
            var altStrings = new LinkedHashSet<String>();
            for (var t : nonFairy) {
                Map<Integer, Long> pickups = computeBankPickups(t, playerHas, bankHas, bankPouchRunes,
                    pathfinderConfig.farePercent(t), itemIds);
                if (pickups == null || pickups.isEmpty()) {
                    continue; // bank can't satisfy this alternative
                }
                altStrings.add(formatPickups(client, pickups));
            }
            if (altStrings.isEmpty()) continue;
            phrases.add(String.join(" or ", altStrings));
        }

        // Fairy ring staff (Dramen / Lunar) is a single OR requirement across the whole trip.
        // Not needed if the Lumbridge Elite diary is complete.
        int[] staffIds = fairyRingStaves(client);
        if (usesFairyRing && staffIds.length > 0) {
            if (!hasAnyItem(playerHas, staffIds, 1)) {
                int foundId = firstAvailableId(bankHas, staffIds, 1);
                if (foundId != -1) {
                    Map<Integer, Long> single = new LinkedHashMap<>();
                    single.put(foundId, 1L);
                    phrases.add(formatPickups(client, single));
                    itemIds.add(foundId);
                }
            }
        }

        requiredItems.addAll(phrases);
        return result;
    }

    /**
     * Formats a pickup map (item id → quantity) as a comma-separated, human-readable string.
     */
    private static String formatPickups(Client client, Map<Integer, Long> pickups) {
        List<String> parts = new ArrayList<>(pickups.size());
        for (var entry : pickups.entrySet()) {
            int itemId = entry.getKey();
            long qty = entry.getValue();
            String itemName = client.getItemDefinition(itemId).getName();
            if (itemName == null || itemName.isEmpty() || "null".equals(itemName)) itemName = "Unknown item";
            boolean isCurrency = PathfinderConfig.CURRENCIES.contains(itemId);
            if (isCurrency) {
                if (qty > 1) itemName += " (" + String.format("%,d", qty) + ")";
            }
            else itemName = qty + " " + itemName;
            parts.add(itemName);
        }
        return String.join(", ", parts);
    }

    /**
     * Returns true if the player has at least {@code requiredQty} of any id in {@code itemIds}
     * across inventory/equipment/rune-pouch.
     */
    private static boolean hasAnyItem(Map<Integer, Integer> playerHas, int[] itemIds, int requiredQty) {
        return firstAvailableId(playerHas, itemIds, requiredQty) != -1;
    }

    /**
     * Returns the item ID from {@code itemIds} present in the bank with at least
     * {@code requiredQty}, or -1 if none qualifies.
     */
    private static int firstAvailableId(Map<Integer, Integer> available, int[] itemIds, int requiredQty) {
        if (itemIds == null) return -1;
        for (int id : itemIds) {
            if (available.getOrDefault(id, 0) >= requiredQty) return id;
        }
        return -1;
    }

    /**
     * Returns true if every requirement of the transport is already met by the player's
     * inventory/equipment/rune-pouch (taking item-id, staff and offhand variations into account).
     */
    public static boolean transportSatisfiedBy(Transport transport, Map<Integer, Integer> playerHas) {
        return transportSatisfiedBy(transport, playerHas, 100);
    }

    private static boolean heldRequirement(Map<Integer, Integer> held, ItemRequirement req, int qty) {
        return hasAnyItem(held, req.getItemIds(), qty) || hasAnyItem(held, req.getStaffIds(), 1)
            || hasAnyItem(held, req.getOffhandIds(), 1);
    }

    /** As above with the charter fare discount ({@code coinPercent}) applied to coin requirements. */
    public static boolean transportSatisfiedBy(Transport transport, Map<Integer, Integer> playerHas, int coinPercent) {
        return transport.getItemRequirements() == null || transport.getItemRequirements().getRequirements().stream()
            .allMatch(req -> heldRequirement(playerHas, req, requiredQuantity(req, coinPercent)));
    }

    /**
     * For an unsatisfied transport, returns the items (id → qty) that need to be picked up
     * from the bank to satisfy it, or null if the bank can't supply them.
     * When a required rune is only available via a bank rune pouch, the pouch itself is
     * returned as the pickup item (qty 1, deduped across multiple rune requirements).
     */
    /** A requirement's quantity with the coin discount applied when it is a coin requirement. */
    private static int requiredQuantity(ItemRequirement req, int coinPercent) {
        return Math.max(1, PathfinderConfig.scaledQuantity(req, coinPercent));
    }

    /**
     * One alternative's pickups (canonical id to quantity, for the phrase), or null when the bank
     * cannot supply it; the slots it would come from join {@code slots} once it is known to be supplied.
     */
    private static Map<Integer, Long> computeBankPickups(Transport transport, Map<Integer, Integer> playerHas,
        Map<Integer, Integer> bankHas,
        Map<Integer, Integer> bankPouchRunes,
        int coinPercent,
        Set<Integer> slots) {
        Map<Integer, Long> pickups = new LinkedHashMap<>();
        Set<Integer> found = new LinkedHashSet<>();
        if (transport.getItemRequirements() == null) return pickups;
        for (var req : transport.getItemRequirements().getRequirements()) {
            int qty = requiredQuantity(req, coinPercent);
            // Already satisfied by player?
            if (heldRequirement(playerHas, req, qty)) {
                continue;
            }
            // Prefer bank rune pouch over individual runes. This avoids surfacing combination
            // rune variants (mist, dust, etc.) when the pouch already covers the requirement.
            boolean satisfied = false;
            if (req.getItemIds() != null) {
                for (int itemId : req.getItemIds()) {
                    Integer pouchId = bankPouchRunes.get(itemId);
                    if (pouchId != null) {
                        pickups.putIfAbsent(pouchId, 1L);
                        found.add(pouchId);
                        satisfied = true;
                        break;
                    }
                }
            }
            if (satisfied) continue;
            // Try to satisfy from bank directly. Use the canonical (first) item ID for display
            // so we show "Air rune" rather than a combination rune variant like "Mist rune".
            int foundId = firstAvailableId(bankHas, req.getItemIds(), qty);
            if (foundId != -1) {
                pickups.merge(req.getItemIds()[0], (long) qty, Long::sum);
                found.add(foundId);
                continue;
            }
            foundId = firstAvailableId(bankHas, req.getStaffIds(), 1);
            if (foundId == -1) foundId = firstAvailableId(bankHas, req.getOffhandIds(), 1);
            if (foundId == -1) {
                return null; // bank can't satisfy this requirement
            }
            pickups.merge(foundId, 1L, Long::sum);
            found.add(foundId);
        }
        slots.addAll(found);
        return pickups;
    }

    /**
     * Builds a map of runeId → pouchId for every rune stored inside any rune pouch in the bank.
     * The varbits that encode pouch contents are always current regardless of pouch location.
     */
    private static Map<Integer, Integer> buildBankPouchRunes(Client client, Map<Integer, Integer> bankHas) {
        Map<Integer, Integer> runes = new HashMap<>();
        Integer pouch = pouchIn(bankHas);
        if (pouch != null) readPouch(client, (id, quantity) -> runes.put(id, pouch));
        return runes;
    }

    public static Map<Integer, Integer> collectPlayerItems(Client client) {
        return collectItems(client, true, true, null, true);
    }

    public static Map<Integer, Integer> collectItems(Client client, boolean inventory, boolean worn, Item[] bank, boolean includePouch) {
        Map<Integer, Integer> totals = new HashMap<>();
        if (inventory) addContainer(totals, client.getItemContainer(InventoryID.INV));
        if (worn) addContainer(totals, client.getItemContainer(InventoryID.WORN));
        addItems(totals, bank);
        if (includePouch && pouchIn(totals) != null) readPouch(client, (id, count) -> addCount(totals, id, count));
        return totals;
    }

    private static void addContainer(Map<Integer, Integer> totals, ItemContainer container) {
        if (container != null) addItems(totals, container.getItems());
    }

    public static void addItems(Map<Integer, Integer> totals, Item[] items) {
        if (items == null) return;
        for (Item item : items)
            if (item != null && item.getId() >= 0 && item.getQuantity() > 0) addCount(totals, item.getId(), item.getQuantity());
    }

    private static void addCount(Map<Integer, Integer> totals, int id, int count) {
        totals.merge(id, count, (a, b) -> (int) Math.min(Integer.MAX_VALUE, (long) a + b));
    }

    private static Integer pouchIn(Map<Integer, Integer> items) {
        for (int id : PathfinderConfig.RUNE_POUCHES) if (items.containsKey(id)) return id;
        return null;
    }

    private static void readPouch(Client client, BiConsumer<Integer, Integer> add) {
        EnumComposition types = client.getEnum(EnumID.RUNEPOUCH_RUNE);
        if (types == null) return;
        for (int i = 0; i < PathfinderConfig.RUNE_POUCH_RUNE_VARBITS.length; i++) {
            int type = client.getVarbitValue(PathfinderConfig.RUNE_POUCH_RUNE_VARBITS[i]);
            int id = type > 0 ? types.getIntValue(type) : 0;
            int quantity = client.getVarbitValue(PathfinderConfig.RUNE_POUCH_AMOUNT_VARBITS[i]);
            if (id > 0 && quantity > 0) add.accept(id, quantity);
        }
    }
}

package gps.transport.parser;

import java.util.*;

import lombok.extern.slf4j.Slf4j;
import gps.*;
import gps.transport.requirement.*;

/**
 * Parses item requirements from TSV field values.
 *
 * <p>
 * Format: {@code ITEM_NAME=quantity} with AND (&amp;) and OR (|) operators
 * </p>
 * <p>
 * Example: {@code AIR_RUNE=3&FIRE_RUNE=2} (need both)
 * </p>
 * <p>
 * Example: {@code DRAMEN_STAFF=1|LUNAR_STAFF=1} (need either)
 * </p>
 */
@Slf4j public class ItemRequirementParser implements FieldParser<TransportItems> {
    @Override public TransportItems parse(String value) {
        if (value == null || value.isEmpty()) return null;

        String normalized = value.replace(" ", "").replace("&&", "&").replace("||", "|").toUpperCase(Locale.ROOT);
        List<ItemRequirement> requirements = new ArrayList<>();
        try {
            for (String part : normalized.split("&")) requirements.add(parseRequirement(part));
            return requirements.isEmpty() ? null : new TransportItems(requirements);
        }
        catch (NumberFormatException e) {
            log.error("Invalid item or quantity: {}", value);
            ParseErrors.record("item", value);
            return null;
        }
    }

    /**
     * Parses a single requirement which may have OR alternatives.
     * Example: "AIR_RUNE=3|DUST_RUNE=3"
     */
    private ItemRequirement parseRequirement(String part) {
        List<int[]> itemIdsList = new ArrayList<>();
        List<int[]> stavesList = new ArrayList<>();
        List<int[]> offhandsList = new ArrayList<>();
        int maxQuantity = -1;

        for (var orPart : part.split("\\|")) {
            String[] itemAndQuantity = orPart.split("=");
            if (itemAndQuantity.length != 2) throw new NumberFormatException("Invalid format: " + part);

            String itemName = itemAndQuantity[0];
            int quantity = Integer.parseInt(itemAndQuantity[1]);
            maxQuantity = Math.max(maxQuantity, quantity);

            ItemVariations variation = ItemVariations.fromName(itemName);
            if (variation != null) {
                itemIdsList.add(variation.getIds());
                stavesList.add(ItemVariations.staves(variation));
                offhandsList.add(ItemVariations.offhands(variation));
            }
            else {
                // Try parsing as raw item ID
                itemIdsList.add(new int[]{Integer.parseInt(itemName)});
            }
        }

        return new ItemRequirement(Util.concatenate(itemIdsList.toArray(new int[0][])), Util.concatenate(stavesList.toArray(new int[0][])),
            Util.concatenate(offhandsList.toArray(new int[0][])),
            maxQuantity);
    }
}

package gps.transport;

import java.util.*;
import net.runelite.api.*;
import static gps.transport.parser.TsvParser.resourceRows;

/**
 * Transport type metadata from transport-types.tsv: the route resource and configuration keys, the catalog category
 * it lists under, the vehicle word of a route label ("Glider to Gandius"), the Travel-options
 * checkbox that owns it (for lock reasons), and the quest that gates the whole network. Four
 * switches used to carry this across the method identity, the config and the panel, and a type
 * added to the enum could fall through their defaults unnoticed; the test proves every type has
 * a row.
 */
public final class TransportTypePresentation {
    /** The travel option named for a type no checkbox owns. */
    static final String NO_TRAVEL_OPTION = "That travel option";

    static final class Row {
        final String resourcePath;
        final String enabledKey;
        final String costKey;
        final Integer radius;
        final String category;
        final String vehicle;
        final String travelOption;
        final Quest gateQuest;

        Row(String[] cells) {
            resourcePath = cells[1].isEmpty() ? null : "/transports/" + cells[1];
            enabledKey = optional(cells, 2);
            costKey = optional(cells, 3);
            radius = cells[4].isEmpty() ? null : Integer.valueOf(cells[4]);
            category = cells[5];
            vehicle = optional(cells, 6);
            travelOption = Objects.requireNonNullElse(optional(cells, 7), NO_TRAVEL_OPTION);
            String quest = optional(cells, 8);
            gateQuest = quest == null ? null : Quest.valueOf(quest);
        }

        private static String optional(String[] cells, int column) {
            return column < cells.length && !cells[column].isEmpty() ? cells[column] : null;
        }
    }

    private static final Map<TransportType, Row> ROWS = new EnumMap<>(TransportType.class);

    static {
        for (var cells : resourceRows("/transport-types.tsv")) ROWS.put(TransportType.valueOf(cells[0]), new Row(cells));
    }

    static Row row(TransportType type) { return ROWS.get(type); }

    /** Whether the table has a row for the type (the test requires one for every type). */
    public static boolean hasRow(TransportType type) { return ROWS.containsKey(type); }

    /** The catalog category ("Spells", "Boats & ships"); "Other" for a null type or no row. */
    public static String categoryOf(TransportType type) {
        Row row = row(type);
        return row == null ? "Other" : row.category;
    }

    /** The vehicle word of a route label ("Glider to Gandius"), or null when the label is the destination alone. */
    public static String vehicleOf(TransportType type) {
        Row row = row(type);
        return row == null ? null : row.vehicle;
    }

    /** The Travel-options checkbox that owns the type, for lock reasons. */
    public static String travelOptionOf(TransportType type) {
        Row row = row(type);
        return row == null ? NO_TRAVEL_OPTION : row.travelOption;
    }

    /** The quest that gates the whole network at the type level, or null. */
    public static Quest gateQuestOf(TransportType type) {
        Row row = row(type);
        return row == null ? null : row.gateQuest;
    }
}

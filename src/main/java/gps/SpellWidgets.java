package gps;

import java.util.*;
import static gps.transport.parser.TsvParser.resourceIndex;

/**
 * Which spellbook component a teleport spell's Display info names, from spell-widgets.tsv: the
 * exact text first, else its stem before ": ", " — " or " (", so every "Teleport to Boat" variant
 * and "Varrock Teleport: GE" land on their one spell.
 */
final class SpellWidgets {
    private static final String[] QUALIFIERS = {": ", " — ", " ("};
    // Initialization is deferred until the first spell lookup.
    private static final class Spells {
        static final Map<String, Integer> COMPONENTS = resourceIndex("/spell-widgets.tsv", row -> Integer.parseInt(row[1]));
    }

    /** The packed component id of the spell, or -1 when the table has no row for it. */
    static int componentFor(String spell) {
        if (spell == null) return -1;
        Integer id = Spells.COMPONENTS.get(spell);
        if (id == null) id = Spells.COMPONENTS.get(stem(spell));
        return id == null ? -1 : id;
    }

    private static String stem(String spell) {
        for (var qualifier : QUALIFIERS) {
            int at = spell.indexOf(qualifier);
            if (at > 0) spell = spell.substring(0, at);
        }
        return spell;
    }
}

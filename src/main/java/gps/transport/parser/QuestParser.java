package gps.transport.parser;

import java.util.*;

import net.runelite.api.*;

/**
 * Parses quest requirements from TSV field values.
 *
 * <p>
 * Format: Quest names separated by semicolons
 * </p>
 * <p>
 * Example: {@code Dragon Slayer I;Recipe for Disaster}
 * </p>
 */
public class QuestParser implements FieldParser<Set<Quest>> {
    private static final Map<String, Quest> BY_NAME = new HashMap<>();
    static {
        for (Quest quest : Quest.values()) BY_NAME.putIfAbsent(quest.getName(), quest);
    }

    @Override public Set<Quest> parse(String value) {
        Set<Quest> quests = new HashSet<>();
        if (value == null || value.isEmpty()) return quests;

        for (var questName : value.split(";")) {
            String name = questName.trim();
            if (name.isEmpty()) continue;
            Quest quest = BY_NAME.get(name);
            if (quest == null) ParseErrors.record("quest", name);
            else quests.add(quest);
        }
        return quests;
    }
}

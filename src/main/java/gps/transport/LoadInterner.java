package gps.transport;

import java.util.*;
import net.runelite.api.*;
import gps.transport.parser.*;
import gps.transport.requirement.*;

/**
 * Load-scoped deduplication pools for transport requirement objects and display strings (issue
 * #491). Identical requirements and labels are extremely common across the permuted transport rows,
 * so a single canonical instance is shared. The interner is local to a {@code loadAllFromResources}
 * call and discarded afterwards, so the pools themselves are never retained.
 */
final class LoadInterner {
    final Pool<TransportItems> items = new Pool<>();
    final Pool<VarRequirement> variables = new Pool<>();
    final Pool<Set<VarRequirement>> variableSets = new Pool<>();
    final Pool<Set<Quest>> questSets = new Pool<>();
    final Pool<String> strings = new Pool<>();

    static final class Pool<T> {
        private final Map<T, T> values = new HashMap<>();
        T intern(T value) { return value == null ? null : values.computeIfAbsent(value, v -> v); }
    }
}

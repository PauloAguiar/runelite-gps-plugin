package gps;

import java.util.*;
import static gps.transport.parser.TsvParser.resourceRows;

/**
 * Player vocabulary for the destination search (plan step N11): query tokens that are neither a
 * prefix nor a subsequence of the place they mean. Prefix forms ("brim", "cath", "dray") already
 * match through the tiers, so only the genuinely different spellings live here.
 */
final class SearchAliases {
    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        for (var row : resourceRows("/search-aliases.tsv")) ALIASES.put(row[0], row[1]);
    }

    /**
     * The query with every alias token replaced by what it stands for, lower-cased; the query
     * itself (lower-cased, trimmed) when no token is an alias.
     */
    static String expand(String query) {
        String[] tokens = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        var out = new StringBuilder();
        boolean changed = false;
        for (var token : tokens) {
            String expansion = ALIASES.get(token);
            if (out.length() > 0) out.append(' ');
            out.append(expansion != null ? expansion : token);
            changed |= expansion != null;
        }
        return changed ? out.toString() : query.toLowerCase(Locale.ROOT).trim();
    }
}

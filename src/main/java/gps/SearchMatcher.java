package gps;

import java.util.*;
import java.util.regex.Pattern;
import java.util.function.ToIntFunction;
import static gps.transport.parser.TsvParser.resourceRows;

/**
 * Fuzzy name matching for the destination search. {@link #prepare} returns 0 for no match and a
 * positive score otherwise, tiered so tighter matches always outrank looser ones:
 * exact name &gt; name prefix &gt; word prefixes ("var pal" finds "Varrock Palace") &gt;
 * substring &gt; subsequence (query letters appear in order with gaps — typo-tolerant
 * abbreviations like "brmhvn" for "Brimhaven"). Within a tier, shorter names rank higher.
 */
final class SearchMatcher {
    private static final int TIER_EXACT = 1000;
    private static final int TIER_PREFIX = 900;
    private static final int TIER_WORD_PREFIX = 800;
    private static final int TIER_SUBSTRING = 700;
    private static final int TIER_SUBSEQUENCE = 300;
    // Within-tier penalty for longer names; kept below the tier spacing so tiers never cross.
    private static final int MAX_LENGTH_PENALTY = 80;
    // Subsequence matching needs a few characters to say anything — 1-2 letters match everything.
    private static final int MIN_SUBSEQUENCE_QUERY = 3;

    private static final Pattern WORD_BOUNDARY = Pattern.compile("[^a-z0-9]+");
    private static final Map<String, String> ALIASES = new HashMap<>();
    static {
        for (var row : resourceRows("/search-aliases.tsv")) ALIASES.put(row[0], row[1]);
    }

    /** Prepare the query once per keystroke, including multi-word aliases such as GE. */
    static ToIntFunction<String> prepare(String query) {
        String literal = query.toLowerCase(Locale.ROOT).trim();
        String[] tokens = literal.split("\\s+");
        SearchMatcher direct = new SearchMatcher(literal);
        if (Collections.disjoint(Arrays.asList(tokens), ALIASES.keySet())) return direct::scoreName;
        for (int i = 0; i < tokens.length; i++) tokens[i] = ALIASES.getOrDefault(tokens[i], tokens[i]);
        SearchMatcher alias = new SearchMatcher(String.join(" ", tokens));
        return name -> Math.max(direct.scoreName(name), alias.scoreName(name));
    }

    static int score(String name, String query) { return prepare(query).applyAsInt(name); }

    private final String query;
    private final String[] tokens;
    private final String letters;

    private SearchMatcher(String query) {
        this.query = query;
        tokens = query.split("\\s+");
        letters = String.join("", tokens);
    }

    private int scoreName(String name) {
        if (query.isEmpty()) return 0;
        String normalized = name.toLowerCase(Locale.ROOT);
        int penalty = Math.min(normalized.length(), MAX_LENGTH_PENALTY);
        if (normalized.equals(query)) return TIER_EXACT;
        if (normalized.startsWith(query)) return TIER_PREFIX - penalty;
        int matched = 0;
        for (String word : WORD_BOUNDARY.split(normalized)) {
            if (word.startsWith(tokens[matched])) matched++;
            if (matched == tokens.length) return TIER_WORD_PREFIX - penalty;
        }
        if (normalized.contains(query)) return TIER_SUBSTRING - penalty;
        return letters.length() >= MIN_SUBSEQUENCE_QUERY && isSubsequence(normalized, letters)
            ? TIER_SUBSEQUENCE - penalty : 0;
    }

    /** The query's letters appear in the name in order, gaps allowed. */
    private static boolean isSubsequence(String name, String letters) {
        int i = 0;
        for (int j = 0; j < name.length() && i < letters.length(); j++) {
            if (name.charAt(j) == letters.charAt(i)) i++;
        }
        return i == letters.length();
    }
}

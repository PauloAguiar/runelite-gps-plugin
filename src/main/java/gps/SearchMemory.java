package gps;

import gps.Destinations.Entry;
import java.util.*;
import static gps.ChoiceStore.*;
import lombok.RequiredArgsConstructor;

/**
 * What the destination search remembers (plan step L27, out of the plugin class): the recent
 * selections, most recent first, and the saved favourite positions in saved order. Both live
 * as immutable snapshots the panel reads on the Swing thread and persist on every change.
 */
@RequiredArgsConstructor final class SearchMemory {
    private final ChoiceStore store;
    private volatile List<Entry> history = new ArrayList<>();
    private volatile List<Entry> favorites = new ArrayList<>();

    synchronized void load() {
        history = store.loadDestinations(CONFIG_KEY_SEARCH_HISTORY, SearchHistory.LIMIT);
        favorites = store.loadDestinations(CONFIG_KEY_FAVORITES, FAVORITES_LIMIT);
    }

    /** The search box's recent selections, most recent first. */
    List<Entry> history() { return history; }

    /** Records a search selection at the front of the history (deduplicated, capped). */
    synchronized void recordSelection(Entry entry) {
        List<Entry> updated = SearchHistory.push(history, entry);
        store.saveDestinations(CONFIG_KEY_SEARCH_HISTORY, updated);
        history = updated;
    }

    /** The saved favourite positions, in saved order. */
    List<Entry> favorites() { return favorites; }

    /** Saves a favourite position; a favourite with the same label is replaced; the list is capped. */
    synchronized boolean addFavorite(String label, int packedPosition) {
        var updated = new ArrayList<>(favorites);
        updated.removeIf(entry -> entry.name.equals(label));
        if (updated.size() >= FAVORITES_LIMIT) return false;
        updated.add(new Entry("favorite", label, packedPosition));
        saveFavorites(updated);
        return true;
    }

    /** Removes the favourite with that label and position. */
    synchronized void removeFavorite(Entry favorite) {
        var updated = new ArrayList<>(favorites);
        updated.removeIf(entry -> entry.name.equals(favorite.name) && entry.packedPosition == favorite.packedPosition);
        saveFavorites(updated);
    }

    private void saveFavorites(List<Entry> updated) {
        store.saveDestinations(CONFIG_KEY_FAVORITES, updated);
        favorites = updated;
    }
}

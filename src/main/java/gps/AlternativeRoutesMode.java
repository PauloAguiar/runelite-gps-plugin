package gps;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Names are persisted per RuneLite profile. The three bank choices share one sidebar selector. */
@Getter @RequiredArgsConstructor public enum AlternativeRoutesMode {
    OWNED_INVENTORY("Inventory"),
    OWNED_WITH_BANK("Off"),
    OWNED_PREPARED("My items"),
    ALL_EVERYTHING("Everything");

    private final String label;

    public boolean isOwned() { return this != ALL_EVERYTHING; }

    public boolean showsPlanningRoutes() { return this == OWNED_PREPARED || this == ALL_EVERYTHING; }
}

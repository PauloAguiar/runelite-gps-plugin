package gps;

import lombok.Getter;

@Getter public enum TeleportationItem {
    NONE("None"),
    INVENTORY("Inventory"),
    INVENTORY_NON_CONSUMABLE(INVENTORY),
    INVENTORY_AND_BANK("Inventory and Bank"),
    INVENTORY_AND_BANK_NON_CONSUMABLE(INVENTORY_AND_BANK),
    UNLOCKED("Unlocked"),
    UNLOCKED_NON_CONSUMABLE(UNLOCKED),
    ALL("All"),
    ALL_NON_CONSUMABLE(ALL),
    ;

    private final String type;
    private final TeleportationItem mode;

    TeleportationItem(String type) {
        this.type = type;
        this.mode = this;
    }

    TeleportationItem(TeleportationItem mode) {
        this.type = mode.type + " (perm)";
        this.mode = mode;
    }

    public boolean allows(boolean consumable) { return mode != NONE && (!consumable || mode == this); }


    public static TeleportationItem fromType(String type) { return ConfigOverrides.byLabel(values(), type, null); }

    @Override public String toString() {
        return type;
    }
}

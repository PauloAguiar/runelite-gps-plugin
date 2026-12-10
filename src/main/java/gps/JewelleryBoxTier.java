package gps;

import lombok.Getter;
import static net.runelite.api.gameval.ObjectID.*;
import lombok.RequiredArgsConstructor;

@Getter @RequiredArgsConstructor public enum JewelleryBoxTier {
    NONE("None", -1, null),
    BASIC("Basic", POH_JEWELLERY_BOX_1, "Basic Jewellery Box 37492"),
    FANCY("Fancy", POH_JEWELLERY_BOX_2, "Fancy Jewellery Box 37501"),
    ORNATE("Ornate", POH_JEWELLERY_BOX_3, "Ornate Jewellery Box 37520");

    private final String type;
    private final int sceneId;
    private final String interaction;

    /** The box needed for a recorded action. A higher-tier box offers every lower-tier destination. */
    public static JewelleryBoxTier required(String info) {
        for (var tier : values()) if (tier.interaction != null && info.contains(tier.interaction)) return tier;
        return NONE;
    }

    public boolean supports(JewelleryBoxTier required) {
        return required != NONE && ordinal() >= required.ordinal();
    }

    public static JewelleryBoxTier fromType(String type) {
        for (var tier : values()) {
            if (tier.type.equals(type)) return tier;
        }
        return null;
    }

    @Override public String toString() {
        return type;
    }
}

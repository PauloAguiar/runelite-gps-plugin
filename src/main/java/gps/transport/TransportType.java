package gps.transport;

import java.util.function.*;

import lombok.Getter;
import net.runelite.api.*;
import gps.*;

@Getter public enum TransportType {
    TRANSPORT(ShortestPathConfig::costTransports),
    AGILITY_SHORTCUT(ShortestPathConfig::costAgilityShortcuts) {
            @Override public TransportType refine(int[] skillLevels) {
                if (skillLevels[Skill.RANGED.ordinal()] > 1 || skillLevels[Skill.STRENGTH.ordinal()] > 1)
                    return GRAPPLE_SHORTCUT;
                return this;
            }
        },
    GRAPPLE_SHORTCUT(ShortestPathConfig::costGrappleShortcuts),
    BOAT(ShortestPathConfig::costBoats),
    CANOE(ShortestPathConfig::costCanoes),
    CHARTER_SHIP(ShortestPathConfig::costCharterShips),
    SHIP(ShortestPathConfig::costShips),
    SAILING(ShortestPathConfig::useSailing, ShortestPathConfig::costSailing),
    FAIRY_RING(ShortestPathConfig::costFairyRings),
    GNOME_GLIDER(ShortestPathConfig::costGnomeGliders),
    HOT_AIR_BALLOON(ShortestPathConfig::useHotAirBalloons, ShortestPathConfig::costHotAirBalloons),
    MAGIC_CARPET(ShortestPathConfig::costMagicCarpets),
    MAGIC_MUSHTREE(ShortestPathConfig::costMagicMushtrees),
    MINECART(ShortestPathConfig::costMinecarts),
    MOUNTAIN_GUIDE(ShortestPathConfig::costMountainGuides),
    QUETZAL(ShortestPathConfig::costQuetzals) {
            @Override public TransportType sharesDestinationsWith() {
                return QUETZAL_WHISTLE;
            }
        },
    QUETZAL_WHISTLE(ShortestPathConfig::costQuetzals) {
            @Override public boolean isTeleport() {
                return true;
            }

            @Override public TransportType sharesDestinationsWith() {
                return QUETZAL;
            }

            @Override public Function<ShortestPathConfig, Integer> differentialCostFunction() {
                return ShortestPathConfig::costQuetzalWhistle;
            }
        },
    SEASONAL_TRANSPORTS(ShortestPathConfig::useSeasonalTransports, ShortestPathConfig::costSeasonalTransports),
    SPIRIT_TREE(ShortestPathConfig::useSpiritTrees, ShortestPathConfig::costSpiritTrees),
    TELEPORTATION_BOX(ShortestPathConfig::costTeleportationBoxes),
    TELEPORTATION_ITEM(ShortestPathConfig::costNonConsumableTeleportationItems) {
            @Override public boolean isTeleport() {
                return true;
            }
        },
    TELEPORTATION_LEVER(ShortestPathConfig::costTeleportationLevers),
    TELEPORTATION_MINIGAME(ShortestPathConfig::costTeleportationMinigames) {
            @Override public boolean isTeleport() {
                return true;
            }
        },
    TELEPORTATION_PORTAL(ShortestPathConfig::costTeleportationPortals),
    TELEPORTATION_PORTAL_POH(ShortestPathConfig::useTeleportationPortalsPoh, null),
    TELEPORTATION_SPELL(ShortestPathConfig::costTeleportationSpells) {
            @Override public boolean isTeleport() {
                return true;
            }
        },
    WILDERNESS_OBELISK(ShortestPathConfig::costWildernessObelisks),
    ;

    private final Function<ShortestPathConfig, Boolean> enabledGetter;
    private final Function<ShortestPathConfig, Integer> costGetter;

    TransportType(Function<ShortestPathConfig, Integer> costGetter) { this(null, costGetter); }

    TransportType(Function<ShortestPathConfig, Boolean> enabledGetter, Function<ShortestPathConfig, Integer> costGetter) {
        this.enabledGetter = enabledGetter;
        this.costGetter = costGetter;
    }

    public String getResourcePath() { return TransportTypePresentation.row(this).resourcePath; }

    public String getEnabledKey() { return TransportTypePresentation.row(this).enabledKey; }

    public String getCostKey() { return TransportTypePresentation.row(this).costKey; }

    public Integer getRadiusThreshold() { return TransportTypePresentation.row(this).radius; }

    public boolean hasResourcePath() { return getResourcePath() != null; }

    public boolean hasRadiusThreshold() { return getRadiusThreshold() != null; }

    public boolean hasEnabledGetter() { return enabledGetter != null; }

    public boolean hasCostGetter() { return costGetter != null; }

    /*
     * Indicates whether a TransportType is a teleport.
     * Levers, portals and wilderness obelisks are considered transports
     * and not teleports because they have a pre-defined origin and no
     * wilderness level limit.
     */
    public boolean isTeleport() { return false; }

    /**
     * Stores which transport type this transport shares destinations with, if any.
     * Used for delayed visit pathfinding so both types can compete in the priority queue.
     */
    public TransportType sharesDestinationsWith() { return null; }

    /**
     * Additional cost applied on top of the base cost when this transport type
     * shares destinations with another type. Represents the differential cost
     * (e.g. how many extra tiles the whistle must save over a landing site
     * to justify using a charge).
     */
    public Function<ShortestPathConfig, Integer> differentialCostFunction() { return null; }

    /**
     * Refines the TransportType based on the required skill levels.
     */
    public TransportType refine(int[] skillLevels) { return this; }
}

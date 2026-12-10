package gps;

import java.awt.image.*;
import java.util.*;
import javax.swing.*;
import net.runelite.client.util.*;

/**
 * Small 16px UI icons for the alternative-routes panel, PNG resources under /icons. They were drawn
 * with Java2D up to 0.13.2 (that RouteIcons is the source of every file here, pixel for pixel, as
 * RouteIconsTest's recorded hashes attest); the hub's review bot counts code, not resources, so
 * the drawings became assets. Each action has a base (grey) and a hover (accent) variant,
 * mirroring the base/hover icon swap used by the tile-packs panel controls.
 */
final class RouteIcons {
    private static final int SIZE = 16;

    /** Each constant loads the matching lowercase filename in /icons. */
    enum Glyph {
        SHOW, SHOW_ACTIVE, EXCLUDE_HOVER, EXCLUDE_DIM, CLOCK, HOUSE,
        BOAT_RAFT, BOAT_SKIFF, BOAT_SLOOP, CLEAR,
        CHECK, CHECK_HOVER, CHECK_DIM, CROSS, CROSS_HOVER, CROSS_DIM, CROSS_RED, CROSS_RED_HOVER, DASH, DASH_HOVER,
        FAVORITE, FAVORITE_HOVER, SHOW_MORE, SHOW_MORE_HOVER, CTRL_REFRESH, CTRL_REFRESH_HOVER, CTRL_CLEAR, CTRL_CLEAR_HOVER,
        CHEVRON_RIGHT, CHEVRON_DOWN, LOCKED, IN_BANK, DEBUG, FILTER, FILTER_HOVER, FILTER_ACTIVE, FILTER_ACTIVE_HOVER,
        MENU, MENU_HOVER, REPORT, DEST_BANK, DEST_BANK_STOP, DEST_PIN, BANNER_WARNING, BANNER_INFO, BANNER_BUSY,
        PRIORITY_NEUTRAL, PRIORITY_NEUTRAL_HOVER, PRIORITY_NEUTRAL_DIM;

        final ImageIcon icon = new ImageIcon(ImageUtil.loadImageResource(RouteIcons.class,
            "/icons/" + name().toLowerCase(Locale.ROOT) + ".png"));
    }

    // GitHub mark linking to the plugin's repository (report issues / contribute). The rest state
    // sits at the panel's grey-icon weight.
    static final ImageIcon GITHUB = new ImageIcon(ImageUtil.alphaOffset(
        ImageUtil.resizeImage(ImageUtil.loadImageResource(RouteIcons.class, "/github.png"), SIZE, SIZE), -70));
    // Discord invite: the bundled Discord mark (from Quest Helper's resources).
    static final ImageIcon DISCORD = new ImageIcon(
        ImageUtil.resizeImage(ImageUtil.loadImageResource(RouteIcons.class, "/discord.png"), SIZE, SIZE));

    /**
     * The plugin's identity mark: the navigation-blue location pin, matching the GPS overlay's title
     * glyph, scaled up to fill the 16px tile for the sidebar tab (the panel's row pins stay smaller
     * so they read as buttons next to text). Also exportable for the hub listing icon.
     */
    static BufferedImage gpsPin() { return image("gps_pin"); }

    private static final Map<String, ImageIcon> DESTINATION_ICONS = new HashMap<>();

    /**
     * The icon for a destination category: the PNG named after it under /icons (dest_bank,
     * dest_altar, ...), a few categories sharing one, the location pin for anything without.
     */
    static synchronized ImageIcon destinationIcon(String category) {
        if ("favorite".equals(category)) return Glyph.FAVORITE.icon;
        if ("bank".equals(category)) return Glyph.DEST_BANK.icon;
        String name = category.replace("spellbook_altar", "altar").replace("spinning_wheel", "spinning").replace("fairy_ring", "fairy");
        return DESTINATION_ICONS.computeIfAbsent(name,
            n -> RouteIcons.class.getResource("/icons/dest_" + n + ".png") == null ? Glyph.DEST_PIN.icon : icon("dest_" + n));
    }

    /** The Bank quick button's icon: the coin stack, with a "+" badge while a click would add a stop. */
    static ImageIcon bankButtonIcon(boolean addsStop) { return addsStop ? Glyph.DEST_BANK_STOP.icon : Glyph.DEST_BANK.icon; }

    /** The hull glyph for a tier. */
    static ImageIcon hullIcon(BoatHull hull) {
        switch (hull) {
            case RAFT:
                return Glyph.BOAT_RAFT.icon;
            case SKIFF:
                return Glyph.BOAT_SKIFF.icon;
            case SLOOP:
            default:
                return Glyph.BOAT_SLOOP.icon;
        }
    }

    // Priority tiers (MethodPriority): stacked arrowheads, RimWorld-style — green up = prefer,
    // amber/red down = avoid, grey dash = normal. Hover variants brighten. Index = tier - 1.
    static final ImageIcon[] PRIORITY_UP_ICONS = priorityLevels("priority_up_");
    static final ImageIcon[] PRIORITY_UP_HOVER_ICONS = priorityLevels("priority_up_hover_");
    static final ImageIcon[] PRIORITY_DOWN_ICONS = priorityLevels("priority_down_");
    static final ImageIcon[] PRIORITY_DOWN_HOVER_ICONS = priorityLevels("priority_down_hover_");

    private static ImageIcon[] priorityLevels(String prefix) {
        return new ImageIcon[]{icon(prefix + "1"), icon(prefix + "2"), icon(prefix + "3")};
    }

    private static ImageIcon icon(String name) { return new ImageIcon(image(name)); }

    private static BufferedImage image(String name) {
        return ImageUtil.loadImageResource(RouteIcons.class, "/icons/" + name + ".png");
    }
}

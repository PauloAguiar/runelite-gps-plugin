package gps;

import gps.RouteIcons.Glyph;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.*;
import javax.swing.*;
import javax.swing.border.*;
import lombok.RequiredArgsConstructor;
import net.runelite.client.ui.*;

import static gps.transport.parser.TsvParser.resourceRows;
import static gps.PanelWidgets.*;

/**
 * The notices strip below the header (panel series P5, out of the panel class). Banners are for
 * NOTICES only: the status banner (unreachable, nothing found, arrived, no destination; routine
 * result state lives in the routes header instead) and the warnings (Quest Helper not routing
 * through GPS, Shortest Path also enabled, stale exclusions, low balloon logs, the sync hints),
 * grouped behind a compact "N warnings" row that hides and shows them. With no notices at all,
 * the common "routes found" case, the strip collapses entirely.
 */
final class NoticesView extends JPanel {
    private static final Map<String, String[]> TEXT = new HashMap<>();
    static {
        for (var row : resourceRows("/notice-text.tsv")) TEXT.put(row[0], row);
    }

    /** The section already names the feature. Show its instructions and action in the available width. */
    static JPanel setupHelp(String key, Runnable action) {
        String[] row = TEXT.get(key);
        var help = new JPanel(new BorderLayout(0, 3));
        help.setOpaque(false);
        help.add(wrappedLabel(row[2]), BorderLayout.CENTER);
        help.add(actionButton(row[3], action), BorderLayout.SOUTH);
        return fullWidth(help);
    }

    private static JButton actionButton(String label, Runnable action) {
        JButton button = subtleButton(new JButton(label));
        button.addActionListener(event -> action.run());
        return button;
    }

    static JPanel warning(String key, Runnable action) {
        return warning(key, action, null);
    }

    static JPanel warning(String key, Runnable action, JComponent details) {
        String[] row = TEXT.get(key);
        JPanel panel = banner(Glyph.BANNER_WARNING.icon, row[1], row[2], BANNER_WARN_ACCENT);
        if (action != null) {
            var footer = new JPanel(new BorderLayout(0, 3));
            footer.setOpaque(false);
            if (details != null) footer.add(details, BorderLayout.NORTH);
            footer.add(actionButton(row[3], action), BorderLayout.SOUTH);
            panel.add(footer, BorderLayout.SOUTH);
        }
        return fullWidth(panel);
    }

    private static Status statusText(String key, Kind kind) {
        String[] row = TEXT.get(key);
        return new Status("<b>" + row[1] + "</b><br>" + row[2], kind);
    }

    /** The status banner's flavour, which picks its icon and accent. */
    @RequiredArgsConstructor enum Kind {
        WARNING(Glyph.BANNER_WARNING.icon, BANNER_WARN_ACCENT), OK(Glyph.CHECK.icon, BANNER_OK_ACCENT), INFO(Glyph.BANNER_INFO.icon, BANNER_INFO_ACCENT);
        final Icon icon;
        final Color accent;
    }

    /** What the status banner says. */
    @RequiredArgsConstructor static final class Status {
        final String text;
        final Kind kind;

    }

    private final ShortestPathPlugin plugin;
    // A full re-render after the warnings toggle (it is a config change the whole panel reflects).
    private final Runnable rerender;
    // The Log-storage-low banner is built by the balloon section, which knows the item icons.
    private final Function<List<String>, JPanel> balloonLowBanner;
    // Set by the plugin the instant it clears the target on arrival, so the status shows an arrival
    // banner rather than "No destination set". Cleared when a new destination is set.
    private boolean showingArrival;
    private boolean arrivalImmediate;

    NoticesView(ShortestPathPlugin plugin, Runnable rerender, Function<List<String>, JPanel> balloonLowBanner) {
        this.plugin = plugin;
        this.rerender = rerender;
        this.balloonLowBanner = balloonLowBanner;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(ColorScheme.DARK_GRAY_COLOR);
        setBorder(new EmptyBorder(4, 0, 6, 0));
    }

    /**
     * The plugin reached (or cleared an already-at) destination: the next show says so instead
     * of "No destination set". {@code elapsedMillis} is about 0 when the destination was set
     * while already there. Marshalled onto the EDT.
     */
    void markArrived(long elapsedMillis) {
        SwingUtilities.invokeLater(() -> {
            showingArrival = true;
            arrivalImmediate = elapsedMillis < 3000;
        });
    }

    /**
     * The status banner, or null when nothing needs saying: unreachable (every route stops short,
     * with WHY: a route exists with items or unlocks you lack, or no known route at all), nothing
     * found for the target (with a broader-mode hint unless already in All), arrived (or already
     * there), or no destination set. Nothing while calculating, nothing when a route reaches.
     */
    static Status status(boolean calculating, boolean anyRoute, boolean allStopShort, boolean missingUnlocks,
        boolean hasTarget, boolean arrived, boolean arrivedImmediately, boolean allMode) {
        if (calculating) return null;
        if (anyRoute) {
            if (!allStopShort) return null;
            // Plan step N12: the generator tells "reachable with everything, not with what you
            // have" from "no known route" (a sealed tile, or a gap in the map data).
            return statusText(missingUnlocks ? (allMode ? "lockedAll" : "locked") : "unreachable", Kind.WARNING);
        }
        if (hasTarget) return statusText(allMode ? "noRoutesAll" : "noRoutes", Kind.WARNING);
        if (arrived)
            return new Status(arrivedImmediately ? "You're already at your destination." : "Arrived at your destination.", Kind.OK);
        // GPS has no active target. (Quest Helper draws its own line for some steps and does not
        // hand GPS a destination: set one on the map to find routes.)
        return statusText("noTarget", Kind.INFO);
    }

    /** Rebuilds the strip for the current routes and the plugin's state. EDT. */
    void show(List<RouteOption> routes, boolean calculating, boolean hasTarget) {
        // A live destination (or its routes) supersedes any lingering arrival banner.
        if (hasTarget) showingArrival = false;
        removeAll();
        Status status = status(calculating, !routes.isEmpty(), routes.stream().noneMatch(plugin::routeReachesTarget),
            plugin.getUnreachableCause() == AlternativeRoutesService.UnreachableCause.MISSING_UNLOCKS,
            hasTarget, showingArrival, arrivalImmediate,
            plugin.getRoutesMode() == AlternativeRoutesMode.ALL_EVERYTHING);
        if (status != null) add(banner(status.kind.icon, status.text, status.kind.accent));

        // The sync hints (house, spirit trees, balloon logs) live here at the top: inside their
        // (collapsed) sections they were easy to miss.
        List<JPanel> warnings = new ArrayList<>();
        // Quest Helper only hands its quest-step destinations to GPS when its own "Use Shortest
        // Path plugin" option is on; with it off, quest steps silently never arrive. Dismissable
        // (the x persists via config) for users who prefer it that way.
        if (plugin.isQuestHelperPathingOff() && !plugin.getGpsConfig().questHelperBannerDismissed()) {
            warnings.add(withDismiss(warning("quest", null), "questHelperBannerDismissed"));
        }
        if (plugin.isShortestPathConflict()) warnings.add(warning("conflict", null));
        if (!calculating && hasTarget && plugin.isRouteListStale()) warnings.add(warning("refresh", plugin::recomputeAlternatives));
        // Log storage running low at the balloon stations (smart mode, synced, unlocked routes only).
        List<String> lowLogs = plugin.getBalloonLowLogTypes();
        if (!lowLogs.isEmpty()) warnings.add(balloonLowBanner.apply(lowLogs));
        ShortestPathConfig cfg = plugin.getGpsConfig();
        var visit = plugin.hostedHouseVisit();
        if ((visit == null || visit.kind() == HostedHouseVisit.Kind.OWN || visit.kind() == HostedHouseVisit.Kind.OUTSIDE)
            && cfg.usePoh() && cfg.pohSmartDetect() && !plugin.hasConfirmedHouse() && plugin.getHouseLocationName() != null)
            warnings.add(visit != null && visit.kind() == HostedHouseVisit.Kind.OWN ? warning("houseHere", plugin.isPohRescanPending() ? null : plugin::rescanPoh)
                : warning("house", plugin::routeToHousePortal));
        if (cfg.useSpiritTrees() && cfg.spiritTreeSmartMode() && !plugin.isSpiritTreeSynced())
            warnings.add(warning("trees", plugin::routeToSpiritTree));
        if (cfg.useHotAirBalloons() && cfg.balloonSmartMode() && !cfg.balloonStorageSynced())
            warnings.add(warning("balloon", plugin::routeToBalloon));
        if (!warnings.isEmpty()) {
            boolean hidden = cfg.hideWarningBanners();
            if (getComponentCount() > 0) add(verticalGap(4));
            add(warningToggleRow(warnings.size(), hidden));
            if (!hidden) {
                for (var warning : warnings) {
                    add(verticalGap(4));
                    add(warning);
                }
            }
        }
        setVisible(getComponentCount() > 0);
        revalidate();
        repaint();
    }

    /**
     * The compact row heading the warning group: a warning glyph, the count, and a chevron.
     * Clicking it hides the banners below (leaving just this row as the reminder that warnings
     * exist) or shows them again; the choice persists in config.
     */
    private JButton warningToggleRow(int count, boolean hidden) {
        String label = count + (count == 1 ? " warning" : " warnings") + (hidden ? " · Show" : " · Hide");
        JButton toggle = subtleButton(new JButton(label, Glyph.BANNER_WARNING.icon));
        toggle.setHorizontalAlignment(SwingConstants.LEFT);
        toggle.addActionListener(e -> {
            plugin.setPanelConfig("hideWarningBanners", !hidden);
            rerender.run();
        });
        return fullWidth(toggle);
    }

    /**
     * Adds a small persistent-dismiss x to a banner's right edge: clicking writes the given
     * boolean config key and the next render drops the banner for good.
     */
    private JPanel withDismiss(JPanel banner, String dismissedConfigKey) {
        var close = subtleButton(new JButton(Glyph.CROSS_DIM.icon));
        close.setBorder(new EmptyBorder(0, 4, 0, 2));
        close.setToolTipText("Dismiss permanently");
        close.getAccessibleContext().setAccessibleName("Dismiss permanently");
        close.addActionListener(e -> plugin.setPanelConfig(dismissedConfigKey, true));
        // The x eats ~18px of the CENTER label's fixed HTML width: renarrow the text or its last
        // word clips under the button (screenshot report: 'plugin' became 'plu').
        for (var comp : banner.getComponents()) {
            if (comp instanceof JLabel && ((JLabel) comp).getText() != null && ((JLabel) comp).getText().startsWith("<html>")) {
                JLabel text = (JLabel) comp;
                text.setText(text.getText().replace("width:" + BANNER_TEXT_WIDTH + "px", "width:" + (BANNER_TEXT_WIDTH - 18) + "px"));
            }
        }
        banner.add(verticallyCentered(close), BorderLayout.EAST);
        // The narrower text may wrap one line further: recompute the height cap.
        banner.setMaximumSize(new Dimension(Integer.MAX_VALUE, banner.getPreferredSize().height));
        return banner;
    }
}

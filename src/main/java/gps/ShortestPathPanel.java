package gps;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.*;
import net.runelite.client.ui.*;

/**
 * The GPS side panel: the composition of its views and the render that keeps them current.
 * Top to bottom: the header (title, actions, mode picker; see PanelHeaderView), the
 * "Go to" destination search (see DestinationSearchView), the notices strip (see NoticesView),
 * the scrolling route list and Travel options at the bottom. The route cards and the catalog share one
 * exclusion set: a route's method menu and the catalog row flip the same state. Built on the
 * tile-packs style: small icon controls with hover states and tooltips (see PanelWidgets).
 */
public class ShortestPathPanel extends PluginPanel {
    private final ShortestPathPlugin plugin;
    private final PanelHeaderView header;
    private final TravelOptionsView travelOptions;
    private final DestinationSearchView destinationSearch;
    private final NoticesView notices;
    private final RouteListView routeList;
    private final JPanel results = new JPanel(new BorderLayout());
    private final JScrollPane options;

    // Cached last render input so expand/collapse can re-render without a round-trip to the plugin.
    private List<RouteOption> cachedRoutes = List.of();
    private List<TeleportMethod> cachedCatalog = List.of();
    private Map<TeleportMethod, MethodAvailability> cachedUnavailable = Map.of();
    private Set<TeleportMethod> cachedExclusions = Set.of();
    private boolean cachedCalculating = false;
    private boolean cachedHasTarget = false;

    public ShortestPathPanel(ShortestPathPlugin plugin) {
        super(false);
        this.plugin = plugin;
        setLayout(new BorderLayout());
        setBorder(new EmptyBorder(8, 8, 8, 8));
        setBackground(ColorScheme.DARK_GRAY_COLOR);

        header = new PanelHeaderView(plugin);
        travelOptions = new TravelOptionsView(plugin, this::refreshConfigSections);
        destinationSearch = new DestinationSearchView(plugin);
        notices = new NoticesView(plugin, this::render, travelOptions::balloonLowBanner);
        routeList = new RouteListView(plugin, travelOptions::showPriorityMenu);

        var top = new ScrollableBox(new BorderLayout());
        top.setBackground(ColorScheme.DARK_GRAY_COLOR);
        top.add(header, BorderLayout.NORTH);
        top.add(destinationSearch, BorderLayout.CENTER);
        top.add(notices, BorderLayout.SOUTH);
        var bottom = new ScrollableBox(new BorderLayout());
        bottom.add(travelOptions, BorderLayout.NORTH);
        add(sidebarScroll(top, false), BorderLayout.NORTH);
        options = sidebarScroll(bottom, true);
        results.setBackground(ColorScheme.DARK_GRAY_COLOR);
        results.add(routeList, BorderLayout.CENTER);
        results.add(options, BorderLayout.SOUTH);
        add(results, BorderLayout.CENTER);

        render();
    }

    private JScrollPane sidebarScroll(ScrollableBox content, boolean footer) {
        var pane = new JScrollPane(content, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override public boolean isValidateRoot() { return false; }

            @Override public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                Insets padding = ShortestPathPanel.this.getInsets();
                int available = ShortestPathPanel.this.getHeight() - padding.top - padding.bottom;
                if (available > 0) {
                    // Reserve only what the route list and settings can use. The warnings get
                    // the remaining height before their scrollbar appears.
                    int room = available - (routeList.isVisible() ? Math.min(available / 3, routeList.getPreferredSize().height) : 0);
                    int limit = room - Math.min(available / 3, travelOptions.getPreferredSize().height);
                    if (footer) {
                        int top = header.getPreferredSize().height + destinationSearch.getPreferredSize().height
                            + notices.getPreferredSize().height;
                        limit = room - Math.min(top, limit);
                    }
                    size.height = Math.min(size.height, limit);
                }
                return size;
            }
        };
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getVerticalScrollBar().setUnitIncrement(16);
        return pane;
    }

    /**
     * Sidebar visibility does NOT change how much the route generator does: every generation runs
     * the full route budget, so the overlay's route is the same with the panel open or hidden.
     * Opening it re-checks the auto-compute decision (a budget that grew meanwhile is widened).
     */
    @Override public void onActivate() {
        travelOptions.openPanel();
        plugin.setAltPanelVisible(true);
    }

    @Override public void onDeactivate() {
        destinationSearch.hidePopup();
        plugin.setAltPanelVisible(false);
    }

    /**
     * RuneLite mounts this unwrapped panel directly. Keep its minimum height independent of
     * expanded controls and route cards so opening GPS never enlarges the client (issue #13).
     */
    @Override public Dimension getMinimumSize() {
        return new Dimension(super.getMinimumSize().width, 100);
    }

    /** Stores the latest data and re-renders. Must be called on the Swing EDT. */
    public void displayRoutes(List<RouteOption> routes, List<TeleportMethod> catalog,
        Map<TeleportMethod, MethodAvailability> unavailable, Set<TeleportMethod> exclusions,
        boolean calculating, boolean hasTarget) {
        cachedRoutes = routes != null ? routes : List.of();
        cachedCatalog = catalog != null ? catalog : List.of();
        cachedUnavailable = unavailable != null ? unavailable : Map.of();
        cachedExclusions = exclusions != null ? exclusions : Set.of();
        cachedCalculating = calculating;
        cachedHasTarget = hasTarget;
        render();
    }

    /**
     * Called by the plugin the moment it reaches (or clears an already-at) destination, so the
     * status shows an arrival banner instead of "No destination set" (see NoticesView).
     */
    public void markArrived(long elapsedMillis) { notices.markArrived(elapsedMillis); }

    /** Shows the issue report's routing context in the header's copy box (see PanelHeaderView). EDT only. */
    void showReportContext(String context) { header.showReportContext(context); }

    /**
     * Rebuilds the configuration sections after one of their mirrored config keys changed outside
     * the panel (the RuneLite config UI, or the balloon chat parser updating stored log counts).
     * A full render follows so the notices strip (the Log storage low banner) tracks the change too.
     */
    public void refreshConfigSections() {
        refreshCatalog();
        render();
    }

    /** Focuses the destination search box (the focus-search hotkey); see DestinationSearchView. */
    public void focusSearch() { destinationSearch.focusSearch(); }

    private void render() {
        boolean hasRoutes = cachedHasTarget || cachedCalculating || !cachedRoutes.isEmpty();
        // With no route, place settings directly after the warnings so spare room falls below them.
        if (routeList.isVisible() != hasRoutes) {
            routeList.setVisible(hasRoutes);
            results.remove(options);
            results.add(options, hasRoutes ? BorderLayout.SOUTH : BorderLayout.NORTH);
            results.revalidate();
        }
        header.refresh();
        // The Bank quick button badges itself while a click would add a stop to a route.
        destinationSearch.showBankStop(plugin.bankClickAddsStop());
        notices.show(cachedRoutes, cachedCalculating, cachedHasTarget);
        // The Travel options slot is rebuilt only when its inputs changed: streamed route updates
        // leave it untouched so its toggles stay responsive while a generation is running.
        if (travelOptions.needsRebuild(cachedCatalog, cachedExclusions, cachedUnavailable)) refreshCatalog();
        // The highlighted card is the route drawn on the map: the explicitly selected one, or
        // route 1 by default.
        routeList.show(cachedRoutes, plugin.getDisplayedRoute(), cachedCalculating, cachedHasTarget, cachedUnavailable);
    }

    /** Rebuilds the Travel options slot for the current inputs (see TravelOptionsView). */
    private void refreshCatalog() { travelOptions.rebuild(cachedCatalog, cachedExclusions, cachedUnavailable); }
}

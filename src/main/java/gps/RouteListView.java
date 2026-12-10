package gps;

import gps.pathfinder.*;
import gps.transport.*;
import java.awt.*;
import java.awt.event.*;
import java.util.List;
import java.util.*;
import java.util.function.*;
import javax.swing.*;

import static net.runelite.client.ui.FontManager.*;
import static net.runelite.client.ui.ColorScheme.*;
import static gps.PanelWidgets.*;
import static gps.RouteIcons.*;
import static gps.RouteIcons.Glyph.*;
import static gps.transport.TransportType.*;

/**
 * The routes section (panel series P4, out of the panel class): a bold "Routes (N)" header with
 * the more/refresh/clear controls, fixed above a scrolling list of route cards. Each card leads
 * with the shown-on-map pin and the ETA, then one row per method with its priority control (a
 * hover reveal), the bank marker for a detoured item, and one walking and one sailing total. The
 * highlighted card is the route actually drawn on the map: the explicitly selected one, or route
 * 1 by default. Clicking a card shows it on the map; clicking the shown one hides it.
 */
final class RouteListView extends JPanel {
    // The found routes now span more than this multiple of the cheapest: the good options are in,
    // the search is grinding out longer alternatives.
    static final int LONG_ROUTE_MULTIPLE = 3;

    private final ShortestPathPlugin plugin;
    // Opens the tier menu for a method (the catalog owns it; both views share one exclusion set).
    private final BiConsumer<Component, TeleportMethod> priorityMenu;
    // Fixed (non-scrolling) slot for the routes header, mounted above the card scroll area so the
    // count and controls stay visible while the cards scroll.
    private final JPanel headerHolder = column(DARK_GRAY_COLOR);
    private final JPanel listPanel = column(DARK_GRAY_COLOR);
    // The last shown inputs, for the header's busy note and the cards' status markers.
    private List<RouteOption> routes = List.of();
    private Map<TeleportMethod, MethodAvailability> unavailable = Map.of();

    RouteListView(ShortestPathPlugin plugin, BiConsumer<Component, TeleportMethod> priorityMenu) {
        super(new BorderLayout());
        this.plugin = plugin;
        this.priorityMenu = priorityMenu;
        setBackground(DARK_GRAY_COLOR);

        // Top-anchor the content so a short list keeps each row at its natural height. The wrapper
        // tracks the viewport width: without that, HORIZONTAL_SCROLLBAR_NEVER still lays the view out
        // at its preferred width and CLIPS the overflow at the right edge (the "scrollbar eats the
        // cards" effect) instead of shrinking the rows to fit.
        var listWrapper = new ScrollableBox(new BorderLayout());
        listWrapper.setBackground(DARK_GRAY_COLOR);
        listWrapper.add(listPanel, BorderLayout.NORTH);
        var scroll = scrollingRows(listWrapper);
        add(headerHolder, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
    }

    /**
     * Shows {@code routes} (as they stream in; the previous list was cleared when the generation
     * started), highlighting {@code selected}; the header appears once there is a target, a
     * generation or a result to head.
     */
    void show(List<RouteOption> newRoutes, RouteOption selected, boolean calculating, boolean hasTarget,
        Map<TeleportMethod, MethodAvailability> newUnavailable) {
        routes = newRoutes;
        unavailable = newUnavailable;
        headerHolder.removeAll();
        if (hasTarget || calculating || !routes.isEmpty()) headerHolder.add(header(routes.size(), calculating));
        headerHolder.revalidate();
        headerHolder.repaint();
        listPanel.removeAll();
        for (int i = 0; i < routes.size(); i++) {
            listPanel.add(card(i, routes.get(i), routes.get(i) == selected));
            listPanel.add(verticalGap(6));
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    /**
     * The ETA is the route's full configured cost: travel time, the bank detour, AND the
     * implicit cost modifiers (charged items, transport type, currency). The modifiers are
     * REAL-WORLD corrections, not preferences: tick-optimal cost is a lower bound no human hits,
     * and interacting with a method (finding the item, its menu, the confirm click) has latency
     * the raw path math cannot see, so the corrected number is the honest estimate. Explicit
     * priorities rank alternatives without changing their ETA. Static for tests.
     */
    static int routeEtaUnits(RouteOption route) { return route.getTotalCost(); }

    static int routeEtaSeconds(RouteOption route) {
        return (int) Math.ceil(routeEtaUnits(route) * CostUnits.SECONDS_PER_UNIT);
    }

    /** Seconds as "59s" or "1m 5s". */
    static String formatDuration(int seconds) {
        if (seconds < 60) return seconds + "s";
        return (seconds / 60) + "m " + (seconds % 60) + "s";
    }

    /**
     * Whether the found routes already span more than {@link #LONG_ROUTE_MULTIPLE} times the
     * cheapest: the good options are in and fully usable, and the search is grinding out longer
     * alternatives, so the busy note says so instead of a bare "calculating".
     */
    static boolean searchingLongerRoutes(List<RouteOption> routes) {
        if (routes.isEmpty()) return false;
        int min = Integer.MAX_VALUE;
        int max = 0;
        for (var route : routes) {
            int cost = route.getTotalCost();
            min = Math.min(min, cost);
            max = Math.max(max, cost);
        }
        return max > (long) min * LONG_ROUTE_MULTIPLE;
    }

    /**
     * The results section: a bold orange "Routes (N)" title (with a quiet "calculating" note while
     * the generation streams) over a centred control panel: bordered, coloured icon buttons for
     * more routes (green plus), refresh (blue) and clear (red). Tooltips explain each.
     */
    private JPanel header(int count, boolean calculating) {
        var section = column(DARK_GRAY_COLOR);
        // Extra top inset separates the routes header from the search controls and notes above it.
        pad(section, 10, 0, 6, 0);
        fullWidth(section, Integer.MAX_VALUE);

        var titleRow = panel(new BorderLayout(5, 0), DARK_GRAY_COLOR);
        fullWidth(titleRow, Integer.MAX_VALUE);
        var title = new JLabel(calculating && count == 0 ? "Routes" : "Routes (" + count + ")");
        title.setFont(getRunescapeBoldFont());
        title.setForeground(BRAND_ORANGE);
        titleRow.add(title, BorderLayout.WEST);
        if (calculating) {
            boolean longer = searchingLongerRoutes(routes);
            var busy = new JLabel(longer ? "longer routes…" : "calculating…", BANNER_BUSY.icon, SwingConstants.LEADING);
            busy.setIconTextGap(4);
            busy.setFont(getRunescapeSmallFont());
            busy.setForeground(Color.GRAY);
            busy.setToolTipText(longer ? sidebarText("longSearch")
                : "Calculating routes…");
            titleRow.add(busy, BorderLayout.EAST);
        }
        section.add(titleRow);

        var controls = panel(new FlowLayout(FlowLayout.CENTER, 6, 0), DARK_GRAY_COLOR);
        pad(controls, 6, 0, 0, 0);
        fullWidth(controls, Integer.MAX_VALUE);
        if (!calculating && !routes.isEmpty() && plugin.canLoadMoreRoutes())
            controls.add(controlButton(SHOW_MORE.icon, SHOW_MORE_HOVER.icon, "Search for more routes", plugin::loadMoreRoutes));
        if (!calculating) {
            controls.add(controlButton(CTRL_REFRESH.icon, CTRL_REFRESH_HOVER.icon,
                sidebarText("recalculate"), plugin::recomputeAlternatives));
        }
        controls.add(controlButton(CTRL_CLEAR.icon, CTRL_CLEAR_HOVER.icon,
            sidebarText("clear"), plugin::clearTarget));
        section.add(controls);
        return section;
    }

    /** A bordered, colour-icon control button (rollover swaps the icon; the panel lifts on hover). */
    private static JButton controlButton(ImageIcon icon, ImageIcon hover, String tooltip, Runnable action) {
        var button = subtleButton(new JButton(icon), 12);
        button.setRolloverIcon(hover);
        button.setToolTipText(tooltip);
        button.addActionListener(e -> action.run());
        return button;
    }

    private JPanel card(int index, RouteOption route, boolean selected) {
        // Selection reads as a filled state: slightly lighter card plus a 3px orange edge stripe,
        // instead of the old full orange outline. Children are non-opaque so one background rules.
        Color cardBg = selected ? DARK_GRAY_HOVER_COLOR : DARKER_GRAY_COLOR;
        var card = panel(new BorderLayout(), cardBg);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(0x3A3A3A)),
            BorderFactory.createMatteBorder(0, 3, 0, 0, selected ? BRAND_ORANGE : cardBg)));
        fullWidth(card, Integer.MAX_VALUE);

        var topRow = transparentPanel(new BorderLayout());
        // Left inset 4 (not the methods' 8): the pin glyph is centred in its 16px canvas while the
        // method dots start at their canvas edge, so the smaller inset lines the pin up with the
        // dot column below.
        pad(topRow, 4, 4, 2, 5);

        boolean reaches = plugin.routeReachesTarget(route);
        // Shown-on-map pin leads the card (orange when this route is the one drawn), then the
        // quiet rank chip, then the ETA, the decision-making number.
        var left = transparentPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        // Pin and rank read as one unit (no gap); the clock and ETA sit a space apart.
        var rank = new JLabel(Integer.toString(index + 1), selected ? SHOW_ACTIVE.icon : SHOW.icon, SwingConstants.LEADING);
        rank.setIconTextGap(1);
        rank.setFont(getRunescapeSmallFont());
        rank.setForeground(Color.GRAY);
        left.add(rank);
        AlternativeRoutesMode mode = plugin.getRoutesMode();
        boolean hypothetical = mode == AlternativeRoutesMode.ALL_EVERYTHING && !route.isUsableNow();
        String time = formatDuration(routeEtaSeconds(route));
        var eta = new JLabel(route.isOncePacked() ? time + " once packed" : time, CLOCK.icon, SwingConstants.LEADING);
        eta.setIconTextGap(3);
        pad(eta, 0, 12, 0, 0);
        eta.setFont(getRunescapeBoldFont());
        eta.setForeground(selected ? BRAND_ORANGE : Color.WHITE);
        String estimate = sidebarText("eta");
        if (route.isOncePacked()) estimate = sidebarText("packed");
        if (hypothetical) estimate = sidebarText("hypothetical");
        eta.setToolTipText(estimate);
        if (!reaches) eta.setToolTipText(sidebarText("closest"));
        left.add(eta);
        // Show how priorities rank alternatives after the fastest usable recommendation.
        int adjustment = plugin.routeAdjustmentSeconds(route);
        if (adjustment != 0) {
            var priorityChip = new JLabel((adjustment > 0 ? "+" : "−") + Math.abs(adjustment) + "s");
            priorityChip.setFont(getRunescapeSmallFont());
            pad(priorityChip, 0, 4, 0, 0);
            priorityChip.setForeground(adjustment < 0 ? new Color(0x46C85A) : PROGRESS_ERROR_COLOR);
            priorityChip.setToolTipText(sidebarText("preference"));
            left.add(priorityChip);
        }
        topRow.add(left, BorderLayout.WEST);

        var right = transparentPanel(new FlowLayout(FlowLayout.TRAILING, 5, 0));
        boolean planning = mode != null && mode.showsPlanningRoutes();
        boolean needsHost = route.needsHost();
        if (needsHost || index == 0 && (planning || (mode == AlternativeRoutesMode.OWNED_WITH_BANK && reaches))) {
            boolean usable = !planning || route.isUsableNow();
            var status = new JLabel(needsHost ? "Needs host" : usable ? (route.isViaBank() ? "Via bank" : "Usable now") : "Planning only");
            status.setFont(getRunescapeSmallFont());
            status.setForeground(needsHost ? BRAND_ORANGE : usable ? PROGRESS_COMPLETE_COLOR : Color.LIGHT_GRAY);
            status.setToolTipText(needsHost ? HostedHouse.ENTER : usable ? sidebarText("usable")
                : sidebarText("unconfirmed"));
            right.add(status);
        }
        if (route.isViaBank()) {
            // The bank detour as a compact header chip; the coin glyph on the method row below
            // marks WHICH method the detour is for. The tooltip states WHAT gets withdrawn,
            // resolved on the CLIENT thread (item names come from getItemDefinition, which
            // asserts it; the EDT crash of 2026-08-15) and swapped in when ready.
            var bankChip = new JLabel(IN_BANK.icon);
            // Connectors (a jungle bush, a dig) are bank-gated too but have no method row; the
            // placeholder names them by object so the chip never reads "for: <nothing>".
            var needs = new StringBuilder(joinLabels(route.getBankMethods()));
            for (var connector : route.getBankTransports()) {
                String text = RouteDirections.objectText(connector);
                if (text != null && needs.indexOf(text) < 0) needs.append(needs.length() == 0 ? "" : ", ").append(text);
            }
            bankChip.setToolTipText(sidebarText("bankWithdrawal", escapeHtml(needs.toString())));
            plugin.getClientThread().invokeLater(() -> {
                List<String> pickups = RouteDirections.pickupLines(plugin, route);
                if (!pickups.isEmpty()) {
                    var tip = new StringBuilder("<html>Withdraws at a bank:");
                    for (var pickup : pickups) tip.append("<br>• <b>").append(escapeHtml(pickup)).append("</b>");
                    SwingUtilities.invokeLater(() -> bankChip.setToolTipText(tip.append("</html>").toString()));
                }
            });
            right.add(bankChip);
        }
        topRow.add(right, BorderLayout.EAST);
        card.add(topRow, BorderLayout.NORTH);

        var methods = new JPanel();
        methods.setLayout(new BoxLayout(methods, BoxLayout.Y_AXIS));
        methods.setOpaque(false);
        pad(methods, 1, 8, 5, 5);
        if (!reaches) {
            methods.add(noteRow(sidebarText("stopsShort"),
                sidebarText("unreachable")));
        }
        // Each method row reveals its OWN priority control only while the pointer is over that row.
        int totalWalk = route.getTrailingWalkSteps();
        int totalSail = 0;
        for (int m = 0; m < route.getMethods().size(); m++) {
            var method = route.getMethods().get(m);
            int walk = route.walkBefore(m);
            totalWalk += walk;
            if (method.getType() == SAILING && m < route.getMethodDurations().size())
                totalSail += SailingSea.tilesFromDuration(route.getMethodDurations().get(m));
            int edge = route.methodEdgeAt(m);
            int wait = edge < 0 ? 0 : route.getPath().get(edge).getWaitTicks();
            if (wait > 0) {
                String duration = formatDuration((int) Math.ceil(wait * RouteDirections.SECONDS_PER_TICK));
                methods.add(noteRow("Wait " + duration + " for cooldown", sidebarText("waiting")));
            }
            methods.add(methodRow(method, route, walk));
        }
        if (totalWalk > 0 || route.isWalkOnly()) methods.add(distanceRow(totalWalk, false));
        if (totalSail > 0) methods.add(distanceRow(totalSail, true));
        card.add(methods, BorderLayout.CENTER);

        // The best route is the fallback whenever nothing else is selected, so hiding it never
        // shows anything else: say what the click does, not what it cannot (plan step N12).
        card.setToolTipText(sidebarText(selected ? (index == 0 ? "mapBest" : "mapHide") : "mapShow"));
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        // A click anywhere on the card (its icon controls aside) shows that route on the map.
        onRowClick(card, () -> plugin.selectRoute(index));
        return card;
    }

    /**
     * Fires the handler with true when the pointer enters the component tree and false when it
     * truly leaves it (Swing fires exit when moving onto a CHILD, so exits are checked against the
     * root's bounds). Used to reveal a route row's priority control only while hovering that row.
     */
    private static void addHoverRecursively(Component root, Consumer<Boolean> handler) {
        MouseAdapter hover = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                handler.accept(true);
            }

            @Override public void mouseExited(MouseEvent e) {
                Point p = SwingUtilities.convertPoint((Component) e.getSource(), e.getPoint(), root);
                if (!root.contains(p)) handler.accept(false);
            }
        };
        listenToRow(root, hover, true);
    }

    /** Total distance for the walking or sailing legs of a route. */
    private static JPanel distanceRow(int tiles, boolean sailing) {
        var row = transparentPanel(new BorderLayout(5, 0));
        var dot = new JLabel(dot(sailing ? SAIL_DOT_COLOUR : WALK_DOT_COLOUR));
        dot.setToolTipText(sailing ? "Sailing" : "Walking");
        row.add(verticallyCentered(dot), BorderLayout.WEST);

        String label = sailing ? "Sail" : "Walk";
        if (tiles > 0) label += " <font color='#9E9E9E'>" + tiles + " tiles</font>";
        JLabel text = wrappedLabel(label);
        text.setVerticalAlignment(SwingConstants.CENTER);
        text.setToolTipText(sidebarText(sailing ? "sailing" : "walking"));
        row.add(text, BorderLayout.CENTER);
        return row;
    }

    private static void addMarker(JPanel row, JLabel marker) {
        marker.setAlignmentY(Component.CENTER_ALIGNMENT);
        pad(marker, 0, 3, 0, 0);
        row.add(marker);
    }

    /**
     * A route-card method row: category dot plus wrapped label plus the priority control.
     * Methods whose required item must first be withdrawn from the bank get a bank glyph, so it
     * is clear which method the route's bank detour is for. {@code walkBefore} tiles of walking to
     * reach the method go into the tooltip.
     */
    private JPanel methodRow(TeleportMethod method, RouteOption route, int walkBefore) {
        var row = transparentPanel(new BorderLayout(5, 0));

        var dot = new JLabel(methodDot(method));
        dot.setAlignmentY(Component.CENTER_ALIGNMENT);
        dot.setToolTipText(method.getType() == TELEPORTATION_ITEM
            ? (method.isConsumable() ? sidebarText("charged") : "Item (permanent: reusable)") : method.category());
        MethodAvailability status = unavailable.get(method);
        boolean bankGated = route.getBankMethods().contains(method);
        // The dot and any inline glyphs form a left-to-right box, centred against each other; the
        // whole box is then centred vertically against the (possibly two-line) label.
        var west = new JPanel();
        west.setLayout(new BoxLayout(west, BoxLayout.X_AXIS));
        west.setOpaque(false);
        west.add(dot);
        // Network methods carry their real glyph inline after the dot (like the bank marker and
        // the overlay's fairy-ring step), so "C K S" reads as a fairy-ring code at a glance.
        String networkGlyph = method.getType() == FAIRY_RING ? "fairy_ring" : method.getType() == SPIRIT_TREE ? "spirit_tree" : null;
        if (networkGlyph != null) {
            var glyph = new JLabel(destinationIcon(networkGlyph));
            glyph.setToolTipText(method.category());
            addMarker(west, glyph);
        }
        if (bankGated) {
            var bankMarker = new JLabel(IN_BANK.icon);
            // Client-thread resolution, same as the header chip: item names assert it.
            bankMarker.setToolTipText(sidebarText("bankItem"));
            plugin.getClientThread().invokeLater(() -> {
                String pickup = RouteDirections.pickupLineFor(plugin, route, method);
                if (pickup != null) {
                    SwingUtilities.invokeLater(() -> bankMarker.setToolTipText(
                        "<html>From your bank: <b>" + escapeHtml(pickup) + "</b></html>"));
                }
            });
            addMarker(west, bankMarker);
        }
        // The availability map records IN_BANK in every mode; on a route it is already shown by
        // the bank marker above, so only add the status marker for other, distinct reasons.
        if (status != null && !bankGated) {
            JLabel statusMarker = statusMarker(plugin, status, method);
            addMarker(west, statusMarker);
        }
        row.add(verticallyCentered(west), BorderLayout.WEST);

        // No per-row step counts: the card's walk row totals every leg, and this row's tooltip
        // still carries its own walk-to-reach detail. Route rows sit without their category header,
        // so network methods name their vehicle ("Balloon to Varrock", not a bare "Varrock").
        JLabel text = wrappedLabel(escapeHtml(method.routeLabel()));
        text.setVerticalAlignment(SwingConstants.CENTER);
        text.setToolTipText(walkBefore > 0
            ? "<html>Walk " + walkBefore + " tiles to reach this method.<br>" + methodTooltipBody(method) + "</html>"
            : methodTooltip(method));
        row.add(text, BorderLayout.CENTER);

        // Shows the method's CURRENT tier: near-invisible dash at rest when normal (so the row
        // stays quiet), the stacked arrows when a preference is set. Hovering the row brightens
        // it; clicking opens the priority menu (prefer/avoid tiers; exclude at the bottom).
        MethodPriority cardTier = plugin.getMethodPriority(method);
        var priority = new IconActionLabel(cardTier == MethodPriority.NORMAL ? PRIORITY_NEUTRAL_DIM.icon : priorityIcon(cardTier, false),
            priorityIcon(cardTier, true),
            "Priority: " + cardTier.label + ", click to change",
            anchor -> priorityMenu.accept(anchor, method));
        var actionWrap = transparentPanel(new GridBagLayout());
        actionWrap.setPreferredSize(new Dimension(CONTROL_SIZE, CONTROL_SIZE));
        actionWrap.add(control(priority));
        row.add(actionWrap, BorderLayout.EAST);

        // Reveal only this row's control on hover, not the whole card.
        MethodPriority hoverTier = cardTier;
        addHoverRecursively(row, hovered -> priority.setRestIcon(hovered ? priorityIcon(hoverTier, true)
                : (hoverTier == MethodPriority.NORMAL ? PRIORITY_NEUTRAL_DIM.icon : priorityIcon(hoverTier, false))));
        return row;
    }
}

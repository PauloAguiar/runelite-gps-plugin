package gps;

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
    private Set<Integer> shownTargets = Set.of();
    private final Set<String> expandedChoices = new HashSet<>();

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
        add(headerHolder, BorderLayout.NORTH);
        add(scrollingRows(listWrapper), BorderLayout.CENTER);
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
        Set<Integer> targets = plugin.getPathTargets();
        if (!shownTargets.equals(targets) || !hasTarget) expandedChoices.clear();
        shownTargets = targets;
        var groups = RouteCardGroup.of(routes, unavailable, plugin::routeAdjustmentSeconds);
        headerHolder.removeAll();
        if (hasTarget || calculating || !routes.isEmpty()) headerHolder.add(header(groups.size(), calculating));
        headerHolder.revalidate();
        headerHolder.repaint();
        listPanel.removeAll();
        for (int rank = 0; rank < groups.size(); rank++) {
            listPanel.add(card(rank, groups.get(rank), selected));
            listPanel.add(verticalGap(6));
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    /**
     * Whether the found routes already span more than {@link #LONG_ROUTE_MULTIPLE} times the
     * cheapest: the good options are in and fully usable, and the search is grinding out longer
     * alternatives, so the busy note says so instead of a bare "calculating".
     */
    static boolean searchingLongerRoutes(List<RouteOption> routes) {
        var costs = routes.stream().mapToInt(RouteOption::getTotalCost).summaryStatistics();
        return costs.getMax() > (long) costs.getMin() * LONG_ROUTE_MULTIPLE;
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
        var title = smallLabel(calculating && count == 0 ? "Routes" : "Routes (" + count + ")", BRAND_ORANGE);
        title.setFont(getRunescapeBoldFont());
        titleRow.add(title, BorderLayout.WEST);
        if (calculating) {
            boolean longer = searchingLongerRoutes(routes);
            var busy = smallLabel(longer ? "longer routes…" : "calculating…", Color.GRAY);
            busy.setIcon(BANNER_BUSY.icon);
            busy.setIconTextGap(4);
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

    private JPanel card(int rankIndex, RouteCardGroup group, RouteOption shown) {
        boolean grouped = group.alternateIndex() >= 0;
        int index = grouped && routes.get(group.alternateIndex()) == shown ? group.alternateIndex() : group.firstIndex();
        RouteOption route = routes.get(index);
        boolean selected = route == shown;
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
        var rank = smallLabel(Integer.toString(rankIndex + 1), Color.GRAY);
        rank.setIcon(selected ? SHOW_ACTIVE.icon : SHOW.icon);
        rank.setIconTextGap(1);
        left.add(rank);
        AlternativeRoutesMode mode = plugin.getRoutesMode();
        boolean hypothetical = mode == AlternativeRoutesMode.ALL_EVERYTHING && !route.isUsableNow();
        String time = RouteDirections.formatDuration(route.etaSeconds());
        var eta = new JLabel(route.isOncePacked() ? time + " once packed" : time, CLOCK.icon, SwingConstants.LEADING);
        eta.setIconTextGap(3);
        pad(eta, 0, 12, 0, 0);
        eta.setFont(getRunescapeBoldFont());
        eta.setForeground(selected ? BRAND_ORANGE : Color.WHITE);
        String estimate = !reaches ? "closest" : route.isOncePacked() ? "packed" : hypothetical ? "hypothetical" : "eta";
        eta.setToolTipText(sidebarText(estimate));
        left.add(eta);
        // Show how priorities rank alternatives after the fastest usable recommendation.
        int adjustment = plugin.routeAdjustmentSeconds(route);
        if (adjustment != 0) {
            var priorityChip = smallLabel(MethodPriority.chipText(adjustment),
                adjustment < 0 ? new Color(0x46C85A) : PROGRESS_ERROR_COLOR);
            pad(priorityChip, 0, 4, 0, 0);
            priorityChip.setToolTipText(sidebarText("preference"));
            left.add(priorityChip);
        }
        topRow.add(left, BorderLayout.WEST);

        var right = transparentPanel(new FlowLayout(FlowLayout.TRAILING, 5, 0));
        boolean planning = mode != null && mode.showsPlanningRoutes();
        boolean needsHost = route.needsHost();
        if (needsHost || rankIndex == 0 && (planning || (mode == AlternativeRoutesMode.OWNED_WITH_BANK && reaches))) {
            boolean usable = !planning || route.isUsableNow();
            var status = smallLabel(needsHost ? "Needs host" : usable ? (route.isViaBank() ? "Via bank" : "Usable now") : "Planning only",
                needsHost ? BRAND_ORANGE : usable ? PROGRESS_COMPLETE_COLOR : Color.LIGHT_GRAY);
            status.setToolTipText(needsHost ? HostedHouse.ENTER : usable ? sidebarText("usable")
                : sidebarText("unconfirmed"));
            right.add(status);
        }
        if (route.isViaBank()) {
            // The bank detour as a compact header chip; the coin glyph on the method row below
            // marks WHICH method the detour is for. The tooltip states WHAT gets withdrawn,
            // resolved on the CLIENT thread (item names come from getItemDefinition, which
            // asserts it; the EDT crash of 2026-08-15) and swapped in when ready.
            // Connectors (a jungle bush, a dig) are bank-gated too but have no method row; the
            // placeholder names them by object so the chip never reads "for: <nothing>".
            Set<String> needs = new LinkedHashSet<>();
            for (var method : route.getBankMethods()) needs.add(method.label());
            for (var connector : route.getBankTransports()) {
                String text = RouteDirections.objectText(connector);
                if (text != null) needs.add(text);
            }
            right.add(bankMarker(sidebarText("bankWithdrawal", escapeHtml(String.join(", ", needs))),
                () -> RouteDirections.pickupLines(plugin, route)));
        }
        topRow.add(right, BorderLayout.EAST);
        card.add(topRow, BorderLayout.NORTH);

        var methods = column(cardBg);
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
                String duration = RouteDirections.formatDuration((int) Math.ceil(wait * RouteDirections.SECONDS_PER_TICK));
                methods.add(noteRow("Wait " + duration + " for cooldown", sidebarText("waiting")));
            }
            if (!grouped) methods.add(methodRow(method, route, walk, null));
        }
        int choicePosition = methods.getComponentCount();
        if (totalWalk > 0 || route.isWalkOnly()) methods.add(distanceRow(totalWalk, false));
        if (totalSail > 0) methods.add(distanceRow(totalSail, true));
        card.add(methods, BorderLayout.CENTER);

        // The best route is the fallback whenever nothing else is selected, so hiding it never
        // shows anything else: say what the click does, not what it cannot (plan step N12).
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (grouped) {
            var disclosure = routeButton(sidebarText("spellOrTablet", escapeHtml(group.label())));
            card.setToolTipText(sidebarText("chooseTeleport"));
            onRowClick(card, () -> disclosure.doClick(0));
            // Install the child controls after wiring the card so each click has exactly one action.
            methods.add(teleportChoices(group, shown, disclosure), choicePosition);
        }
        else {
            card.setToolTipText(sidebarText(selected ? (index == 0 ? "mapBest" : "mapHide") : "mapShow"));
            onRowClick(card, () -> plugin.selectRoute(index));
        }
        return card;
    }

    private static JButton routeButton(String label) {
        var button = new JButton(label);
        button.setHorizontalAlignment(SwingConstants.LEADING);
        button.setContentAreaFilled(false);
        button.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
        button.setForeground(LIGHT_GRAY_COLOR);
        button.setFont(getRunescapeSmallFont());
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    private JPanel teleportChoices(RouteCardGroup group, RouteOption shown, JButton disclosure) {
        var choices = transparentPanel(new GridLayout(0, 1));
        pad(choices, 0, 8, 0, 0);
        String key = group.label();
        for (int index : new int[] {group.firstIndex(), group.alternateIndex()}) {
            var route = routes.get(index);
            var method = route.getMethods().get(0);
            var button = routeButton(method.getType() == TELEPORTATION_SPELL ? "Cast spell" : "Use tablet");
            if (route == shown) {
                button.setIcon(SHOW_ACTIVE.icon);
                button.setForeground(BRAND_ORANGE);
            }
            button.addActionListener(e -> plugin.selectRoute(index));
            choices.add(methodRow(method, route, route.walkBefore(0), button));
        }
        Runnable update = () -> {
            boolean open = expandedChoices.contains(key);
            choices.setVisible(open);
            disclosure.setIcon(open ? CHEVRON_DOWN.icon : CHEVRON_RIGHT.icon);
            disclosure.setToolTipText(sidebarText("chooseTeleport"));
        };
        disclosure.addActionListener(e -> {
            if (!expandedChoices.remove(key)) expandedChoices.add(key);
            update.run();
        });
        update.run();
        var section = transparentPanel(new BorderLayout());
        section.add(disclosure, BorderLayout.NORTH);
        section.add(choices, BorderLayout.CENTER);
        return section;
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
        row.add(verticallyCentered(iconLabel(dot(sailing ? SAIL_DOT_COLOUR : WALK_DOT_COLOUR), sailing ? "Sailing" : "Walking")), BorderLayout.WEST);

        String label = sailing ? "Sail" : "Walk";
        if (tiles > 0) label += sidebarText("distance", tiles);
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

    private static JLabel iconLabel(Icon icon, String tooltip) {
        var label = new JLabel(icon);
        label.setToolTipText(tooltip);
        return label;
    }

    /** Item names resolve on the client thread. Replace the immediate fallback on Swing's thread. */
    private JLabel bankMarker(String fallback, Supplier<List<String>> pickups) {
        JLabel label = iconLabel(IN_BANK.icon, fallback);
        plugin.getClientThread().invokeLater(() -> {
            var details = new StringJoiner("");
            for (String line : pickups.get()) details.add(sidebarText("pickupLine", escapeHtml(line)));
            if (details.length() > 0) SwingUtilities.invokeLater(() -> label.setToolTipText(sidebarText("pickupList", details)));
        });
        return label;
    }

    /**
     * A route-card method row: category dot plus wrapped label plus the priority control.
     * Methods whose required item must first be withdrawn from the bank get a bank glyph, so it
     * is clear which method the route's bank detour is for. {@code walkBefore} tiles of walking to
     * reach the method go into the tooltip.
     */
    private JPanel methodRow(TeleportMethod method, RouteOption route, int walkBefore, JButton choice) {
        var row = transparentPanel(new BorderLayout(5, 0));

        var dot = iconLabel(methodDot(method), method.getType() == TELEPORTATION_ITEM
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
            addMarker(west, iconLabel(destinationIcon(networkGlyph), method.category()));
        }
        if (bankGated) {
            addMarker(west, bankMarker(sidebarText("bankItem"), () -> {
                String pickup = RouteDirections.pickupLineFor(plugin, route, method);
                return pickup == null ? List.of() : List.of(pickup);
            }));
        }
        // The availability map records IN_BANK in every mode; on a route it is already shown by
        // the bank marker above, so only add the status marker for other, distinct reasons.
        else if (status != null) addMarker(west, statusMarker(plugin, status, method));
        row.add(verticallyCentered(west), BorderLayout.WEST);

        // No per-row step counts: the card's walk row totals every leg, and this row's tooltip
        // still carries its own walk-to-reach detail. Route rows sit without their category header,
        // so network methods name their vehicle ("Balloon to Varrock", not a bare "Varrock").
        JComponent text = choice;
        if (choice == null) {
            JLabel label = wrappedLabel(escapeHtml(method.routeLabel()));
            label.setVerticalAlignment(SwingConstants.CENTER);
            text = label;
        }
        else onRowClick(west, () -> choice.doClick(0));
        text.setToolTipText(methodTooltip(method, walkBefore));
        row.add(text, BorderLayout.CENTER);

        // Shows the method's CURRENT tier: near-invisible dash at rest when normal (so the row
        // stays quiet), the stacked arrows when a preference is set. Hovering the row brightens
        // it; clicking opens the priority menu (prefer/avoid tiers; exclude at the bottom).
        MethodPriority cardTier = plugin.getMethodPriority(method);
        var priority = priorityControl(method, cardTier, true,
            anchor -> priorityMenu.accept(anchor, method));
        row.add(verticallyCentered(control(priority)), BorderLayout.EAST);

        // Reveal only this row's control on hover, not the whole card.
        ImageIcon rest = (ImageIcon) priority.getIcon();
        addHoverRecursively(row, hovered -> priority.setRestIcon(hovered ? priorityIcon(cardTier, true) : rest));
        return row;
    }
}

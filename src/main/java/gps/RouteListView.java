package gps;

import java.awt.*;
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
    private RouteOption shownRoute;
    private RouteOption preview;
    private final List<Runnable> previewStyles = new ArrayList<>();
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
        add(scrollingRows(listWrapper));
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
        shownRoute = selected;
        Set<Integer> targets = plugin.getPathTargets();
        if (!shownTargets.equals(targets) || !hasTarget) {
            expandedChoices.clear();
            preview = null;
        }
        if (preview != null) preview = routes.stream().filter(r -> r.isOncePacked() && (r == preview || r.sameJourney(preview)))
            .findFirst().orElse(preview);
        previewStyles.clear();
        shownTargets = Set.copyOf(targets);
        var groups = RouteCardGroup.of(routes, unavailable, plugin::routeAdjustmentSeconds);
        headerHolder.removeAll();
        if (hasTarget || calculating || !routes.isEmpty()) headerHolder.add(header(groups.size(), calculating));
        relayout(headerHolder);
        listPanel.removeAll();
        if (hasTarget && plugin.previousPickUnavailable()) listPanel.add(wrappedLabel(sidebarText("previousPick")));
        if (hasTarget || !groups.isEmpty()) showSections(groups, calculating);
        relayout(listPanel);
    }

    private void showSections(List<RouteCardGroup> groups, boolean calculating) {
        var mode = plugin.getRoutesMode();
        var sections = com.google.common.collect.ArrayListMultimap.<String, RouteCardGroup>create();
        for (var group : groups) {
            var route = group.first;
            String key = route.fromHere(mode) ? "live" : route.needsHost() ? "host" : route.isOncePacked() ? "packed" : "missing";
            sections.put(key, group);
        }
        var live = sections.get("live");
        if (!live.isEmpty()) {
            var primary = live.remove(0); // The planner has already ranked the recommendation.
            sortCards(live);
            boolean reaches = plugin.routeReachesTarget(primary.first);
            String badge = !reaches ? "Closest point found" : live.stream().anyMatch(g -> plugin.routeReachesTarget(g.first)
                && g.first.etaSeconds() < primary.first.etaSeconds()) ? "Recommended" : "Fastest";
            listPanel.add(smallLabel("From here", BRAND_ORANGE));
            addCard(listPanel, primary, badge);
            // Keep a player's active alternative visible, including the second member of a spell/tablet card.
            var next = live.stream().filter(g -> shownRoute != null && (g.first == shownRoute || g.alternate == shownRoute)).findFirst()
                .orElse(live.isEmpty() || !plugin.routeReachesTarget(live.get(0).first) ? null : live.get(0));
            if (next != null) {
                addCard(listPanel, next, null);
                live.remove(next);
            }
            addOverflow("More routes from here", live);
        }
        addOverflow("Needs a host", sections.get("host"));
        if (mode == AlternativeRoutesMode.OWNED_INVENTORY) return;
        boolean open = plugin.isGearPlanningOpen();
        var gear = routeButton(sidebarText("gearTitle"));
        gear.setForeground(BRAND_ORANGE);
        gear.setIcon(open ? CHEVRON_DOWN.icon : CHEVRON_RIGHT.icon);
        gear.addActionListener(e -> plugin.setGearPlanningOpen(!open));
        listPanel.add(gear);
        if (!open) return;
        boolean includeMissing = plugin.isMissingGearIncluded();
        String caption = sidebarText("gearMissing");
        var missing = check(wrapHtml(caption, 115), includeMissing, plugin::setMissingGearIncluded);
        missing.setFont(getRunescapeSmallFont());
        missing.setOpaque(false);
        missing.setFocusPainted(true);
        missing.getAccessibleContext().setAccessibleName(caption);
        listPanel.add(missing);
        var owned = sections.get("packed");
        var locked = sections.get("missing");
        if (owned.isEmpty() && (!includeMissing || locked.isEmpty())) {
            listPanel.add(wrappedLabel(sidebarText(calculating || plugin.isGearPlanningBusy() ? "gearSearching" : "gearNone")));
            return;
        }
        listPanel.add(wrappedLabel(sidebarText("gearTiming")));
        sortCards(owned);
        int visible = Math.min(2, owned.size());
        for (var group : owned.subList(0, visible)) addCard(listPanel, group, null);
        addOverflow("More packed routes", owned.subList(visible, owned.size()));
        if (includeMissing && !locked.isEmpty()) {
            listPanel.add(smallLabel(sidebarText("gearUnavailable"), BRAND_ORANGE));
            sortCards(locked);
            for (var group : locked) addCard(listPanel, group, null);
        }
    }

    private void sortCards(List<RouteCardGroup> members) {
        members.sort(Comparator.<RouteCardGroup, Boolean>comparing(g -> !plugin.routeReachesTarget(g.first))
            .thenComparingInt(g -> g.first.getRawCost()));
    }

    private void addOverflow(String name, List<RouteCardGroup> members) {
        if (members.isEmpty()) return;
        var body = column(DARK_GRAY_COLOR);
        listPanel.add(disclosure(name, name + " (" + members.size() + ")", body));
        listPanel.add(body);
        for (var group : members) addCard(body, group, null);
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

        var titleRow = fullWidth(row(5), Integer.MAX_VALUE);
        var title = smallLabel(calculating && count == 0 ? "Routes" : "Routes (" + count + ")", BRAND_ORANGE);
        title.setFont(getRunescapeBoldFont());
        titleRow.add(title, BorderLayout.WEST);
        if (calculating) {
            boolean longer = searchingLongerRoutes(routes);
            var busy = smallLabel(longer ? "longer routes…" : "calculating…", Color.GRAY);
            busy.setIcon(BANNER_BUSY.icon);
            busy.setIconTextGap(4);
            busy.setToolTipText(sidebarText(longer ? "longSearch" : "calculating"));
            titleRow.add(busy, BorderLayout.EAST);
        }
        section.add(titleRow);

        var controls = panel(new FlowLayout(FlowLayout.CENTER, 6, 0), DARK_GRAY_COLOR);
        pad(controls, 6, 0, 0, 0);
        fullWidth(controls, Integer.MAX_VALUE);
        if (!calculating && !routes.isEmpty() && plugin.canLoadMoreRoutes())
            controls.add(controlButton(SHOW_MORE, SHOW_MORE_HOVER, "moreRoutes", plugin::loadMoreRoutes));
        if (!calculating) controls.add(controlButton(CTRL_REFRESH, CTRL_REFRESH_HOVER, "recalculate", plugin::recomputeAlternatives));
        controls.add(controlButton(CTRL_CLEAR, CTRL_CLEAR_HOVER, "clear", plugin::clearTarget));
        section.add(controls);
        return section;
    }

    /** A bordered, colour-icon control button (rollover swaps the icon; the panel lifts on hover). */
    private static JButton controlButton(Glyph icon, Glyph hover, String tooltipKey, Runnable action) {
        var button = subtleButton(new JButton(icon.icon), 12);
        button.setRolloverIcon(hover.icon);
        button.setToolTipText(sidebarText(tooltipKey));
        button.addActionListener(e -> action.run());
        return button;
    }

    private void addCard(JPanel body, RouteCardGroup group, String badge) {
        // Capture the very page the user clicks, even when a refresh is queued on the client thread.
        Set<Integer> targets = shownTargets;
        RouteOption shown = shownRoute;
        boolean grouped = group.alternate != null;
        RouteOption route = grouped && group.alternate == shown ? shown : group.first;
        boolean selected = route == shown;
        boolean packed = route.isOncePacked() && !route.needsHost();
        // The live navigation pin stays on its route while a packed preview gets a full outline.
        var card = fullWidth(panel(new BorderLayout(), DARKER_GRAY_COLOR), Integer.MAX_VALUE);

        var topRow = transparentPanel(new BorderLayout());
        // Left inset 4 (not the methods' 8): the pin glyph is centred in its 16px canvas while the
        // method dots start at their canvas edge, so the smaller inset lines the pin up with the
        // dot column below.
        pad(topRow, 4, 4, 2, 5);

        boolean reaches = plugin.routeReachesTarget(route);
        // Elapsed time stays readable even when the player adds a ranking adjustment.
        var left = transparentPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        var mode = plugin.getRoutesMode();
        boolean hypothetical = mode == AlternativeRoutesMode.ALL_EVERYTHING && !route.isUsableNow();
        String time = RouteDirections.formatDuration(route.etaSeconds());
        var eta = new JLabel(time + (route.isOncePacked() ? " if packed" : route.isViaBank() ? " with bank stop" : ""), CLOCK.icon, SwingConstants.LEADING);
        eta.setIconTextGap(3);
        pad(eta, 0, SHOW.icon.getIconWidth(), 0, 0);
        eta.setFont(getRunescapeBoldFont());
        String estimate = !reaches ? "closest" : route.isOncePacked() ? "packed" : hypothetical ? "hypothetical" : "eta";
        eta.setToolTipText(bankHint(route, estimate));
        left.add(eta);
        // Show the adjustment separately from the elapsed travel time.
        int adjustment = plugin.routeAdjustmentSeconds(route);
        if (adjustment != 0) {
            var priorityChip = smallLabel(MethodPriority.chipText(adjustment), adjustment < 0 ? new Color(0x46C85A) : PROGRESS_ERROR_COLOR);
            pad(priorityChip, 0, 4, 0, 0);
            priorityChip.setToolTipText(sidebarText("preference"));
            left.add(priorityChip);
        }
        topRow.add(left, BorderLayout.WEST);

        var right = transparentPanel(new FlowLayout(FlowLayout.TRAILING, 2, 0));
        if (route.needsHost()) right.add(smallLabel("Needs host", BRAND_ORANGE));
        if (route.isViaBank() || route.isOncePacked())
            // The bank detour as a compact header chip; the coin glyph on the method row below
            // marks WHICH method the detour is for. The tooltip states WHAT gets withdrawn,
            // resolved on the CLIENT thread (item names come from getItemDefinition, which
            // asserts it; the EDT crash of 2026-08-15) and swapped in when ready.
            // Connectors (a jungle bush, a dig) are bank-gated too but have no method row; the
            // placeholder names them by object so the chip never reads "for: <nothing>".
            right.add(bankMarker(route));
        topRow.add(right, BorderLayout.EAST);
        var tag = smallLabel(packed ? "Preview" : badge, packed ? BRAND_ORANGE : LIGHT_GRAY_COLOR);
        pad(tag, 0, 4, 0, 0);
        if ("Recommended".equals(badge)) tag.setToolTipText(sidebarText("recommended"));
        topRow.add(tag, BorderLayout.NORTH);
        card.add(topRow, BorderLayout.NORTH);

        var methods = column(DARKER_GRAY_COLOR);
        methods.setOpaque(false);
        pad(methods, 1, 8, 5, 5);
        if (!reaches) methods.add(noteRow(sidebarText("stopsShort"), sidebarText("unreachable")));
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
                String duration = RouteDirections.formatTicks(wait);
                methods.add(noteRow("Wait " + duration + " for cooldown", sidebarText("waiting")));
            }
            if (!grouped) methods.add(methodRow(method, route, walk, null));
        }
        int choicePosition = methods.getComponentCount();
        if (totalWalk > 0 || route.isWalkOnly()) methods.add(distanceRow(totalWalk, false));
        if (totalSail > 0) methods.add(distanceRow(totalSail, true));
        card.add(methods);

        // The best route is the fallback whenever nothing else is selected, so hiding it never
        // shows anything else: say what the click does, not what it cannot (plan step N12).
        JButton pick;
        if (grouped) {
            var choices = teleportChoices(group, shown, targets);
            pick = disclosure(group.label, sidebarText("spellOrTablet", escapeHtml(group.label)), choices);
            pick.setIconTextGap(-2);
            pick.setToolTipText(sidebarText("chooseTeleport"));
            if (packed) pick.addActionListener(e -> preview(group, route));
            onRowClick(card, () -> pick.doClick(0));
            methods.add(choices, choicePosition);
            methods.add(pick, choicePosition);
        }
        else if (packed || route.fromHere(mode)) {
            pick = routeButton(null);
            String hint = packed ? "preview" : !selected ? "mapShow" : route == routes.get(0) ? "mapBest" : "mapHide";
            pick.setToolTipText(sidebarText(hint));
            pick.getAccessibleContext().setAccessibleName(pick.getToolTipText());
            pick.addActionListener(e -> {
                if (packed) preview(group, route);
                else plugin.selectRoute(route, targets);
            });
            pick.setIcon((packed ? IN_BANK : selected ? SHOW_ACTIVE : SHOW).icon);
            eta.setBorder(null);
            left.add(pick, 0);
            onRowClick(card, () -> pick.doClick(0));
        }
        else pick = null;
        if (pick != null) {
            card.setToolTipText(pick.getToolTipText());
            card.setCursor(HAND);
        }
        Runnable style = () -> {
            boolean active = packed && preview != null && (preview == group.first || preview == group.alternate);
            Color fill = selected || active ? DARK_GRAY_HOVER_COLOR : DARKER_GRAY_COLOR;
            card.setBackground(fill);
            card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(active ? BRAND_ORANGE : new Color(0x3A3A3A)),
                BorderFactory.createMatteBorder(0, 3, 0, 0, selected || active ? BRAND_ORANGE : fill)));
            eta.setForeground(selected || active ? BRAND_ORANGE : Color.WHITE);
            tag.setVisible(active || badge != null);
        };
        style.run();
        if (packed) {
            previewStyles.add(style);
            if (!route.isRoundTrip()) {
                var bank = routeButton("Bank for this route");
                bank.setToolTipText(bankHint(route, "packAtBank"));
                bank.addActionListener(e -> {
                    preview(group, route);
                    plugin.selectRoute(preview, targets);
                });
                methods.add(bank);
            }
        }
        if (route.isOncePacked() && route.isRoundTrip()) methods.add(noteRow("Pack before starting this loop", sidebarText("packLoop")));
        // BoxLayout uses each child's alignment to position the entire row inside this column.
        for (Component row : methods.getComponents()) ((JComponent) row).setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(card);
        body.add(verticalGap(5));
    }

    private void preview(RouteCardGroup group, RouteOption fallback) {
        if (preview == null || preview != group.first && preview != group.alternate) selectPreview(fallback);
    }

    private void selectPreview(RouteOption route) {
        preview = route;
        previewStyles.forEach(Runnable::run);
        relayout(listPanel);
    }

    private String bankHint(RouteOption route, String key) {
        return sidebarText(key) + bankStatus(route, " ");
    }

    private String bankStatus(RouteOption route, String separator) {
        if (!route.isViaBank() && !route.isOncePacked()) return "";
        String source = plugin.isBankRestored() ? "savedItems" : plugin.needsBankSync() ? "partialItems" : null;
        return source == null ? "" : separator + sidebarText(source);
    }

    private static JButton routeButton(String label) {
        var button = new JButton(label);
        for (String action : List.of("pressed", "released"))
            button.getInputMap().put(KeyStroke.getKeyStroke(action + " ENTER"), action);
        button.setHorizontalAlignment(SwingConstants.LEADING);
        button.setContentAreaFilled(false);
        pad(button, 1, 0, 1, 0);
        button.setForeground(LIGHT_GRAY_COLOR);
        button.setFont(getRunescapeSmallFont());
        button.setCursor(HAND);
        return button;
    }

    private JPanel teleportChoices(RouteCardGroup group, RouteOption shown, Set<Integer> targets) {
        var choices = transparentPanel(new GridLayout(0, 1));
        pad(choices, 0, 8, 0, 0);
        for (var route : List.of(group.first, group.alternate)) {
            var method = route.getMethods().get(0);
            var button = routeButton(method.getType() == TELEPORTATION_SPELL ? "Cast spell" : "Use tablet");
            if (route == shown) {
                button.setIcon(SHOW_ACTIVE.icon);
                button.setForeground(BRAND_ORANGE);
            }
            boolean packed = route.isOncePacked();
            if (packed) {
                button.setText(method.getType() == TELEPORTATION_SPELL ? "Spell" : "Tablet");
                Runnable style = () -> button.setForeground(route == preview ? BRAND_ORANGE : LIGHT_GRAY_COLOR);
                previewStyles.add(style);
                style.run();
                button.addActionListener(e -> selectPreview(route));
            }
            else button.addActionListener(e -> plugin.selectRoute(route, targets));
            button.setEnabled(!route.needsHost() && (packed || route.fromHere(plugin.getRoutesMode())));
            choices.add(methodRow(method, route, route.walkBefore(0), button));
        }
        return choices;
    }

    private JButton disclosure(String key, String label, JPanel body) {
        var button = routeButton(label);
        Runnable update = () -> {
            boolean open = expandedChoices.contains(key);
            body.setVisible(open);
            button.setIcon(open ? CHEVRON_DOWN.icon : CHEVRON_RIGHT.icon);
        };
        button.addActionListener(e -> {
            if (!expandedChoices.remove(key)) expandedChoices.add(key);
            update.run();
        });
        update.run();
        return button;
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
        row.add(text);
        return row;
    }

    private static void addMarker(JPanel row, JLabel marker) {
        marker.setAlignmentY(Component.CENTER_ALIGNMENT);
        pad(marker, 0, 3, 0, 0);
        row.add(marker);
    }

    /** Item names resolve on the client thread. Replace the immediate fallback on Swing's thread. */
    private JLabel bankMarker(RouteOption route) {
        JLabel label = iconLabel(IN_BANK.icon, bankHint(route, route.isOncePacked() ? "packed" : "bankItem"));
        plugin.getClientThread().invokeLater(() -> {
            var details = new StringJoiner("");
            for (String line : RouteDirections.pickupLines(plugin, route))
                details.add(sidebarText("pickupLine", escapeHtml(line)));
            if (details.length() > 0) {
                String heading = sidebarText(route.isOncePacked() ? "packedSupplies" : "bankSupplies");
                String tooltip = sidebarText("pickupList", heading, details, bankStatus(route, "<br>"));
                SwingUtilities.invokeLater(() -> label.setToolTipText(tooltip));
            }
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
            ? sidebarText(method.isConsumable() ? "charged" : "permanent") : method.category());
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
        if (networkGlyph != null) addMarker(west, iconLabel(destinationIcon(networkGlyph), method.category()));
        if (bankGated) addMarker(west, bankMarker(route));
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

        text.setToolTipText(choice != null && route.isOncePacked() ? sidebarText("preview") : methodTooltip(method, walkBefore));
        row.add(text);

        // Shows the method's CURRENT tier: near-invisible dash at rest when normal (so the row
        // stays quiet), the stacked arrows when a preference is set. Hovering the row brightens
        // it; clicking opens the priority menu (prefer/avoid tiers; exclude at the bottom).
        MethodPriority cardTier = plugin.getMethodPriority(method);
        var priority = priorityControl(method, cardTier, true, anchor -> priorityMenu.accept(anchor, method));
        row.add(verticallyCentered(control(priority)), BorderLayout.EAST);

        // Reveal only this row's control on hover, not the whole card.
        priority.highlightWithin(row);
        if (choice != null) onRowClick(row, () -> choice.doClick(0));
        return row;
    }
}

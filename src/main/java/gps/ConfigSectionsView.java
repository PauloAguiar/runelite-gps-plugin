package gps;

import java.awt.*;
import java.awt.image.*;
import java.util.List;
import java.util.function.*;
import javax.swing.*;
import javax.swing.border.*;
import lombok.RequiredArgsConstructor;
import net.runelite.client.config.*;
import net.runelite.client.ui.*;
import net.runelite.client.util.*;

import static gps.PanelWidgets.*;
import static net.runelite.client.ui.ColorScheme.*;

/**
 * The "Travel options" configuration sections (panel series P2, out of the panel class): the
 * player-stated facts routing cannot detect on its own (the house, the wilderness policy, the
 * walking and bank biases, balloons, sailing, planted spirit trees), each a collapsible section
 * whose header chip summarises its state. The controls ARE the plugin's config items: a checkbox
 * or spinner is built from the item's key, takes its label and tooltip from the item's name and
 * description (hidden items, so that text shows nowhere else; the plugin reads them from the
 * ConfigManager's descriptor, since shipped code may not use reflection), reads the stored value
 * by key and writes the key back through the ConfigManager; any change regenerates the routes.
 */
@RequiredArgsConstructor final class ConfigSectionsView {
    private static final int LABEL_WIDTH = 168;

    private final ShortestPathPlugin plugin;
    // Rebuilds the sections slot after a header toggle.
    private final Runnable refresh;
    // Rebuilds the sections and the notes strip after a spinner change (the chip and the banner track it).
    private final Runnable refreshAll;

    private boolean pohExpanded;
    private boolean furnitureExpanded;
    private boolean nexusExpanded;
    private boolean houseSettingsExpanded;
    private boolean mountsExpanded;
    private boolean wildernessExpanded;
    private boolean walkingExpanded;
    private boolean bankExpanded;
    private boolean balloonExpanded;
    private boolean sailingExpanded;
    private boolean spiritTreeExpanded;

    void collapse() {
        pohExpanded = furnitureExpanded = nexusExpanded = houseSettingsExpanded = mountsExpanded = false;
        wildernessExpanded = walkingExpanded = bankExpanded = false;
        balloonExpanded = sailingExpanded = spiritTreeExpanded = false;
    }

    /** The sections, freshly built, in display order. */
    List<JPanel> sections() {
        return List.of(poh(), wilderness(), walking(), bank(), balloon(), sailing(), spiritTree());
    }

    /** The config item a section binds; a misspelt key fails here, when the section is built. */
    private ConfigItem item(String key) { return plugin.configItem(key); }

    /**
     * The seconds chip for a section header, in the SAME sign convention as the route cards'
     * adjustment chips: green minus 15 s = "ranks as if 15 s cheaper". A preference of +15 s
     * therefore displays as minus 15 s; showing the raw preference read as a surcharge.
     */
    static String biasChip(int preferenceSeconds) {
        if (preferenceSeconds == 0) return "neutral";
        int adjustment = -preferenceSeconds;
        return (adjustment > 0 ? "+" : "−") + Math.abs(adjustment) + "s";
    }

    static Color biasColor(int seconds) {
        if (seconds == 0) return LIGHT_GRAY_COLOR;
        return seconds > 0 ? PROGRESS_COMPLETE_COLOR : PROGRESS_INPROGRESS_COLOR;
    }

    /** The balloon section's chip: off, on, or "low logs" when an unlocked route's storage is low. */
    static String balloonState(boolean balloonsOn, boolean lowLogs) {
        return !balloonsOn ? "off" : (lowLogs ? "low logs" : "on");
    }

    /** The spirit-tree section's chip: all (smart tracking off), on (not synced yet), none, or the count. */
    static String spiritTreeState(boolean smart, boolean synced, int planted) {
        if (!smart) return "all";
        if (!synced) return "on";
        return planted == 0 ? "none" : planted + " planted";
    }

    /**
     * The Log-storage-low warning banner: like the bank warning, it lives in the notes strip so it
     * is visible even while the balloon section is collapsed. Shows the low types as item icons.
     */
    JPanel balloonLowBanner(List<String> lowTypes) {
        return NoticesView.warning("logs", plugin::routeToBalloon, logStacks(lowTypes));
    }

    private JPanel logStacks(List<String> types) {
        var grid = new JPanel(new GridLayout(0, 3, 2, 2));
        grid.setBackground(DARKER_GRAY_COLOR);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.setBorder(new EmptyBorder(0, 14, 2, 0));
        int[] counts = plugin.getBalloonStoredCounts();
        for (int i = 0; i < counts.length; i++)
            if (types.contains(BalloonLogStorage.TYPE_NAMES[i])) grid.add(logIcon(i, counts[i]));
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
        return grid;
    }

    private JPanel shell(String title, String tooltip, boolean expanded, Runnable toggle, String stateText, Color stateColor) {
        return sectionShell(title, tooltip, expanded, toggle, stateText, stateColor, false, refresh);
    }

    /** House scan and nexus at a glance; editable route choices live in the settings disclosure. */
    private JPanel poh() {
        boolean enabled = plugin.getGpsConfig().usePoh();
        JPanel section = shell("Player-owned house", "Your house and the teleports GPS can use",
            pohExpanded, () -> pohExpanded = !pohExpanded, enabled ? "on" : "off",
            enabled ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR);
        if (!pohExpanded) return section;

        JPanel body = body();
        String location = plugin.getHouseLocationName();
        body.add(iconRow("house_portal", 0, new JLabel(location == null ? "House location unknown" : location)));
        body.add(toggle("usePoh", 0, true));

        boolean confirmed = plugin.hasConfirmedHouse();
        boolean pending = plugin.isPohRescanPending();
        String action = pending ? "Scanning house..." : confirmed ? "Rescan my house" : "Scan my house";
        var scan = subtleButton(new JButton(action, pending ? RouteIcons.BANNER_BUSY : RouteIcons.CTRL_REFRESH));
        scan.setEnabled(!pending);
        scan.setToolTipText("<html>Stand by your exit portal with building mode off.<br>A scan replaces manual furniture choices.</html>");
        scan.addActionListener(e -> plugin.rescanPoh());
        body.add(fullWidth(scan));
        body.add(Box.createVerticalStrut(3));
        String message = plugin.houseRescanMessage();
        if (message != null) body.add(houseDetail(escapeHtml(message)));
        else if (!confirmed && !pending)
            body.add(houseDetail("House not scanned yet.<br>Stand by your exit portal with building mode off."));

        if (plugin.isPohScanned()) {
            List<String> furniture = plugin.getDetectedPohFurniture();
            JPanel found = shell(confirmed ? "Last house scan" : "Seen on visits", "Teleport furniture seen in the house",
                furnitureExpanded, () -> furnitureExpanded = !furnitureExpanded, furniture.size() + " found", LIGHT_GRAY_COLOR);
            if (furnitureExpanded) found.add(houseDetail(listText(furniture, "No teleport furniture found.")));
            body.add(found);
        }
        List<String> destinations = plugin.nexusDestinations();
        if (destinations != null) {
            JPanel nexus = shell("Portal nexus", "Installed destinations in game order", nexusExpanded,
                () -> nexusExpanded = !nexusExpanded, destinations.size() + " installed", LIGHT_GRAY_COLOR);
            String shortcut = plugin.nexusShortcut();
            if (shortcut != null) nexus.add(houseDetail("One-click: " + escapeHtml(shortcut)));
            if (nexusExpanded) {
                nexus.add(houseDetail(listText(destinations, "No destinations installed.")));
                List<String> extras = plugin.nexusMenuExtras();
                if (!extras.isEmpty()) nexus.add(houseDetail("Also in the open menu<br>" + listText(extras, "")));
            }
            body.add(nexus);
        }
        body.add(houseSettings(enabled, confirmed));
        section.add(body);
        return section;
    }

    private static String listText(List<String> names, String empty) {
        return names.isEmpty() ? empty : escapeHtml(String.join(", ", names));
    }

    private JPanel houseSettings(boolean enabled, boolean confirmed) {
        List<String> edits = plugin.houseFurnitureEdits();
        JPanel settings = shell("Route settings", "Choose which house teleports GPS can use", houseSettingsExpanded,
            () -> houseSettingsExpanded = !houseSettingsExpanded, edits.isEmpty() ? "" : "Edited", BRAND_ORANGE);
        if (!houseSettingsExpanded) return settings;
        if (!edits.isEmpty()) settings.add(houseDetail("Edited: " + listText(edits, "") + ". Rescanning replaces these choices."));
        else settings.add(houseDetail("A house scan replaces manual furniture choices."));
        if (!confirmed) settings.add(toggle("pohSmartDetect", 0, true));
        settings.add(toggle("useTeleportationPortalsPoh", 0, enabled));
        settings.add(toggle("usePohFairyRing", 0, enabled));
        settings.add(toggle("usePohSpiritTree", 0, enabled));
        settings.add(toggle("usePohObelisk", 0, enabled));

        ConfigItem tier = item("pohJewelleryBoxTier");
        var tierBox = new JComboBox<>(JewelleryBoxTier.values());
        var tierLabel = new JLabel(tier.name());
        tierLabel.setLabelFor(tierBox);
        tierLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        settings.add(tierLabel);
        tierBox.setSelectedItem(plugin.configValue(tier.keyName(), JewelleryBoxTier.class));
        tierBox.setEnabled(enabled);
        tierBox.setToolTipText(tooltip(tier));
        tierBox.addActionListener(e -> plugin.setPanelConfig(tier.keyName(), tierBox.getSelectedItem()));
        settings.add(fullWidth(tierBox));

        int count = 0;
        for (PohMount mount : PohMount.values())
            if (Boolean.TRUE.equals(plugin.configValue(mount.key, Boolean.class))) count++;
        JPanel mounts = shell("Mounted teleports", "Mounted items selected for this house", mountsExpanded,
            () -> mountsExpanded = !mountsExpanded, count + " of " + PohMount.values().length, LIGHT_GRAY_COLOR);
        if (mountsExpanded) {
            mounts.add(toggle("usePohMountedItems", 0, enabled));
            boolean allowed = enabled && plugin.getGpsConfig().usePohMountedItems();
            for (PohMount mount : PohMount.values()) mounts.add(toggle(mount.key, 12, allowed));
        }
        settings.add(mounts);
        return settings;
    }

    private static JPanel houseDetail(String html) {
        JPanel row = noteRow(html, null);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(new EmptyBorder(2, 4, 2, 0));
        return row;
    }

    /** The wilderness travel policy: whether routes may cross the wilderness at all. */
    private JPanel wilderness() {
        boolean avoid = plugin.getGpsConfig().avoidWilderness();
        JPanel section = shell("Wilderness", "Choose whether routes may cross the wilderness",
            wildernessExpanded, () -> wildernessExpanded = !wildernessExpanded,
            avoid ? "avoided" : "allowed",
            avoid ? PROGRESS_COMPLETE_COLOR : PROGRESS_INPROGRESS_COLOR);
        if (!wildernessExpanded) return section;

        JPanel body = body();
        body.add(toggle("avoidWilderness", 0, true));
        body.add(note("Routes still enter the wilderness when the destination itself is inside it.", MEDIUM_GRAY_COLOR));
        section.add(body);
        return section;
    }

    /**
     * Walking as a travel POLICY (not a method): a seconds bias with finer control than the
     * method tiers. Positive = walking keeps the top spot unless a method beats it by more than
     * the bias; negative penalises the pure-walk route the same way.
     */
    private JPanel walking() {
        int bias = plugin.getWalkPreferenceSeconds();
        JPanel section = shell("Walking", "How plain walking ranks against travel methods",
            walkingExpanded, () -> walkingExpanded = !walkingExpanded,
            biasChip(bias), biasColor(bias));
        if (!walkingExpanded) return section;
        JPanel body = body();
        body.add(statusLabel(bias == 0 ? "No walking preference." : (bias > 0
                    ? "Rank walking as if " + bias + "s faster."
                    : "Rank walking as if " + (-bias) + "s slower."),
            LIGHT_GRAY_COLOR));
        body.add(biasSpinner("Prefer walking by (s):",
            "Positive favors walking. Negative favors other travel methods.",
            bias, plugin::setWalkPreferenceSeconds));
        body.add(note("In + Bank, the fastest usable route stays first.", MEDIUM_GRAY_COLOR));
        section.add(body);
        return section;
    }

    /**
     * Bank memory: whether GPS saves the bank's contents when the bank closes and restores them at
     * login, so "+ Bank" routes and in-bank availability work without opening the bank first. GPS
     * only ever sees the bank while it is open; this fills the gap between sessions.
     */
    private JPanel bank() {
        // The header chip is the ranking bias (same convention as Walking and the card chips);
        // the remember-between-sessions state is a detail inside the body.
        int bankBias = plugin.getBankPreferenceSeconds();
        JPanel section = shell("Bank", "How bank-detour routes rank, and remembering your bank between sessions",
            bankExpanded, () -> bankExpanded = !bankExpanded,
            biasChip(bankBias), biasColor(bankBias));
        if (!bankExpanded) return section;

        JPanel body = body();

        // What GPS currently knows, and where that knowledge came from: a restored snapshot can be
        // stale if the bank changed on another client since it was saved.
        if (plugin.isBankContentsKnown()) {
            String state = plugin.isBankRestored() ? "last saved bank" : "seen this session";
            body.add(statusLabel("Bank contents: " + state, LIGHT_GRAY_COLOR));
        }
        else body.add(statusLabel("Bank contents: unknown, open your bank once", MEDIUM_GRAY_COLOR));

        body.add(toggle("rememberBank", 0, true));
        body.add(note("Opening your bank refreshes the saved items. Turning this off deletes them.", MEDIUM_GRAY_COLOR));

        // Ranking bias for via-bank routes: finer control than the method tiers, and separate
        // from the withdrawal time already counted inside those routes' ETAs.
        body.add(biasSpinner("Prefer bank routes by (s):",
            "Positive favors bank stops among alternatives. The fastest usable route stays first.",
            bankBias, plugin::setBankPreferenceSeconds));
        section.add(body);
        return section;
    }

    /**
     * Balloon travel: the master toggle plus smart mode, which tracks the stations' log storage
     * from chat so flights can be paid from storage, including a low-storage warning (threshold
     * configurable; only routes the player has unlocked are considered) and a first-time sync hint,
     * since the counts only become known once a storage message has been seen.
     */
    private JPanel balloon() {
        ShortestPathConfig config = plugin.getGpsConfig();
        boolean balloonsOn = config.useHotAirBalloons();
        boolean smart = config.balloonSmartMode();
        List<String> lowTypes = plugin.getBalloonLowLogTypes();

        Color stateColor = !balloonsOn ? LIGHT_GRAY_COLOR
            : (lowTypes.isEmpty() ? PROGRESS_COMPLETE_COLOR : PROGRESS_INPROGRESS_COLOR);
        JPanel section = shell("Hot air balloons", "Balloon travel and smart tracking of the stations' Log storage",
            balloonExpanded, () -> balloonExpanded = !balloonExpanded,
            balloonState(balloonsOn, !lowTypes.isEmpty()), stateColor);
        if (!balloonExpanded) return section;

        JPanel body = body();
        body.add(toggle("useHotAirBalloons", 0, true));
        body.add(toggle("balloonSmartMode", 18, balloonsOn));
        body.add(spinner("balloonLogWarningThreshold", 0, 100, 1, 28, balloonsOn && smart));

        if (balloonsOn && smart) {
            if (!config.balloonStorageSynced()) {
                body.add(NoticesView.warning("balloon", plugin::routeToBalloon));
            }
            else {
                body.add(note("Log storage:", LIGHT_GRAY_COLOR));
                body.add(logStacks(List.of(BalloonLogStorage.TYPE_NAMES)));
            }
        }

        section.add(body);
        return section;
    }

    /** Sailing your own boat: the master switch, the boarding assumptions and the known berths. */
    private JPanel sailing() {
        boolean sailingOn = plugin.getGpsConfig().useSailing();
        JPanel section = shell("Sailing (beta)", "Sail your own boat between mooring points and port berths",
            sailingExpanded, () -> sailingExpanded = !sailingExpanded,
            sailingOn ? "on" : "off",
            sailingOn ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR);
        if (!sailingExpanded) return section;

        JPanel body = body();
        body.add(toggle("useSailing", 0, true));
        body.add(toggle("sailingTeleportAbandon", 18, sailingOn));
        body.add(toggle("sailingKeepSailing", 18, sailingOn));
        body.add(toggle("sailingAssumeSummon", 18, sailingOn));

        // Latest known berths: live varbits once seen this session, the stored snapshot from
        // the last one before that. One two-column row per boat: no glyphs (the panel font has
        // no boat, it fell back to a warning triangle) and no wrapping; the name clips with a
        // tooltip, the port keeps its own column and its colour.
        List<String[]> berths = plugin.getBoatBanner();
        if (berths == null || berths.isEmpty()) {
            JLabel none = wrappedLabel(berths == null ? "No boat seen yet. Berths appear after login." : "No owned boat detected.");
            none.setBorder(new EmptyBorder(4, 18, 2, 0));
            body.add(none);
        }
        else {
            for (var row : berths) {
                var berthRow = new JPanel(new BorderLayout(8, 0));
                berthRow.setOpaque(false);
                berthRow.setBorder(new EmptyBorder(3, 18, 0, 0));
                // A raw JPanel defaults to CENTER alignmentX (0.5); one such row in a vertical
                // BoxLayout shifts every LEFT-aligned sibling toward mid-column: the sailing
                // checkboxes rendered half-indented AND clipped off the right edge.
                berthRow.setAlignmentX(Component.LEFT_ALIGNMENT);
                String type = row.length > 2 ? row[2] : "";
                var name = new JLabel(row[0]);
                name.setForeground(LIGHT_GRAY_COLOR);
                BoatHull hull = BoatHull.fromName(type);
                if (hull != null) name.setIcon(RouteIcons.hullIcon(hull));
                name.setIconTextGap(6);
                name.setToolTipText(row[0] + (type.isEmpty() ? "" : " (" + type + ")") + ", moored at " + row[1]);
                berthRow.add(name, BorderLayout.CENTER);
                var port = new JLabel(row[1]);
                port.setForeground(PROGRESS_COMPLETE_COLOR);
                port.setToolTipText(name.getToolTipText());
                berthRow.add(port, BorderLayout.EAST);
                body.add(berthRow);
            }
            if (!plugin.isBoatBannerLive()) {
                JLabel stale = wrappedLabel("(berths from last session)");
                stale.setBorder(new EmptyBorder(1, 18, 2, 0));
                body.add(stale);
            }
        }

        section.add(body);
        return section;
    }

    /**
     * Planted spirit trees: ONLY the five farmable patches; the permanent spirit trees are always
     * available and toggled in the Travel methods catalog like every other method. Smart tracking
     * reads the travel menu to learn which farmable trees you have grown; the detected list shows
     * here (or a sync hint, since GPS cannot see a farming patch until the menu has been opened).
     */
    private JPanel spiritTree() {
        boolean smart = plugin.getGpsConfig().spiritTreeSmartMode();
        boolean synced = plugin.isSpiritTreeSynced();
        List<String> planted = smart && synced ? plugin.getAvailablePlantedSpiritTrees() : List.of();

        Color stateColor = smart && !planted.isEmpty() ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR;
        JPanel section = shell("Planted spirit trees",
            "Travel to the five farm patches. Your house tree is under Player-owned house.",
            spiritTreeExpanded, () -> spiritTreeExpanded = !spiritTreeExpanded,
            spiritTreeState(smart, synced, planted.size()), stateColor);
        if (!spiritTreeExpanded) return section;

        JPanel body = body();
        body.add(iconRow("spirit_tree", 0, toggle("spiritTreeSmartMode", 0, true)));

        if (!smart) body.add(note("All farmable spirit trees assumed available.", MEDIUM_GRAY_COLOR));
        else if (!synced)
            body.add(NoticesView.warning("trees", plugin::routeToSpiritTree));
        else if (planted.isEmpty()) body.add(note("No farm patches available in the travel menu.", MEDIUM_GRAY_COLOR));
        else {
            body.add(note("Detected:", LIGHT_GRAY_COLOR));
            for (var name : planted) {
                var label = new JLabel(name);
                label.setForeground(PROGRESS_COMPLETE_COLOR);
                label.setFont(FontManager.getRunescapeSmallFont());
                body.add(iconRow("spirit_tree", 18, label));
            }
        }

        section.add(body);
        return section;
    }

    /** The body box of an expanded configuration section. */
    private static JPanel body() {
        var body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(DARKER_GRAY_COLOR);
        body.setBorder(new EmptyBorder(4, 6, 6, 6));
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        return body;
    }

    /**
     * A status line at the top of a section body ("Your house: ...", "Bank contents: ...").
     * HTML-wrapped so text longer than the narrow panel wraps instead of clipping.
     */
    private static JLabel statusLabel(String text, Color color) {
        var label = new JLabel("<html>" + text + "</html>");
        label.setForeground(color);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        label.setBorder(new EmptyBorder(0, 0, 4, 0));
        return label;
    }

    /** A small wrapped note line inside a section body. */
    private static JLabel note(String text, Color color) {
        var note = new JLabel("<html>" + text + "</html>");
        note.setFont(FontManager.getRunescapeSmallFont());
        note.setForeground(color);
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        note.setBorder(new EmptyBorder(2, 18, 2, 0));
        return note;
    }

    /**
     * A POH construction icon (bundled OSRS-wiki furniture images under resources/poh/), scaled to
     * fit the row height and centred in a fixed-width slot so the row labels align.
     */
    private static JLabel pohIcon(String name) {
        var label = new JLabel();
        label.setPreferredSize(new Dimension(26, 20));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        BufferedImage img = ImageUtil.loadImageResource(ConfigSectionsView.class, "/poh/" + name + ".png");
        double scale = Math.min(1.0, Math.min(26.0 / img.getWidth(), 20.0 / img.getHeight()));
        if (scale < 1.0)
            img = ImageUtil.resizeImage(img, (int) Math.round(img.getWidth() * scale), (int) Math.round(img.getHeight() * scale));
        label.setIcon(new ImageIcon(img));
        return label;
    }

    /** A configuration row decorated with a small icon to the left of its control. */
    private static JPanel iconRow(String pohIconName, int leftInset, JComponent control) {
        var row = new JPanel(new BorderLayout(5, 0));
        row.setBackground(DARKER_GRAY_COLOR);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        row.setBorder(new EmptyBorder(2, leftInset, 2, 0));
        row.add(pohIcon(pohIconName), BorderLayout.WEST);
        row.add(control, BorderLayout.CENTER);
        return row;
    }

    /**
     * An item icon for one Log storage log type, with the stored count drawn as the stack quantity
     * (the same rendering the inventory uses) and spelled out in the tooltip.
     */
    private JLabel logIcon(int typeIndex, int count) {
        var icon = new JLabel();
        icon.setPreferredSize(new Dimension(36, 32));
        icon.setToolTipText(count + " " + BalloonLogStorage.TYPE_NAMES[typeIndex] + " logs in storage");
        plugin.getItemManager().getImage(BalloonLogStorage.ITEM_IDS[typeIndex], count, true).addTo(icon);
        return icon;
    }

    /** A config item's stored int, 0 when the store has none (it always has: defaults are written at start). */
    private int intValue(String key) {
        Integer value = plugin.configValue(key, Integer.class);
        return value == null ? 0 : value;
    }

    private static String tooltip(ConfigItem item) {
        return "<html><body style='width:220px'>" + item.description() + "</body></html>";
    }

    /**
     * A config checkbox: the item's name as its label, its description as the tooltip; writes the
     * key on change and the ConfigChanged regenerates. Indented {@code indent} px as a sub-toggle;
     * the HTML wrap width shrinks by the same amount, since a fixed-width HTML view never reflows,
     * it loses its right edge (the sailing sub-toggles once rendered as "Teleports may aban").
     */
    private JCheckBox toggle(String key, int indent, boolean enabled) {
        ConfigItem item = item(key);
        var box = new JCheckBox("<html><body style='width:" + (LABEL_WIDTH - indent) + "px'>" + item.name() + "</body></html>",
            Boolean.TRUE.equals(plugin.configValue(key, Boolean.class)));
        if (indent > 0) box.setBorder(new EmptyBorder(2, indent, 2, 0));
        box.setBackground(DARKER_GRAY_COLOR);
        box.setForeground(LIGHT_GRAY_COLOR);
        // HTML text ignores the look-and-feel's disabled dimming: mirror it by hand.
        box.addPropertyChangeListener("enabled", e -> box.setForeground(
            box.isEnabled() ? LIGHT_GRAY_COLOR : MEDIUM_GRAY_COLOR));
        box.setToolTipText(tooltip(item));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.setFocusPainted(false);
        // The look-and-feel's box is nearly invisible on the dark background: use the catalog's
        // toggle glyphs instead (green check = on, grey cross = off, red on hover), dimmed while
        // disabled.
        box.setIcon(RouteIcons.CROSS);
        box.setRolloverIcon(RouteIcons.CROSS_HOVER);
        box.setSelectedIcon(RouteIcons.CHECK);
        box.setRolloverSelectedIcon(RouteIcons.CHECK_HOVER);
        box.setDisabledIcon(RouteIcons.CROSS_DIM);
        box.setDisabledSelectedIcon(RouteIcons.CHECK_DIM);
        box.setEnabled(enabled);
        box.addActionListener(e -> plugin.setPanelConfig(key, box.isSelected()));
        return box;
    }

    /** A config spinner row: the item's name as caption, its description as tooltip. */
    private JPanel spinner(String key, int min, int max, int step, int indent, boolean enabled) {
        ConfigItem item = item(key);
        return spinnerRow(item.name() + ":", tooltip(item), intValue(key), min, max, step, indent, enabled,
            v -> plugin.setPanelConfig(key, v));
    }

    /** A "Bias (seconds)" spinner row: minus 120 to 120 in steps of 5, wired to the given setter. */
    private JPanel biasSpinner(String caption, String tooltip, int value, IntConsumer setter) {
        return spinnerRow(caption, tooltip, value, -120, 120, 5, 0, true, v -> {
            setter.accept(v);
            SwingUtilities.invokeLater(refreshAll);
        });
    }

    private static JPanel spinnerRow(String caption, String tooltip, int value, int min, int max, int step,
        int indent, boolean enabled, IntConsumer setter) {
        var row = new JPanel(new BorderLayout(5, 0));
        row.setBackground(DARKER_GRAY_COLOR);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(new EmptyBorder(2, indent, 2, 0));
        var label = new JLabel(caption);
        label.setForeground(LIGHT_GRAY_COLOR);
        label.setToolTipText(tooltip);
        row.add(label, BorderLayout.CENTER);
        var spinner = new JSpinner(new SpinnerNumberModel(value, min, max, step));
        spinner.setEnabled(enabled);
        spinner.setToolTipText(tooltip);
        spinner.addChangeListener(e -> setter.accept((Integer) spinner.getValue()));
        row.add(spinner, BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, spinner.getPreferredSize().height + 4));
        return row;
    }
}

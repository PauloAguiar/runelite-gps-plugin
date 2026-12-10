package gps;

import java.awt.*;
import java.awt.image.*;
import java.util.*;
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

    private static final ResourceBundle TEXT = ResourceBundle.getBundle("gps.travel-options");
    private final Set<String> expanded = new HashSet<>();

    void collapse() { expanded.clear(); }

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
        grid.setBorder(new EmptyBorder(0, 14, 2, 0));
        int[] counts = plugin.getBalloonStoredCounts();
        for (int i = 0; i < counts.length; i++)
            if (types.contains(BalloonLogStorage.TYPE_NAMES[i])) grid.add(logIcon(i, counts[i]));
        return fullWidth(grid);
    }

    private JPanel shell(String id, String state, Color color) {
        var label = new JLabel(TEXT.getString(id + ".title"));
        if (id.equals("mounts")) label.setIcon(pohIcon("mounted_glory").getIcon());
        if (id.equals("box")) label.setIcon(pohIcon("jewellery_box").getIcon());
        String key = id.equals("visit") ? "scan" : id;
        boolean open = expanded.contains(key);
        return sectionShell(label, TEXT.getString(id + ".tip"), open, () -> {
            if (open) expanded.remove(key);
            else expanded.add(key);
        }, state, color, false, refresh);
    }

    /** House actions and routing choices come first, followed by the nexus and observed furniture. */
    private JPanel poh() {
        boolean enabled = plugin.getGpsConfig().usePoh();
        JPanel section = shell("house", enabled ? "on" : "off",
            enabled ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR);
        if (!expanded.contains("house")) return section;

        JPanel body = bodyOf(section);
        body.add(toggle("usePoh", 0, true));
        String location = plugin.getHouseLocationName();
        body.add(iconRow("house_portal", 0, new JLabel(location == null ? "House location unknown" : location)));

        boolean confirmed = plugin.hasConfirmedHouse();
        boolean pending = plugin.isPohRescanPending();
        String action = pending ? "Scanning house..." : "Scan my house";
        var scan = subtleButton(new JButton(action, pending ? RouteIcons.BANNER_BUSY : RouteIcons.HOUSE));
        scan.setEnabled(!pending);
        String scanTip = TEXT.getString("scan.instructions");
        scan.setToolTipText(scanTip);
        scan.addActionListener(e -> plugin.rescanPoh());
        body.add(fullWidth(scan));
        body.add(Box.createVerticalStrut(3));
        String message = plugin.houseRescanMessage();
        if (message != null) body.add(houseDetail(escapeHtml(message)));
        else if (!confirmed && !pending)
            body.add(houseDetail("House not scanned yet.<br>" + scanTip));

        var edits = new ArrayList<>(plugin.houseFurnitureEdits());
        addJewelleryBox(body, enabled, edits.remove(item("pohJewelleryBoxTier").name()));
        body.add(houseSettings(enabled, confirmed, edits));
        List<String> destinations = plugin.nexusDestinations();
        if (destinations != null) {
            JPanel nexus = shell("nexus", destinations.size() + " installed", LIGHT_GRAY_COLOR);
            String shortcut = plugin.nexusShortcut();
            if (shortcut != null) nexus.add(houseDetail("One-click: " + escapeHtml(shortcut)));
            if (expanded.contains("nexus")) {
                nexus.add(houseDetail(listText(destinations, "No destinations installed.")));
                List<String> extras = plugin.nexusMenuExtras();
                if (!extras.isEmpty()) nexus.add(houseDetail("Also in the open menu<br>" + listText(extras, "")));
            }
            body.add(nexus);
        }
        if (plugin.isPohScanned()) {
            var groups = plugin.detectedFurnitureGroups();
            List<String> furniture = groups.values().asList();
            JPanel found = shell(confirmed ? "scan" : "visit", furniture.size() + " found", LIGHT_GRAY_COLOR);
            if (expanded.contains("scan")) found.add(houseDetail(listText(furniture, "No teleport furniture found.")));
            else if (!groups.isEmpty()) {
                var strip = new JPanel(new FlowLayout(FlowLayout.LEADING, 1, 0));
                strip.setOpaque(false);
                groups.asMap().forEach((sprite, items) -> {
                    JLabel icon = pohIcon(sprite);
                    String names = String.join(", ", items);
                    icon.setToolTipText(names);
                    icon.getAccessibleContext().setAccessibleName(names);
                    strip.add(icon);
                });
                found.add(fullWidth(strip));
            }
            body.add(found);
        }
        return section;
    }

    private static String listText(List<String> names, String empty) {
        return names.isEmpty() ? empty : escapeHtml(String.join(", ", names));
    }

    private JPanel houseSettings(boolean enabled, boolean confirmed, List<String> edits) {
        JPanel settings = shell("settings", edits.isEmpty() ? "" : "Edited", BRAND_ORANGE);
        if (!expanded.contains("settings")) return settings;
        if (!edits.isEmpty()) settings.add(houseDetail("Edited: " + listText(edits, "")));
        if (!confirmed) settings.add(toggle("pohSmartDetect", 0, true));
        int count = 0;
        for (PohMount mount : PohMount.values())
            if (Boolean.TRUE.equals(plugin.configValue(mount.key, Boolean.class))) count++;
        JPanel mounts = shell("mounts", count + "/" + PohMount.values().length, LIGHT_GRAY_COLOR);
        if (expanded.contains("mounts")) {
            mounts.add(toggle("usePohMountedItems", 0, enabled));
            boolean allowed = enabled && plugin.getGpsConfig().usePohMountedItems();
            for (PohMount mount : PohMount.values()) mounts.add(toggle(mount.key, 12, allowed));
        }
        settings.add(mounts);
        settings.add(toggle("useTeleportationPortalsPoh", "portal_chamber", enabled));
        settings.add(toggle("usePohFairyRing", "fairy_ring", enabled));
        settings.add(toggle("usePohSpiritTree", "spirit_tree", enabled));
        settings.add(toggle("usePohObelisk", "obelisk", enabled));
        return settings;
    }

    private JPanel toggle(String key, String sprite, boolean enabled) {
        JCheckBox box = toggle(key, 0, enabled);
        box.setText(item(key).name());
        return iconRow(sprite, 0, box);
    }

    private void addJewelleryBox(JPanel body, boolean enabled, boolean edited) {
        ConfigItem item = item("pohJewelleryBoxTier");
        boolean known = plugin.hasConfirmedHouse() || edited;
        var saved = known ? plugin.configValue(item.keyName(), JewelleryBoxTier.class) : null;
        var detection = plugin.pohDetection();
        var seen = detection == null ? null : detection.detected();
        String state = saved != null ? saved.toString()
            : seen != null && seen.jewelleryBox != JewelleryBoxTier.NONE ? "<html>Seen<br>" + seen.jewelleryBox + "</html>" : "Unknown";
        JPanel box = shell("box", state, LIGHT_GRAY_COLOR);
        if (edited) ((JComponent) box.getComponent(0)).setToolTipText(TEXT.getString("box.edited"));
        body.add(box);
        if (!expanded.contains("box")) return;
        var choices = new JPanel(new GridLayout(1, 0, 2, 0));
        var group = new ButtonGroup();
        for (var tier : JewelleryBoxTier.values()) {
            var choice = new JToggleButton(tier.toString());
            choice.setFont(FontManager.getRunescapeSmallFont());
            choice.setBorder(new EmptyBorder(4, 1, 4, 1));
            choice.setEnabled(enabled);
            choice.setToolTipText(tooltip(item));
            choice.getAccessibleContext().setAccessibleName(item.name() + ": " + tier);
            group.add(choice);
            boolean selected = tier == saved;
            choice.setSelected(selected);
            choice.setForeground(selected ? BRAND_ORANGE : LIGHT_GRAY_COLOR);
            choice.addItemListener(e -> {
                choice.setForeground(choice.isSelected() ? BRAND_ORANGE : LIGHT_GRAY_COLOR);
                if (choice.isSelected()) plugin.setPanelConfig(item.keyName(), tier);
            });
            choices.add(choice);
        }
        box.add(fullWidth(choices));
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
        JPanel section = shell("wilderness", avoid ? "avoided" : "allowed",
            avoid ? PROGRESS_COMPLETE_COLOR : PROGRESS_INPROGRESS_COLOR);
        if (!expanded.contains("wilderness")) return section;

        JPanel body = bodyOf(section);
        body.add(toggle("avoidWilderness", 0, true));
        body.add(sectionNote("wilderness"));
        return section;
    }

    /**
     * Walking as a travel POLICY (not a method): a seconds bias with finer control than the
     * method tiers. Positive = walking keeps the top spot unless a method beats it by more than
     * the bias; negative penalises the pure-walk route the same way.
     */
    private JPanel walking() {
        int bias = plugin.getWalkPreferenceSeconds();
        JPanel section = shell("walking", biasChip(bias), biasColor(bias));
        if (!expanded.contains("walking")) return section;
        JPanel body = bodyOf(section);
        body.add(statusLabel(bias == 0 ? "No walking preference." : (bias > 0
                    ? "Rank walking as if " + bias + "s faster."
                    : "Rank walking as if " + (-bias) + "s slower."),
            LIGHT_GRAY_COLOR));
        body.add(biasSpinner("walking", bias, plugin::setWalkPreferenceSeconds));
        body.add(sectionNote("walking"));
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
        JPanel section = shell("bank", biasChip(bankBias), biasColor(bankBias));
        if (!expanded.contains("bank")) return section;

        JPanel body = bodyOf(section);

        // What GPS currently knows, and where that knowledge came from: a restored snapshot can be
        // stale if the bank changed on another client since it was saved.
        if (plugin.isBankContentsKnown()) {
            String state = plugin.isBankRestored() ? "last saved bank" : "seen this session";
            body.add(statusLabel("Bank contents: " + state, LIGHT_GRAY_COLOR));
        }
        else body.add(statusLabel("Bank contents: unknown, open your bank once", MEDIUM_GRAY_COLOR));

        body.add(toggle("rememberBank", 0, true));
        body.add(sectionNote("bank"));

        // Ranking bias for via-bank routes: finer control than the method tiers, and separate
        // from the withdrawal time already counted inside those routes' ETAs.
        body.add(biasSpinner("bank", bankBias, plugin::setBankPreferenceSeconds));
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
        JPanel section = shell("balloons", balloonState(balloonsOn, !lowTypes.isEmpty()), stateColor);
        if (!expanded.contains("balloons")) return section;

        JPanel body = bodyOf(section);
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

        return section;
    }

    /** Sailing your own boat: the master switch, the boarding assumptions and the known berths. */
    private JPanel sailing() {
        boolean sailingOn = plugin.getGpsConfig().useSailing();
        JPanel section = shell("sailing", sailingOn ? "on" : "off",
            sailingOn ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR);
        if (!expanded.contains("sailing")) return section;

        JPanel body = bodyOf(section);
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
        JPanel section = shell("trees", spiritTreeState(smart, synced, planted.size()), stateColor);
        if (!expanded.contains("trees")) return section;

        JPanel body = bodyOf(section);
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

        return section;
    }

    /** The body box of an expanded configuration section. */
    private static JPanel bodyOf(JPanel section) {
        var body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(DARKER_GRAY_COLOR);
        body.setBorder(new EmptyBorder(4, 6, 6, 6));
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        section.add(body);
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
    private static JLabel sectionNote(String id) { return note(TEXT.getString(id + ".note"), MEDIUM_GRAY_COLOR); }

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

    private static JPanel controlRow(int indent) {
        var row = new JPanel(new BorderLayout(5, 0));
        row.setBackground(DARKER_GRAY_COLOR);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(new EmptyBorder(2, indent, 2, 0));
        return row;
    }

    /** A configuration row decorated with a small icon to the left of its control. */
    private static JPanel iconRow(String pohIconName, int indent, JComponent control) {
        JPanel row = controlRow(indent);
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
        int value = Objects.requireNonNullElse(plugin.configValue(key, Integer.class), 0);
        return spinnerRow(item.name() + ":", tooltip(item), value, min, max, step, indent, enabled,
            v -> plugin.setPanelConfig(key, v));
    }

    /** A "Bias (seconds)" spinner row: minus 120 to 120 in steps of 5, wired to the given setter. */
    private JPanel biasSpinner(String section, int value, IntConsumer setter) {
        return spinnerRow(TEXT.getString(section + ".bias"), TEXT.getString(section + ".biasTip"), value, -120, 120, 5, 0, true, v -> {
            setter.accept(v);
            SwingUtilities.invokeLater(refreshAll);
        });
    }

    private static JPanel spinnerRow(String caption, String tooltip, int value, int min, int max, int step,
        int indent, boolean enabled, IntConsumer setter) {
        JPanel row = controlRow(indent);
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

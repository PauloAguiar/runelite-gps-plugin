package gps;

import com.google.common.collect.ImmutableListMultimap;
import gps.RouteIcons.Glyph;
import gps.HostedHouseVisit.Kind;
import java.awt.*;
import java.awt.image.*;
import java.util.*;
import java.util.List;
import java.util.function.*;
import javax.swing.*;
import lombok.RequiredArgsConstructor;
import net.runelite.client.config.*;
import net.runelite.client.ui.*;
import net.runelite.client.util.*;

import static gps.PanelWidgets.*;
import static gps.TravelText.get;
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
        var grid = panel(new GridLayout(0, 3, 2, 2), DARKER_GRAY_COLOR);
        pad(grid, 0, 14, 2, 0);
        int[] counts = plugin.getBalloonStoredCounts();
        for (int i = 0; i < counts.length; i++)
            if (types.contains(BalloonLogStorage.TYPE_NAMES[i])) grid.add(logIcon(i, counts[i]));
        return fullWidth(grid);
    }

    private JPanel shell(String id, String state, Color color) {
        return shell(id, id, state, color);
    }

    private JPanel shell(String id, String key, String state, Color color) {
        var label = new JLabel(get(id + ".title"));
        if (TravelText.has(id + ".icon")) label.setIcon(pohIcon(get(id + ".icon")).getIcon());
        boolean open = expanded.contains(key);
        return sectionShell(label, get(id + ".tip"), open, () -> {
            if (open) expanded.remove(key);
            else expanded.add(key);
        }, state, color, false, refresh);
    }

    private JPanel section(String id, String state, Color color, Consumer<JPanel> controls) {
        JPanel section = shell(id, state, color);
        if (expanded.contains(id)) controls.accept(bodyOf(section));
        return section;
    }

    /** House actions and routing choices come first, followed by the nexus and observed furniture. */
    private JPanel poh() {
        var visit = plugin.hostedHouseVisit();
        Kind kind = visit == null ? Kind.OUTSIDE : visit.kind();
        boolean guest = kind == Kind.HOST;
        boolean enabled = guest ? visit.currentEligible() && visit.useThisHost() : plugin.getGpsConfig().usePoh();
        JPanel section = shell("house", guest ? "Host" : enabled ? "on" : "off", enabled ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR);
        if (!expanded.contains("house")) return section;

        JPanel body = bodyOf(section);
        long generation = visit == null ? 0 : visit.generation();
        if (guest) guestHouse(body, visit, generation);
        else {
            personalHouse(body, kind, generation);
            addMaster(body, toggle("usePoh", 0), enabled);
            // Reclassifying a visit and routing through hosts do not require an enabled personal house.
            if (kind == Kind.UNKNOWN) {
                var choices = panel(new GridLayout(1, 2, 3, 0), DARKER_GRAY_COLOR);
                var own = visitChoice("My house", Kind.OWN, generation);
                own.setEnabled(enabled);
                choices.add(own);
                choices.add(visitChoice("Host house", Kind.HOST, generation));
                body.add(houseDetail(get("host.unknown")), 1);
                body.add(fullWidth(choices), 2);
            }
            else if (kind == Kind.OWN && (expanded.contains("settings") || !enabled))
                body.add(visitChoice("Scan as a host visit", Kind.HOST, generation));
        }
        if (visit != null && visit.eligible()) hostOptions(body, visit);
        return section;
    }

    private void guestHouse(JPanel body, HostedHouseVisit visit, long generation) {
        if (visit.currentEligible())
            body.add(check("Use this host for routes", visit.useThisHost(), use -> plugin.useCurrentHost(use, generation)));
        else body.add(houseDetail(get("host.unavailable")));
        body.add(houseDetail(get("host.visit")));
        body.add(scanButton("Scan host house", visit.scanning(), "host.scanTip", () -> plugin.scanVisit(Kind.HOST, generation)));
        if (visit.message() != null) body.add(houseDetail(escapeHtml(visit.message())));
        var furniture = visit.furniture();
        if (furniture != null) {
            body.add(scanResults("hostScan", "hostScan", plugin.detectedFurnitureGroups(furniture)));
            if (furniture.nexus) {
                if (visit.nexusRead()) body.add(nexus("hostNexus", visit.slots().size(), visit.names(), null, List.of()));
                else body.add(houseDetail(get("host.openNexus")));
            }
        }
        if (!visit.definiteGuest()) body.add(visitChoice("Scan as my house", Kind.OWN, generation));
    }

    private void personalHouse(JPanel body, Kind kind, long generation) {
        String location = plugin.getHouseLocationName();
        body.add(iconRow("house_portal", 0, new JLabel(location == null ? "House location unknown" : location)));
        boolean confirmed = plugin.hasConfirmedHouse();
        boolean pending = plugin.isPohRescanPending();
        if (kind != Kind.UNKNOWN) {
            body.add(scanButton("Scan my house", pending, "scan.instructions", kind == Kind.OWN ? () -> plugin.scanVisit(Kind.OWN, generation) : plugin::rescanPoh));
            body.add(Box.createVerticalStrut(3));
            String message = plugin.houseRescanMessage();
            if (message != null) body.add(houseDetail(escapeHtml(message)));
            else if (!confirmed && !pending) body.add(houseDetail("House not scanned yet.<br>" + get("scan.instructions")));
        }
        var edits = new ArrayList<>(plugin.houseFurnitureEdits());
        addJewelleryBox(body, edits.remove(item("pohJewelleryBoxTier").name()));
        body.add(houseSettings(confirmed, edits));
        List<String> destinations = plugin.nexusDestinations();
        if (destinations != null) {
            JPanel nexus = nexus("nexus", destinations.size(), destinations, plugin.nexusShortcut(), plugin.nexusMenuExtras());
            if (!plugin.getGpsConfig().useTeleportationPortalsPoh()) disableBranch(nexus);
            body.add(nexus);
        }
        if (plugin.isPohScanned()) body.add(scanResults(confirmed ? "scan" : "visit", "scan", plugin.detectedFurnitureGroups()));
    }

    private JPanel nexus(String key, int installed, List<String> destinations, String shortcut, List<String> extras) {
        JPanel nexus = shell("nexus", key, installed + " installed", LIGHT_GRAY_COLOR);
        if (shortcut != null) nexus.add(houseDetail("One-click: " + escapeHtml(shortcut)));
        if (expanded.contains(key)) {
            if (installed == 0) nexus.add(houseDetail("No destinations installed."));
            else {
                if (!destinations.isEmpty()) nexus.add(houseDetail(listText(destinations, "")));
                if (destinations.size() < installed) nexus.add(houseDetail(get("host.openNexus")));
            }
            if (!extras.isEmpty()) nexus.add(houseDetail("Also in the open menu<br>" + listText(extras, "")));
        }
        return nexus;
    }

    private JPanel scanResults(String title, String key, ImmutableListMultimap<String, String> groups) {
        var found = shell(title, key, groups.size() + " found", LIGHT_GRAY_COLOR);
        if (expanded.contains(key)) found.add(houseDetail(listText(groups.values().asList(), "No teleport furniture found.")));
        else if (!groups.isEmpty()) {
            var strip = transparentPanel(new FlowLayout(FlowLayout.LEADING, 1, 0));
            groups.asMap().forEach((sprite, items) -> {
                JLabel icon = pohIcon(sprite);
                String names = String.join(", ", items);
                icon.setToolTipText(names);
                icon.getAccessibleContext().setAccessibleName(names);
                strip.add(icon);
            });
            found.add(fullWidth(strip));
        }
        return found;
    }

    private static JButton actionButton(String label, Runnable action) {
        var button = subtleButton(new JButton(label));
        button.addActionListener(e -> action.run());
        return fullWidth(button);
    }

    private static JButton scanButton(String label, boolean pending, String tip, Runnable action) {
        var scan = actionButton(pending ? "Scanning house..." : label, action);
        scan.setIcon(pending ? Glyph.BANNER_BUSY.icon : Glyph.HOUSE.icon);
        scan.setToolTipText(get(tip));
        scan.setEnabled(!pending);
        return fullWidth(scan);
    }

    private JButton visitChoice(String label, Kind kind, long generation) {
        return actionButton(label, () -> plugin.scanVisit(kind, generation));
    }

    private void hostOptions(JPanel body, HostedHouseVisit visit) {
        JPanel options = shell("hosting", visit.enabled() ? "on" : "off", LIGHT_GRAY_COLOR);
        body.add(options);
        if (!expanded.contains("hosting")) return;
        options.add(check("Use hosts this session", visit.enabled(), plugin::hostRouting));
        options.add(houseDetail(get("host.help")));
        options.add(actionButton("Route to the house board", plugin::visitBoard));
    }

    private static String listText(List<String> names, String empty) {
        return names.isEmpty() ? empty : escapeHtml(String.join(", ", names));
    }

    private JPanel houseSettings(boolean confirmed, List<String> edits) {
        JPanel settings = shell("settings", edits.isEmpty() ? "" : "Edited", BRAND_ORANGE);
        if (!expanded.contains("settings")) return settings;
        if (!edits.isEmpty()) settings.add(houseDetail("Edited: " + escapeHtml(String.join(", ", edits))));
        if (!confirmed) settings.add(toggle("pohSmartDetect", 0));
        int count = 0;
        for (PohMount mount : PohMount.values())
            if (Boolean.TRUE.equals(plugin.configValue(mount.key, Boolean.class))) count++;
        JPanel mounts = shell("mounts", count + "/" + PohMount.values().length, LIGHT_GRAY_COLOR);
        if (expanded.contains("mounts")) {
            mounts.add(toggle("usePohMountedItems", 0));
            for (PohMount mount : PohMount.values()) {
                var choice = toggle(mount.key, 12);
                if (!plugin.getGpsConfig().usePohMountedItems()) disableBranch(choice);
                mounts.add(choice);
            }
        }
        settings.add(mounts);
        settings.add(toggle("useTeleportationPortalsPoh", "portal_chamber"));
        settings.add(toggle("usePohFairyRing", "fairy_ring"));
        settings.add(toggle("usePohSpiritTree", "spirit_tree"));
        settings.add(toggle("usePohObelisk", "obelisk"));
        return settings;
    }

    private JPanel toggle(String key, String sprite) {
        JCheckBox box = toggle(key, 0);
        box.setText(item(key).name());
        return iconRow(sprite, 0, box);
    }

    private void addJewelleryBox(JPanel body, boolean edited) {
        ConfigItem item = item("pohJewelleryBoxTier");
        boolean known = plugin.hasConfirmedHouse() || edited;
        var saved = known ? plugin.configValue(item.keyName(), JewelleryBoxTier.class) : null;
        var detection = plugin.pohDetection();
        var seen = detection == null ? null : detection.detected();
        String state = saved != null ? saved.toString()
            : seen != null && seen.jewelleryBox != JewelleryBoxTier.NONE ? "<html>Seen<br>" + seen.jewelleryBox + "</html>" : "Unknown";
        JPanel box = shell("box", state, LIGHT_GRAY_COLOR);
        if (edited) ((JComponent) box.getComponent(0)).setToolTipText(get("box.edited"));
        body.add(box);
        if (!expanded.contains("box")) return;
        var choices = new JPanel(new GridLayout(1, 0, 2, 0));
        var group = new ButtonGroup();
        for (var tier : JewelleryBoxTier.values()) {
            var choice = new JToggleButton(tier.toString());
            choice.setFont(FontManager.getRunescapeSmallFont());
            pad(choice, 4, 1, 4, 1);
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
        pad(row, 2, 4, 2, 0);
        return row;
    }

    /** The wilderness travel policy: whether routes may cross the wilderness at all. */
    private JPanel wilderness() {
        boolean avoid = plugin.getGpsConfig().avoidWilderness();
        return section("wilderness", avoid ? "avoided" : "allowed",
            avoid ? PROGRESS_COMPLETE_COLOR : PROGRESS_INPROGRESS_COLOR, body -> {
            body.add(toggle("avoidWilderness", 0));
            body.add(sectionNote("wilderness"));
        });
    }

    /**
     * Walking as a travel POLICY (not a method): a seconds bias with finer control than the
     * method tiers. Positive = walking keeps the top spot unless a method beats it by more than
     * the bias; negative penalises the pure-walk route the same way.
     */
    private JPanel walking() {
        int bias = plugin.getWalkPreferenceSeconds();
        return section("walking", biasChip(bias), biasColor(bias), body -> {
            body.add(statusLabel(bias == 0 ? "No walking preference."
                : sidebarText("walkPreference", Math.abs(bias), bias > 0 ? "faster" : "slower"),
                LIGHT_GRAY_COLOR));
            body.add(biasSpinner("walking", bias, plugin::setWalkPreferenceSeconds));
            body.add(sectionNote("walking"));
        });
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
        return section("bank", biasChip(bankBias), biasColor(bankBias), body -> {
            // What GPS currently knows, and where that knowledge came from: a restored snapshot can be
            // stale if the bank changed on another client since it was saved.
            if (plugin.isBankContentsKnown()) {
                String state = plugin.isBankRestored() ? "last saved bank" : "seen this session";
                body.add(statusLabel("Bank contents: " + state, LIGHT_GRAY_COLOR));
            }
            else body.add(statusLabel(sidebarText("bankUnknown"), MEDIUM_GRAY_COLOR));

            body.add(toggle("rememberBank", 0));
            body.add(sectionNote("bank"));

            // Ranking bias for via-bank routes: finer control than the method tiers, and separate
            // from the withdrawal time already counted inside those routes' ETAs.
            body.add(biasSpinner("bank", bankBias, plugin::setBankPreferenceSeconds));
        });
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
        return section("balloons", balloonState(balloonsOn, !lowTypes.isEmpty()), stateColor, body -> {
            body.add(spinner("balloonLogWarningThreshold", 0, 100, 1, 28));
            if (config.balloonStorageSynced()) {
                body.add(note("Log storage:", LIGHT_GRAY_COLOR));
                body.add(logStacks(List.of(BalloonLogStorage.TYPE_NAMES)));
            }
            else body.add(NoticesView.setupHelp("balloon", plugin::routeToBalloon));
            addMaster(body, toggle("balloonSmartMode", 18), smart);
            addMaster(body, toggle("useHotAirBalloons", 0), balloonsOn);
        });
    }

    /** Sailing your own boat: the master switch, the boarding assumptions and the known berths. */
    private JPanel sailing() {
        boolean sailingOn = plugin.getGpsConfig().useSailing();
        return section("sailing", sailingOn ? "on" : "off",
            sailingOn ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR, body -> sailingControls(body, sailingOn));
    }

    private void sailingControls(JPanel body, boolean sailingOn) {
        body.add(toggle("sailingTeleportAbandon", 18));
        body.add(toggle("sailingKeepSailing", 18));
        body.add(toggle("sailingAssumeSummon", 18));

        // Latest known berths: live varbits once seen this session, the stored snapshot from
        // the last one before that. One two-column row per boat: no glyphs (the panel font has
        // no boat, it fell back to a warning triangle) and no wrapping; the name clips with a
        // tooltip, the port keeps its own column and its colour.
        List<String[]> berths = plugin.getBoatBanner();
        if (berths == null || berths.isEmpty()) {
            JLabel none = wrappedLabel(sidebarText(berths == null ? "boatUnknown" : "boatNone"));
            pad(none, 4, 18, 2, 0);
            body.add(none);
        }
        else {
            for (var row : berths) {
                var berthRow = transparentPanel(new BorderLayout(8, 0));
                pad(berthRow, 3, 18, 0, 0);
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
                pad(stale, 1, 18, 2, 0);
                body.add(stale);
            }
        }

        addMaster(body, toggle("useSailing", 0), sailingOn);
    }

    /**
     * Planted spirit trees: ONLY the five farmable patches; the permanent spirit trees are always
     * available and toggled in the Travel methods catalog like every other method. Smart tracking
     * reads the travel menu to learn which farmable trees you have grown; the detected list shows
     * here (or a sync hint, since GPS cannot see a farming patch until the menu has been opened).
     */
    private JPanel spiritTree() {
        boolean treesOn = plugin.getGpsConfig().useSpiritTrees();
        boolean smart = plugin.getGpsConfig().spiritTreeSmartMode();
        boolean synced = plugin.isSpiritTreeSynced();
        List<String> planted = synced ? plugin.getAvailablePlantedSpiritTrees() : List.of();

        Color stateColor = treesOn && smart && !planted.isEmpty() ? PROGRESS_COMPLETE_COLOR : LIGHT_GRAY_COLOR;
        return section("trees", treesOn ? spiritTreeState(smart, synced, planted.size()) : "off", stateColor, body -> {
            if (!synced)
                body.add(NoticesView.setupHelp("trees", plugin::routeToSpiritTree));
            else if (planted.isEmpty()) body.add(note(sidebarText("treesNone"), MEDIUM_GRAY_COLOR));
            else {
                body.add(note("Detected:", LIGHT_GRAY_COLOR));
                for (var name : planted) {
                    body.add(iconRow("spirit_tree", 18, smallLabel(name, PROGRESS_COMPLETE_COLOR)));
                }
            }

            addMaster(body, toggle("spiritTreeSmartMode", 18), smart);
            if (!smart) body.add(note(sidebarText("treesAssumed"), MEDIUM_GRAY_COLOR), 1);
            addMaster(body, iconRow("spirit_tree", 0, toggle("useSpiritTrees", 0)), treesOn);
        });
    }

    private static void addMaster(JPanel body, JComponent control, boolean on) {
        if (!on) for (Component child : body.getComponents()) disableBranch(child);
        body.add(control, 0);
    }

    /** The body box of an expanded configuration section. */
    private static JPanel bodyOf(JPanel section) {
        var body = column(DARKER_GRAY_COLOR);
        pad(body, 4, 6, 6, 6);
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
        pad(label, 0, 0, 4, 0);
        return label;
    }

    /** A small wrapped note line inside a section body. */
    private static JLabel sectionNote(String id) { return note(get(id + ".note"), MEDIUM_GRAY_COLOR); }

    private static JLabel note(String text, Color color) {
        var note = smallLabel("<html>" + text + "</html>", color);
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        pad(note, 2, 18, 2, 0);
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
        var row = panel(new BorderLayout(5, 0), DARKER_GRAY_COLOR);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        pad(row, 2, indent, 2, 0);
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
        return wrapHtml(item.description(), 220);
    }

    /**
     * A config checkbox: the item's name as its label, its description as the tooltip; writes the
     * key on change and the ConfigChanged regenerates. Indented {@code indent} px as a sub-toggle;
     * the HTML wrap width shrinks by the same amount, since a fixed-width HTML view never reflows,
     * it loses its right edge (the sailing sub-toggles once rendered as "Teleports may aban").
     */
    private JCheckBox toggle(String key, int indent) {
        ConfigItem item = item(key);
        var box = check(wrapHtml(item.name(), LABEL_WIDTH - indent),
            Boolean.TRUE.equals(plugin.configValue(key, Boolean.class)), value -> plugin.setPanelConfig(key, value));
        if (indent > 0) pad(box, 2, indent, 2, 0);
        box.setToolTipText(tooltip(item));
        return box;
    }

    private static JCheckBox check(String label, boolean selected, Consumer<Boolean> change) {
        var box = new JCheckBox(label, selected);
        box.setBackground(DARKER_GRAY_COLOR);
        box.setForeground(LIGHT_GRAY_COLOR);
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.setFocusPainted(false);
        // The look-and-feel's box is nearly invisible on the dark background: use the catalog's
        // toggle glyphs instead (green check = on, grey cross = off, red on hover), dimmed while
        // disabled.
        box.setIcon(Glyph.CROSS.icon);
        box.setRolloverIcon(Glyph.CROSS_HOVER.icon);
        box.setSelectedIcon(Glyph.CHECK.icon);
        box.setRolloverSelectedIcon(Glyph.CHECK_HOVER.icon);
        box.setDisabledIcon(Glyph.CROSS_DIM.icon);
        box.setDisabledSelectedIcon(UIManager.getLookAndFeel().getDisabledIcon(box, Glyph.CHECK.icon));
        box.addActionListener(e -> change.accept(box.isSelected()));
        return box;
    }

    /** A config spinner row: the item's name as caption, its description as tooltip. */
    private JPanel spinner(String key, int min, int max, int step, int indent) {
        ConfigItem item = item(key);
        int value = Objects.requireNonNullElse(plugin.configValue(key, Integer.class), 0);
        return spinnerRow(item.name() + ":", tooltip(item), value, min, max, step, indent,
            v -> plugin.setPanelConfig(key, v));
    }

    /** A "Bias (seconds)" spinner row: minus 120 to 120 in steps of 5, wired to the given setter. */
    private JPanel biasSpinner(String section, int value, IntConsumer setter) {
        return spinnerRow(get(section + ".bias"), get(section + ".biasTip"), value, -120, 120, 5, 0, v -> {
            setter.accept(v);
            SwingUtilities.invokeLater(refreshAll);
        });
    }

    private static JPanel spinnerRow(String caption, String tooltip, int value, int min, int max, int step,
        int indent, IntConsumer setter) {
        JPanel row = controlRow(indent);
        var label = new JLabel(caption);
        label.setForeground(LIGHT_GRAY_COLOR);
        label.setToolTipText(tooltip);
        row.add(label, BorderLayout.CENTER);
        var spinner = new JSpinner(new SpinnerNumberModel(value, min, max, step));
        spinner.setToolTipText(tooltip);
        spinner.addChangeListener(e -> setter.accept((Integer) spinner.getValue()));
        row.add(spinner, BorderLayout.EAST);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, spinner.getPreferredSize().height + 4));
        return row;
    }
}

package gps;

import gps.transport.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.awt.image.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;
import javax.swing.text.Document;
import net.runelite.client.ui.*;

import static gps.RouteIcons.*;
import static gps.RouteIcons.Glyph.*;
import static net.runelite.client.ui.ColorScheme.*;
import static gps.transport.parser.TsvParser.resourceRows;
import static net.runelite.client.ui.FontManager.*;

/**
 * The side panel's shared chrome (panel series P1): the sizes and accent colours every section
 * uses, and the small stateless builders (a centred cell, a control label, a subtle button, a
 * wrapped label, the category dots). Built on the tile-packs style: small icon controls with
 * hover states and tooltips.
 */
final class PanelWidgets {
    private static final ResourceBundle SIDEBAR = ResourceBundle.getBundle("gps.sidebar");

    static String sidebarText(String key) { return SIDEBAR.getString(key); }

    static String sidebarText(String key, Object... values) {
        return String.format(Locale.ROOT, sidebarText(key), values);
    }

    static final int CONTROL_SIZE = 18;
    static final int METHOD_TEXT_WIDTH = 132;
    // Wrap width for message-banner text: the sidebar content (~192px after the panel's outer
    // padding and scrollbar) minus the banner's accent bar, paddings, icon and gap (~40px), with
    // slack for font-metric variance; wrapping a line early is invisible, clipping is not.
    static final int BANNER_TEXT_WIDTH = 138;
    static final Color BANNER_INFO_ACCENT = new Color(0x4C8BF5);   // GPS blue
    static final Color BANNER_WARN_ACCENT = new Color(0xFF981F);   // amber
    static final Color BANNER_OK_ACCENT = new Color(0x4CAF50);     // green
    // Tallest the expanded teleport-methods box may grow before it scrolls internally.
    static final int CATALOG_MAX_HEIGHT = 240;

    // Neutral dot colour for walking legs; deliberately outside the category palette so walking
    // does not masquerade as a teleport category.
    static final Color WALK_DOT_COLOUR = new Color(0x9E9E9E);
    static final Color SAIL_DOT_COLOUR = new Color(0x2E86C1);
    // Teleport-item dots are coloured by charge model, permanent (reusable) against charged
    // (consumes a charge or the item), so the two read apart in a route card.
    static final Color CHARGED_ITEM_DOT = new Color(0xF2C14E);   // amber

    private static final Map<String, Color> CATEGORY_COLOURS = new HashMap<>();

    static {
        for (var row : resourceRows("/category-colours.tsv"))
            CATEGORY_COLOURS.put(row[0], new Color(Integer.parseInt(row[1], 16)));
    }

    static final Color PERMANENT_ITEM_DOT = CATEGORY_COLOURS.get("Items");

    // Stable, distinct-ish palette; categories without a fixed colour hash into it so the same
    // category always gets the same dot colour.
    private static final Color[] CATEGORY_PALETTE = resourceRows("/category-palette.tsv").stream()
        .map(row -> Color.decode("#" + row[1])).toArray(Color[]::new);

    static JScrollPane scrollingRows(JComponent rows) {
        var scroll = new JScrollPane(rows, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    static JPopupMenu darkMenu() {
        var menu = new JPopupMenu();
        menu.setBackground(DARKER_GRAY_COLOR);
        menu.setBorder(BorderFactory.createLineBorder(MEDIUM_GRAY_COLOR));
        return menu;
    }

    static void styleMenuItem(JMenuItem item) {
        item.setBackground(DARKER_GRAY_COLOR);
        item.setForeground(Color.WHITE);
        item.setFont(getRunescapeSmallFont());
    }

    static JPanel panel(LayoutManager layout, Color background) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(background);
        return panel;
    }

    static JPanel transparentPanel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    static JPanel column(Color background) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(background);
        return panel;
    }

    static JLabel smallLabel(String text, Color colour) {
        JLabel label = new JLabel(text);
        label.setFont(getRunescapeSmallFont());
        label.setForeground(colour);
        return label;
    }

    static void onTextChanged(Document document, Runnable update) {
        document.addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { update.run(); }
            public void removeUpdate(DocumentEvent e) { update.run(); }
            public void changedUpdate(DocumentEvent e) { update.run(); }
        });
    }

    /**
     * Wraps a component so that, in a BorderLayout WEST/EAST cell (stretched to the row's full
     * height), it sits vertically centred against the possibly two-line label in CENTER, while
     * staying left-aligned horizontally.
     */
    static JPanel verticallyCentered(Component content) {
        var wrap = transparentPanel(new GridBagLayout());
        var gbc = new GridBagConstraints();
        gbc.anchor = GridBagConstraints.WEST;
        wrap.add(content, gbc);
        return wrap;
    }

    /** Sizes an icon label as a small square control. */
    static JLabel control(JLabel label) {
        label.setPreferredSize(new Dimension(CONTROL_SIZE, CONTROL_SIZE));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        return label;
    }

    /** Shared subtle-button chrome: small font, outline, tight padding, hand cursor, hover lift. */
    static JButton subtleButton(JButton button) {
        return subtleButton(button, 8);
    }

    static JButton subtleButton(JButton button, int horizontalPadding) {
        button.setFont(getRunescapeSmallFont());
        button.setForeground(Color.WHITE);
        button.setBackground(DARKER_GRAY_HOVER_COLOR);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(MEDIUM_GRAY_COLOR),
            new EmptyBorder(3, horizontalPadding, 3, horizontalPadding)));
        button.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (button.isEnabled()) button.setBackground(MEDIUM_GRAY_COLOR);
            }

            @Override public void mouseExited(MouseEvent e) {
                button.setBackground(DARKER_GRAY_HOVER_COLOR);
            }
        });
        return button;
    }

    /** A fresh settings tree already has each child's own state. An off parent can only disable it. */
    static void disableBranch(Component component) {
        component.setEnabled(false);
        component.setForeground(MEDIUM_GRAY_COLOR);
        component.setCursor(Cursor.getDefaultCursor());
        if (component instanceof Container)
            for (var child : ((Container) component).getComponents()) disableBranch(child);
    }

    /** The first JTextField inside a composite component (IconTextField hides its own). */
    static JTextField innerTextField(Container root) {
        for (var component : root.getComponents()) {
            if (component instanceof JTextField) return (JTextField) component;
            if (component instanceof Container) {
                JTextField inner = innerTextField((Container) component);
                if (inner != null) return inner;
            }
        }
        return null;
    }

    /** A small white section title with the sections' vertical rhythm. */
    static JLabel sectionLabel(String text) {
        var label = smallLabel(text, Color.WHITE);
        pad(label, 6, 0, 4, 0);
        return label;
    }

    static void pad(JComponent component, int top, int left, int bottom, int right) {
        component.setBorder(new EmptyBorder(top, left, bottom, right));
    }

    /** Left-aligns a component and lets it stretch to the full width at its preferred height. */
    static <T extends JComponent> T fullWidth(T component) {
        return fullWidth(component, component.getPreferredSize().height);
    }

    static <T extends JComponent> T fullWidth(T component, int height) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return component;
    }

    /** A small grey label wrapped at the method text width, top-aligned for two-line rows. */
    static JLabel wrappedLabel(String innerHtml) {
        var label = smallLabel(wrapHtml(innerHtml, METHOD_TEXT_WIDTH), LIGHT_GRAY_COLOR);
        label.setVerticalAlignment(SwingConstants.TOP);
        return label;
    }

    /**
     * A full-width, left-aligned note row for a route card. Bare JLabels must not be added straight
     * into the vertical BoxLayout: they do not stretch and default to centred alignment, which floats
     * them into odd positions and clips them at the card edge.
     */
    static JPanel noteRow(String innerHtml, String tooltip) {
        var row = transparentPanel(new BorderLayout());
        JLabel text = wrappedLabel(innerHtml);
        if (tooltip != null) text.setToolTipText(tooltip);
        row.add(text, BorderLayout.WEST);
        return row;
    }

    static String wrapHtml(String html, int width) {
        return "<html><body style='width:" + width + "px'>" + html + "</body></html>";
    }

    static String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** A fixed-height spacer in the panel's background colour. */
    static Component verticalGap(int height) {
        var gap = new JPanel();
        gap.setBackground(DARK_GRAY_COLOR);
        gap.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        gap.setPreferredSize(new Dimension(1, height));
        return gap;
    }

    /** A 9px rounded dot icon in {@code colour}. */
    static Icon dot(Color colour) {
        int s = 9;
        var image = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(colour);
        g.fillRoundRect(0, 1, s - 1, s - 2, 4, 4);
        g.dispose();
        return new ImageIcon(image);
    }

    static Icon categoryDot(String category) { return dot(categoryColour(category)); }

    /** The category dot for a route-card method, splitting teleport items by charge model. */
    static Icon methodDot(TeleportMethod method) {
        if (method.getType() == TransportType.TELEPORTATION_ITEM)
            return dot(method.isConsumable() ? CHARGED_ITEM_DOT : PERMANENT_ITEM_DOT);
        return categoryDot(method.category());
    }

    /**
     * Fixed, deliberately-distinct colour per known category (the old hash assignment gave
     * "Boats & ships" the exact same teal as the permanent-item dot). Items are teal to match the
     * permanent-item dot; charged items get the amber dot via {@link #methodDot}. The hashed
     * palette remains only as a fallback for categories added later.
     */
    static Color categoryColour(String category) {
        Color colour = CATEGORY_COLOURS.get(category);
        return colour != null ? colour : CATEGORY_PALETTE[Math.floorMod(category.hashCode(), CATEGORY_PALETTE.length)];
    }

    /**
     * A message banner: a coloured left accent bar, an icon, and wrapped text; used for status
     * and warnings instead of loose labels.
     */
    static JPanel banner(Icon icon, String innerHtml, Color accent) {
        var banner = panel(new BorderLayout(7, 0), DARKER_GRAY_COLOR);
        banner.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
            new EmptyBorder(5, 7, 5, 6)));

        // The icon sits vertically centred against the (possibly multi-line) text.
        banner.add(verticallyCentered(new JLabel(icon)), BorderLayout.WEST);

        var text = smallLabel(wrapHtml(innerHtml, BANNER_TEXT_WIDTH), LIGHT_GRAY_COLOR);
        banner.add(text, BorderLayout.CENTER);

        return fullWidth(banner);
    }

    /**
     * A titled banner: a bold white title on the first line, the description beneath it. For
     * warnings and notices that read better as heading plus body than one run.
     */
    static JPanel banner(Icon icon, String title, String body, Color accent) {
        String html = "<font color='#FFFFFF'><b>" + escapeHtml(title) + "</b></font>";
        if (body != null && !body.isEmpty()) html += "<br>" + body;
        return banner(icon, html, accent);
    }

    /**
     * Collapsible shell shared by the configuration sections: a clickable header row (chevron,
     * title, coloured state text) that runs {@code toggle} to flip the caller's expanded flag,
     * then {@code afterToggle} to rebuild. The caller adds the body when expanded.
     * {@code headline} styles the title like the panel's top-level section headers (bold, brand
     * orange), used by the "Travel options" section that groups the others.
     */
    static JPanel sectionShell(JLabel titleLabel, String tooltip, boolean expanded, Runnable toggle,
        String stateText, Color stateColor, boolean headline, Runnable afterToggle) {
        var section = column(DARK_GRAY_COLOR);
        section.setAlignmentX(Component.LEFT_ALIGNMENT);

        var titleRow = panel(new BorderLayout(titleLabel.getIcon() == null ? 5 : 2, 0), DARK_GRAY_COLOR);
        pad(titleRow, 0, 0, 4, 0);
        fullWidth(titleRow, Integer.MAX_VALUE);
        titleRow.add(control(new JLabel(expanded ? CHEVRON_DOWN.icon : CHEVRON_RIGHT.icon)), BorderLayout.WEST);
        if (headline) {
            titleLabel.setFont(getRunescapeBoldFont());
            titleLabel.setForeground(BRAND_ORANGE);
        }
        else titleLabel.setForeground(Color.WHITE);
        titleRow.add(titleLabel, BorderLayout.CENTER);
        var state = new JLabel(stateText);
        if (titleLabel.getIcon() != null) state.setFont(getRunescapeSmallFont());
        state.setForeground(stateColor);
        titleRow.add(state, BorderLayout.EAST);
        titleRow.setToolTipText(tooltip);
        titleRow.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        titleRow.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (!titleRow.isEnabled()) return;
                toggle.run();
                afterToggle.run();
            }
        });
        section.add(titleRow);
        return section;
    }

    /** Rest and hover use the same arrow count for each priority. */
    static ImageIcon priorityIcon(MethodPriority tier, boolean hover) {
        ImageIcon[] up = hover ? PRIORITY_UP_HOVER_ICONS : PRIORITY_UP_ICONS;
        ImageIcon[] down = hover ? PRIORITY_DOWN_HOVER_ICONS : PRIORITY_DOWN_ICONS;
        switch (tier) {
            case PREFER_1: return up[0];
            case PREFER_2: return up[1];
            case PREFER_3: return up[2];
            case AVOID_1: return down[0];
            case AVOID_2: return down[1];
            case AVOID_3: return down[2];
            case EXCLUDED: return hover ? CROSS_HOVER.icon : CROSS.icon;
            default: return hover ? PRIORITY_NEUTRAL_HOVER.icon : PRIORITY_NEUTRAL.icon;
        }
    }

    static String priorityTooltip(String label, MethodPriority tier) {
        String state = tier == MethodPriority.NORMAL ? "Normal priority"
            : tier.label + (tier.chipText().isEmpty() ? "" : " (" + tier.chipText() + " on ranking)");
        return sidebarText("priorityHelp", escapeHtml(label), state);
    }

    /** The hover text of a method: its category, label and arrival tile. */
    static String methodTooltip(TeleportMethod method) { return "<html>" + methodTooltipBody(method) + "</html>"; }

    /** The tooltip's inner HTML, for callers that prepend their own line (the route cards). */
    static String methodTooltipBody(TeleportMethod method) {
        int destination = method.getDestination();
        int x = WorldPointUtil.unpackWorldX(destination);
        int y = WorldPointUtil.unpackWorldY(destination);
        int plane = WorldPointUtil.unpackWorldPlane(destination);
        return "<b>" + escapeHtml(method.category()) + "</b><br>" + escapeHtml(method.label()) + "<br>"
            + "Arrives at " + x + ", " + y + (plane > 0 ? " (plane " + plane + ")" : "");
    }

    /** Human list of method labels: "Fairy ring", or "Fairy ring and Cowbell amulet". */
    static String joinLabels(Set<TeleportMethod> methods) {
        var joined = new StringBuilder();
        int i = 0;
        for (var method : methods) {
            if (i > 0) joined.append(i == methods.size() - 1 ? " and " : ", ");
            joined.append(method.label());
            i++;
        }
        return joined.toString();
    }

    /**
     * Attaches a click listener to a component and its descendants, skipping {@link IconActionLabel}s
     * so the icon controls keep their own action. Swing only delivers a click to the deepest component
     * under the cursor, hence the recursion.
     */
    static void onRowClick(Component component, Runnable action) {
        listenToRow(component, new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) { action.run(); }
        }, false);
    }

    static void listenToRow(Component component, MouseListener listener, boolean includeControls) {
        if (!includeControls && component instanceof IconActionLabel) return;
        component.addMouseListener(listener);
        if (component instanceof Container) {
            for (var child : ((Container) component).getComponents()) listenToRow(child, listener, includeControls);
        }
    }

    /**
     * Marker for a method the player cannot use in the current mode: a bank glyph for an item
     * that is only in the bank, a padlock for everything else, each with a reason tooltip. The
     * classification's own detail ("Requires 60 Mining", "Missing item: Willow logs") names
     * exactly what is missing when it recorded one; the per-status wording is the fallback.
     */
    static JLabel statusMarker(ShortestPathPlugin plugin, MethodAvailability status, TeleportMethod method) {
        var label = new JLabel(status == MethodAvailability.IN_BANK ? IN_BANK.icon : LOCKED.icon);
        String detail = plugin.methodUnavailabilityDetail(method);
        if (detail == null) label.setToolTipText(statusReason(status));
        else
            label.setToolTipText(status == MethodAvailability.IN_BANK ? detail + ": switch to + Bank or withdraw it" : detail);
        return label;
    }

    /** The generic reason wording per unavailability kind. */
    static String statusReason(MethodAvailability status) {
        return TravelText.get("status." + status.name());
    }
}

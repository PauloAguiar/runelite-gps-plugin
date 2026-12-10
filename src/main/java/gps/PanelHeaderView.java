package gps;

import java.awt.*;
import java.util.Objects;
import javax.swing.*;
import javax.swing.border.*;
import net.runelite.client.util.*;

import static net.runelite.client.ui.FontManager.*;
import static net.runelite.client.ui.ColorScheme.*;
import static gps.PanelWidgets.*;
import static gps.RouteIcons.*;
import static gps.RouteIcons.Glyph.*;

/**
 * The panel header (panel series P5, out of the panel class): the GPS title with the Report an
 * issue button, the GitHub and Discord marks and the burger of occasional actions; the copy box
 * the issue report fills; the two route buttons and planning menu; and the
 * bank-contents warning that belongs with the mode it explains. Report, GitHub and Discord stay
 * in the header row by the owner's decision (reverted from the burger on 2026-09-07).
 */
final class PanelHeaderView extends JPanel {
    // The header's GitHub mark points at the project home; the Discord mark at the community invite.
    private static final String GITHUB_REPO_URL = "https://github.com/PauloAguiar/runelite-gps-plugin";
    private static final String DISCORD_URL = "https://discord.gg/7VAbrPsUzT";

    private final ShortestPathPlugin plugin;
    private final JPanel reportBox = new JPanel(new BorderLayout(0, 4));
    private final JTextArea reportContext = new JTextArea();
    // The "bank contents unknown" warning, sitting directly under the mode buttons (it is about
    // the "+ Bank" mode) rather than down in the notices strip. Repopulated on each refresh.
    private final JPanel modeBankWarning = column(DARK_GRAY_COLOR);
    private static final AlternativeRoutesMode[] BANK_MODES = {
        AlternativeRoutesMode.OWNED_WITH_BANK, AlternativeRoutesMode.OWNED_PREPARED, AlternativeRoutesMode.ALL_EVERYTHING
    };
    private final JComboBox<String> planning = new JComboBox<>();
    private final JPanel planningRow = new JPanel(new BorderLayout(2, 0));
    private boolean refreshing;
    private final JButton inventory = new JButton("Inventory"), bank = new JButton("+ Bank");

    PanelHeaderView(ShortestPathPlugin plugin) {
        super(new BorderLayout());
        this.plugin = plugin;
        setBackground(DARK_GRAY_COLOR);
        pad(this, 0, 0, 8, 0);
        add(titleRow(), BorderLayout.NORTH);

        var controls = column(DARK_GRAY_COLOR);
        buildReportBox();
        fullWidth(reportBox, 200);
        controls.add(reportBox);
        JPanel modeRow = modeRow();
        modeRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(modeRow);
        planningRow.setOpaque(false);
        planningRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        var label = new JLabel("Planning routes");
        label.setLabelFor(planning);
        label.setFont(getRunescapeSmallFont());
        planningRow.add(label, BorderLayout.WEST);
        for (var option : BANK_MODES) planning.addItem(option.getLabel());
        planning.setFont(getRunescapeSmallFont());
        planning.setToolTipText(sidebarText("planning"));
        planning.addActionListener(e -> {
            if (!refreshing) plugin.setRoutesMode(BANK_MODES[planning.getSelectedIndex()]);
        });
        planningRow.add(planning, BorderLayout.CENTER);
        controls.add(planningRow);

        // The bank-contents warning belongs with the mode buttons it explains (+ Bank mode).
        pad(modeBankWarning, 6, 0, 0, 0);
        modeBankWarning.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(modeBankWarning);
        add(controls, BorderLayout.SOUTH);
        refresh();
    }

    /** The mode buttons' highlight and the bank-contents warning, from the plugin's current state. */
    void refresh() {
        AlternativeRoutesMode mode = Objects.requireNonNullElse(plugin.getRoutesMode(), AlternativeRoutesMode.OWNED_PREPARED);
        boolean allowBank = mode != AlternativeRoutesMode.OWNED_INVENTORY;
        styleModeButton(inventory, !allowBank);
        styleModeButton(bank, allowBank);
        if (allowBank && !mode.getLabel().equals(planning.getSelectedItem())) {
            refreshing = true;
            planning.setSelectedItem(mode.getLabel());
            refreshing = false;
        }
        planningRow.setVisible(allowBank);

        // All + Bank choices can recommend a stop at the bank.
        modeBankWarning.removeAll();
        if (allowBank && plugin.needsBankSync())
            modeBankWarning.add(NoticesView.warning("bank", () -> plugin.goToNearestBank(false)));
        modeBankWarning.setVisible(modeBankWarning.getComponentCount() > 0);
        modeBankWarning.revalidate();
        modeBankWarning.repaint();
    }

    /**
     * Shows the routing context in the copy box under the title, pre-selected so a single Ctrl+C
     * carries it to the GitHub issue. Stays until the player hides it. EDT only.
     */
    void showReportContext(String context) {
        reportContext.setText(context);
        reportBox.setVisible(true);
        reportBox.revalidate();
        reportContext.requestFocusInWindow();
        reportContext.selectAll();
    }

    private JPanel titleRow() {
        var titleRow = panel(new BorderLayout(), DARK_GRAY_COLOR);

        // The plugin's identity mark: blue pin plus bold white "GPS", matching the overlay header
        // and the sidebar tab.
        var title = new JLabel("GPS", new ImageIcon(gpsPin()), SwingConstants.LEADING);
        title.setIconTextGap(6);
        title.setFont(getRunescapeBoldFont());
        title.setForeground(Color.WHITE);
        titleRow.add(title, BorderLayout.WEST);

        var actions = panel(new FlowLayout(FlowLayout.TRAILING, 4, 0), DARK_GRAY_COLOR);
        // A compact red button shows the routing context in a copy box below the header and opens
        // GitHub's new-issue page (a bare link: nothing rides in the URL, no clipboard API).
        var reportButton = new JButton("Report an issue");
        reportButton.setFont(getRunescapeSmallFont());
        reportButton.setForeground(PROGRESS_ERROR_COLOR);
        reportButton.setMargin(new Insets(2, 6, 2, 6));
        reportButton.setFocusPainted(false);
        reportButton.setToolTipText(sidebarText("report"));
        reportButton.addActionListener(e -> plugin.reportIssue());
        actions.add(reportButton);
        actions.add(control(new IconActionLabel(GITHUB, GITHUB,
            "View the project on GitHub", () -> LinkBrowser.browse(GITHUB_REPO_URL))));
        actions.add(control(new IconActionLabel(DISCORD, DISCORD,
            "Join the GPS Discord", () -> LinkBrowser.browse(DISCORD_URL))));
        // Occasional actions (snapshot, reset) tuck into the burger.
        var actionsMenu = new JPopupMenu();
        actionsMenu.add(action("Save debug snapshot", DEBUG, "snapshot", plugin::captureDebugSnapshot));
        actionsMenu.add(action("Reset excluded methods", CLEAR, "reset", plugin::clearExclusions));
        actions.add(control(new IconActionLabel(MENU.icon, MENU_HOVER.icon, "More actions",
            anchor -> actionsMenu.show(anchor, 0, anchor.getHeight()))));
        titleRow.add(actions, BorderLayout.EAST);
        return titleRow;
    }

    private static JMenuItem action(String text, Glyph icon, String tip, Runnable run) {
        var item = new JMenuItem(text, icon.icon);
        item.setToolTipText(sidebarText(tip));
        item.addActionListener(e -> run.run());
        return item;
    }

    /**
     * The "Report an issue" copy box: the routing context appears here for the player to copy BY
     * HAND into the GitHub issue that just opened; no clipboard API, no data in the URL, and they
     * see exactly what they are sharing. Hidden until the button is used.
     */
    private void buildReportBox() {
        reportBox.setBackground(DARKER_GRAY_COLOR);
        pad(reportBox, 6, 6, 6, 6);
        reportBox.setVisible(false);
        var reportTitleRow = panel(new BorderLayout(), DARKER_GRAY_COLOR);
        var reportTitle = smallLabel(sidebarText("copyReport"), PROGRESS_COMPLETE_COLOR);
        reportTitleRow.add(reportTitle, BorderLayout.CENTER);
        var reportHide = new JButton("Hide");
        reportHide.setFont(getRunescapeSmallFont());
        reportHide.setMargin(new Insets(0, 4, 0, 4));
        reportHide.setFocusable(false);
        reportHide.addActionListener(e -> {
            reportBox.setVisible(false);
            reportBox.revalidate();
        });
        reportTitleRow.add(reportHide, BorderLayout.EAST);
        reportBox.add(reportTitleRow, BorderLayout.NORTH);
        reportContext.setEditable(false);
        reportContext.setLineWrap(true);
        reportContext.setWrapStyleWord(true);
        reportContext.setBackground(DARK_GRAY_COLOR);
        reportContext.setForeground(LIGHT_GRAY_COLOR);
        reportContext.setFont(getRunescapeSmallFont());
        var reportScroll = new JScrollPane(reportContext);
        reportScroll.setBorder(null);
        // Fixed height, zero preferred width: a text area reports its longest line as preferred
        // width even when wrapping, which would stretch the whole sidebar (audit-panel lesson).
        reportScroll.setPreferredSize(new Dimension(0, 150));
        reportBox.add(reportScroll, BorderLayout.CENTER);
    }

    /** The two travel choices. Either can use the character’s unlocked networks. */
    private JPanel modeRow() {
        var modeRow = panel(new GridLayout(1, 2, 4, 0), DARK_GRAY_COLOR);
        pad(modeRow, 8, 0, 0, 0);
        modeRow.add(modeButton(inventory, () -> plugin.setRoutesMode(AlternativeRoutesMode.OWNED_INVENTORY),
            sidebarText("inventory")));
        modeRow.add(modeButton(bank, () -> {
            if (plugin.getRoutesMode() == AlternativeRoutesMode.OWNED_INVENTORY)
                plugin.setRoutesMode(plugin.getBankRoutesMode());
        }, "Stop at a bank when it saves time."));
        return modeRow;
    }

    private JButton modeButton(JButton button, Runnable action, String tooltip) {
        button.setToolTipText(tooltip);
        button.setFont(getRunescapeSmallFont());
        button.setFocusPainted(false);
        button.addActionListener(e -> action.run());
        return button;
    }

    private static void styleModeButton(JButton button, boolean active) {
        button.setForeground(active ? BRAND_ORANGE : LIGHT_GRAY_COLOR);
        button.setBackground(active ? DARKER_GRAY_HOVER_COLOR : DARKER_GRAY_COLOR);
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(active ? BRAND_ORANGE : MEDIUM_GRAY_COLOR),
            new EmptyBorder(3, 0, 3, 0)));
    }
}

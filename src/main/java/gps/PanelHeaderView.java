package gps;

import java.awt.*;
import java.util.Objects;
import javax.swing.*;
import javax.swing.border.*;
import net.runelite.client.ui.*;
import net.runelite.client.util.*;

import static gps.PanelWidgets.control;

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
    private final JPanel modeBankWarning = new JPanel();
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
        setBackground(ColorScheme.DARK_GRAY_COLOR);
        setBorder(new EmptyBorder(0, 0, 8, 0));
        add(titleRow(), BorderLayout.NORTH);

        var controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.setBackground(ColorScheme.DARK_GRAY_COLOR);
        buildReportBox();
        reportBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        reportBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 200));
        controls.add(reportBox);
        JPanel modeRow = modeRow();
        modeRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        controls.add(modeRow);
        planningRow.setOpaque(false);
        planningRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        var label = new JLabel("Planning routes");
        label.setLabelFor(planning);
        label.setFont(FontManager.getRunescapeSmallFont());
        planningRow.add(label, BorderLayout.WEST);
        for (var option : BANK_MODES) planning.addItem(option.getLabel());
        planning.setFont(FontManager.getRunescapeSmallFont());
        planning.setToolTipText("<html>Off: show trips from here, including bank stops.<br>"
            + "My items: also show times with your bank items packed.<br>Everything: also include missing items and unlocks.</html>");
        planning.addActionListener(e -> {
            if (!refreshing) plugin.setRoutesMode(BANK_MODES[planning.getSelectedIndex()]);
        });
        planningRow.add(planning, BorderLayout.CENTER);
        controls.add(planningRow);

        // The bank-contents warning belongs with the mode buttons it explains (+ Bank mode).
        modeBankWarning.setLayout(new BoxLayout(modeBankWarning, BoxLayout.Y_AXIS));
        modeBankWarning.setBackground(ColorScheme.DARK_GRAY_COLOR);
        modeBankWarning.setBorder(new EmptyBorder(6, 0, 0, 0));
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
        if (allowBank && (!plugin.isBankContentsKnown() || plugin.isBankRestored())) {
            String notice = plugin.isBankRestored() ? "bankSaved" : "bank";
            modeBankWarning.add(NoticesView.warning(notice, () -> plugin.goToNearestBank(false)));
        }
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
        var titleRow = new JPanel(new BorderLayout());
        titleRow.setBackground(ColorScheme.DARK_GRAY_COLOR);

        // The plugin's identity mark: blue pin plus bold white "GPS", matching the overlay header
        // and the sidebar tab.
        var title = new JLabel("GPS", new ImageIcon(RouteIcons.gpsPin()), SwingConstants.LEADING);
        title.setIconTextGap(6);
        title.setFont(FontManager.getRunescapeBoldFont());
        title.setForeground(Color.WHITE);
        titleRow.add(title, BorderLayout.WEST);

        var actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 4, 0));
        actions.setBackground(ColorScheme.DARK_GRAY_COLOR);
        // A compact red button shows the routing context in a copy box below the header and opens
        // GitHub's new-issue page (a bare link: nothing rides in the URL, no clipboard API).
        var reportButton = new JButton("Report an issue");
        reportButton.setFont(FontManager.getRunescapeSmallFont());
        reportButton.setForeground(ColorScheme.PROGRESS_ERROR_COLOR);
        reportButton.setMargin(new Insets(2, 6, 2, 6));
        reportButton.setFocusPainted(false);
        reportButton.setToolTipText("<html>Shows your routes and settings in a box to copy, and opens<br>"
            + "GitHub: paste the context into the issue.<br>"
            + "First calculate the route that's misbehaving, so the report captures it.</html>");
        reportButton.addActionListener(e -> plugin.reportIssue());
        actions.add(reportButton);
        actions.add(control(new IconActionLabel(RouteIcons.GITHUB, RouteIcons.GITHUB,
            "View the project on GitHub", () -> LinkBrowser.browse(GITHUB_REPO_URL))));
        actions.add(control(new IconActionLabel(RouteIcons.DISCORD, RouteIcons.DISCORD,
            "Join the GPS Discord", () -> LinkBrowser.browse(DISCORD_URL))));
        // Occasional actions (snapshot, reset) tuck into the burger.
        var actionsMenu = new JPopupMenu();
        var debugItem = new JMenuItem("Save debug snapshot", RouteIcons.DEBUG);
        debugItem.setToolTipText("Save a debug snapshot of the current routes to disk (for reproducing issues)");
        debugItem.addActionListener(e -> plugin.captureDebugSnapshot());
        actionsMenu.add(debugItem);
        var resetItem = new JMenuItem("Reset excluded methods", RouteIcons.CLEAR);
        resetItem.setToolTipText("Re-include every method you've disabled");
        resetItem.addActionListener(e -> plugin.clearExclusions());
        actionsMenu.add(resetItem);
        var menuButton = new IconActionLabel[1];
        menuButton[0] = new IconActionLabel(RouteIcons.MENU, RouteIcons.MENU_HOVER, "More actions",
            () -> actionsMenu.show(menuButton[0], 0, menuButton[0].getHeight()));
        actions.add(control(menuButton[0]));
        titleRow.add(actions, BorderLayout.EAST);
        return titleRow;
    }

    /**
     * The "Report an issue" copy box: the routing context appears here for the player to copy BY
     * HAND into the GitHub issue that just opened; no clipboard API, no data in the URL, and they
     * see exactly what they are sharing. Hidden until the button is used.
     */
    private void buildReportBox() {
        reportBox.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        reportBox.setBorder(new EmptyBorder(6, 6, 6, 6));
        reportBox.setVisible(false);
        var reportTitleRow = new JPanel(new BorderLayout());
        reportTitleRow.setBackground(ColorScheme.DARKER_GRAY_COLOR);
        var reportTitle = new JLabel("<html>Select all (Ctrl+A), copy (Ctrl+C), and paste into the GitHub issue:</html>");
        reportTitle.setFont(FontManager.getRunescapeSmallFont());
        reportTitle.setForeground(ColorScheme.PROGRESS_COMPLETE_COLOR);
        reportTitleRow.add(reportTitle, BorderLayout.CENTER);
        var reportHide = new JButton("Hide");
        reportHide.setFont(FontManager.getRunescapeSmallFont());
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
        reportContext.setBackground(ColorScheme.DARK_GRAY_COLOR);
        reportContext.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
        reportContext.setFont(FontManager.getRunescapeSmallFont());
        var reportScroll = new JScrollPane(reportContext);
        reportScroll.setBorder(null);
        // Fixed height, zero preferred width: a text area reports its longest line as preferred
        // width even when wrapping, which would stretch the whole sidebar (audit-panel lesson).
        reportScroll.setPreferredSize(new Dimension(0, 150));
        reportBox.add(reportScroll, BorderLayout.CENTER);
    }

    /** The two travel choices. Either can use the character’s unlocked networks. */
    private JPanel modeRow() {
        var modeRow = new JPanel(new GridLayout(1, 2, 4, 0));
        modeRow.setBackground(ColorScheme.DARK_GRAY_COLOR);
        modeRow.setBorder(new EmptyBorder(8, 0, 0, 0));
        modeRow.add(modeButton(inventory, () -> plugin.setRoutesMode(AlternativeRoutesMode.OWNED_INVENTORY),
            "Skip bank stops. Use what you carry or wear and travel you have unlocked."));
        modeRow.add(modeButton(bank, () -> {
            if (plugin.getRoutesMode() == AlternativeRoutesMode.OWNED_INVENTORY)
                plugin.setRoutesMode(plugin.getBankRoutesMode());
        }, "Stop at a bank when it saves time."));
        return modeRow;
    }

    private JButton modeButton(JButton button, Runnable action, String tooltip) {
        button.setToolTipText(tooltip);
        button.setFont(FontManager.getRunescapeSmallFont());
        button.setFocusPainted(false);
        button.addActionListener(e -> action.run());
        return button;
    }

    private static void styleModeButton(JButton button, boolean active) {
        button.setForeground(active ? ColorScheme.BRAND_ORANGE : ColorScheme.LIGHT_GRAY_COLOR);
        button.setBackground(active ? ColorScheme.DARKER_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
        button.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(active ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR),
            new EmptyBorder(3, 0, 3, 0)));
    }
}

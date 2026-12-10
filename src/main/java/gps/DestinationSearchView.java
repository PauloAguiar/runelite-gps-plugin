package gps;

import gps.Destinations.Entry;
import gps.Destinations.NearestOption;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.swing.*;
import javax.swing.border.*;
import net.runelite.client.ui.components.*;

import static net.runelite.client.ui.FontManager.*;
import static net.runelite.client.ui.ColorScheme.*;
import static gps.WorldPointUtil.*;
import static gps.PanelWidgets.*;
import static gps.RouteIcons.*;
import static gps.RouteIcons.Glyph.*;

/**
 * The "Go to" destination search (panel series P1, out of the panel class): type a place or
 * amenity ("Falador bank", "nearest altar") or coordinates and pick a result to set it as the
 * GPS destination; an empty box offers the saved favourites and the recent selections. The
 * results float in a non-focusable popup under the field (inline results pushed the whole panel
 * down while typing), navigable by keyboard and mouse alike. Above the search sits an inline
 * favourite editor (the heart), below it the "Find nearest" row.
 */
final class DestinationSearchView extends JPanel {
    // The Bank quick button, restyled while a click would add a stop (see showBankStop).
    private JButton bankButton;
    private boolean bankButtonAddsStop;
    private static final int MAX_DESTINATION_RESULTS = 12;
    // "x, y" or "x y", with an optional plane (0-3): x is 4 digits (the playable range is roughly
    // 1000-4600), y 4-5 digits (surface ~3000-4200; dungeon/instance planes reach past 10000).
    private static final Pattern COORDINATE_QUERY = Pattern.compile("(\\d{4})[,;\\s]+(\\d{4,5})(?:[,;\\s]+([0-3]))?");
    // Selected search-result row: a blue-tinted background plus a GPS-blue accent bar; the two
    // near-identical dark greys the highlight used before were invisible when arrowing through.
    private static final Color RESULT_SELECTED_BG = new Color(0x2E3E5E);

    private final ShortestPathPlugin plugin;
    private final IconTextField searchField = new IconTextField();
    private final JPanel results = column(DARKER_GRAY_COLOR);
    // The search results float over the panel in a non-focusable popup anchored under the search
    // field (autocomplete-style).
    private final JPopupMenu popup = darkMenu();
    // The name-search index (places + dungeons + minigames), built once the transport data is
    // available: it is session-static, so caching avoids rescanning transports on every keystroke.
    private List<Entry> index;
    // The currently-shown search result rows and their entries (parallel), plus the keyboard-
    // selected index into them (-1 = none). Up/Down move it, Enter picks it; mouse hover keeps it
    // in sync so both input methods share one highlight.
    private final List<JPanel> resultRows = new ArrayList<>();
    private final List<Entry> resultEntries = new ArrayList<>();
    private int selectedResult = -1;
    // The inline favourite editor.
    private final JPanel favoriteEditor = column(DARK_GRAY_COLOR);
    private final JTextField favoriteLabelInput = new JTextField();
    private final JTextField favoritePositionInput = new JTextField();
    private final JLabel favoriteError = new JLabel();

    DestinationSearchView(ShortestPathPlugin plugin) {
        this.plugin = plugin;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(DARK_GRAY_COLOR);
        pad(this, 10, 0, 0, 0);

        // Header: the section label plus the favourite-saving heart on the right.
        var header = panel(new BorderLayout(), DARK_GRAY_COLOR);
        header.add(sectionLabel("Go to a place"), BorderLayout.CENTER);
        var saveFavorite = new IconActionLabel(FAVORITE.icon, FAVORITE_HOVER.icon,
            sidebarText("favoritePosition"),
            this::toggleFavoriteEditor);
        header.add(verticallyCentered(control(saveFavorite)), BorderLayout.EAST);

        buildFavoriteEditor();
        // Above the "Go to a place" header: saving a favourite is its own little task, not part
        // of the search flow below it.
        add(fullWidth(favoriteEditor));
        add(fullWidth(header));
        buildSearchField();
        add(searchField);

        // Hosted in a floating popup under the search field, NOT in the panel flow. Non-focusable
        // so typing stays in the search field while the popup is showing.
        popup.setFocusable(false);
        popup.setLayout(new BorderLayout());
        popup.add(results, BorderLayout.CENTER);

        // "Find nearest": a single button opening a menu of amenity types; picking one routes to the
        // closest of that type using available teleports.
        add(buildNearestRow());
    }

    /**
     * Focuses the search box and selects any existing text, so the focus-search hotkey lands the
     * caret ready to type. Marshalled to the EDT and deferred so the panel (just opened by the
     * hotkey) is laid out and focusable first.
     */
    void focusSearch() {
        SwingUtilities.invokeLater(() -> {
            searchField.requestFocusInWindow();
            JTextField inner = innerTextField(searchField);
            if (inner != null) inner.selectAll();
            // Surface the recent-searches list (the focus listener does this too, but requesting
            // focus on an already-focused field will not re-fire it).
            renderResults();
        });
    }

    /** Closes the results popup (the panel is being hidden). */
    void hidePopup() { popup.setVisible(false); }

    /**
     * Parses a typed coordinate query into a packed world point, or {@link WorldPointUtil#UNDEFINED}
     * when the text is not a plausible in-world coordinate pair.
     */
    static int parseCoordinateQuery(String query) {
        Matcher matcher = COORDINATE_QUERY.matcher(query);
        if (!matcher.matches()) return UNDEFINED;
        int x = Integer.parseInt(matcher.group(1));
        int y = Integer.parseInt(matcher.group(2));
        int plane = matcher.group(3) != null ? Integer.parseInt(matcher.group(3)) : 0;
        if (x > 4600 || y > 12900) return UNDEFINED;
        return packWorldPoint(x, y, plane);
    }

    /**
     * The name matches for {@code query} in {@code pool}, best first: the score tiers (exact,
     * prefix, word prefixes, substring, subsequence) rank the list; proximity to {@code player}
     * breaks ties within a tier, or the name when the player's position is unknown; at most
     * {@link #MAX_DESTINATION_RESULTS}.
     */
    static List<Entry> rank(List<Entry> pool, String query, int player) {
        List<Entry> matches = new ArrayList<>();
        Map<Entry, Integer> scores = new HashMap<>();
        for (var entry : pool) {
            int score = SearchMatcher.score(entry.name, query);
            if (score > 0) {
                matches.add(entry);
                scores.put(entry, score);
            }
        }
        Comparator<Entry> byScore = Comparator.comparingInt(e -> -scores.getOrDefault(e, 0));
        if (player != UNDEFINED)
            matches.sort(byScore.thenComparingInt(e -> distanceBetween(player, e.packedPosition)));
        else matches.sort(byScore.thenComparing(e -> e.name));
        return matches.size() > MAX_DESTINATION_RESULTS ? matches.subList(0, MAX_DESTINATION_RESULTS) : matches;
    }

    private void buildFavoriteEditor() {
        // Two labelled fields: Name and At (coordinates, prefilled with the current tile;
        // "3221 3218", "3221,3218,1" and "3221, 3218 0" all parse; empty = current tile). Tab
        // moves between them, Enter saves from either, Esc closes.
        KeyAdapter escapeCloses = new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) favoriteEditor.setVisible(false);
            }
        };
        for (var field : new JTextField[]{favoriteLabelInput, favoritePositionInput}) {
            field.setBackground(DARKER_GRAY_COLOR);
            field.setForeground(Color.WHITE);
            field.setCaretColor(Color.WHITE);
            field.setFont(getRunescapeSmallFont());
            field.addActionListener(e -> attemptSaveFavorite());
            field.addKeyListener(escapeCloses);
        }
        favoriteLabelInput.setToolTipText(sidebarText("favoriteName"));
        favoritePositionInput.setToolTipText(sidebarText("coordinates"));
        var favoriteSave = new JButton("Save");
        favoriteSave.setMargin(new Insets(2, 8, 2, 8));
        favoriteSave.setFont(getRunescapeSmallFont());
        favoriteSave.addActionListener(e -> attemptSaveFavorite());
        var positionRow = panel(new BorderLayout(4, 0), DARK_GRAY_COLOR);
        positionRow.add(favoritePositionInput, BorderLayout.CENTER);
        positionRow.add(favoriteSave, BorderLayout.EAST);
        favoriteError.setForeground(PROGRESS_ERROR_COLOR);
        favoriteError.setFont(getRunescapeSmallFont());
        favoriteError.setVisible(false);
        pad(favoriteEditor, 0, 0, 6, 0);
        favoriteEditor.setAlignmentX(LEFT_ALIGNMENT);
        favoriteError.setAlignmentX(LEFT_ALIGNMENT);
        // Title row: the section label plus a red cross to close (the heart also toggles, Esc too).
        var titleRow = panel(new BorderLayout(), DARK_GRAY_COLOR);
        titleRow.add(sectionLabel("Save a favourite"), BorderLayout.CENTER);
        var close = new IconActionLabel(CROSS_RED.icon, CROSS_RED_HOVER.icon,
            "Close without saving", () -> favoriteEditor.setVisible(false));
        titleRow.add(verticallyCentered(control(close)), BorderLayout.EAST);
        favoriteEditor.add(fullWidth(titleRow));
        favoriteEditor.add(favoriteFieldRow("Name", favoriteLabelInput));
        favoriteEditor.add(Box.createVerticalStrut(3));
        favoriteEditor.add(favoriteFieldRow("At", positionRow));
        favoriteEditor.add(favoriteError);
        favoriteEditor.setVisible(false);
    }

    private void buildSearchField() {
        searchField.setIcon(IconTextField.Icon.SEARCH);
        searchField.setBackground(DARKER_GRAY_COLOR);
        searchField.setHoverBackgroundColor(DARK_GRAY_HOVER_COLOR);
        searchField.setToolTipText(sidebarText("search"));
        // Taller than the default field height for an easier click target and more presence: it
        // is the section's primary control.
        int searchHeight = 32;
        searchField.setPreferredSize(new Dimension(searchField.getPreferredSize().width, searchHeight));
        searchField.setMinimumSize(new Dimension(0, searchHeight));
        searchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, searchHeight));
        searchField.setAlignmentX(LEFT_ALIGNMENT);
        onTextChanged(searchField.getDocument(), this::renderResults);
        // Clicking into the empty box offers the recent searches; IconTextField does not expose its
        // inner text field, so find it in the component tree to hear focus.
        JTextField inner = innerTextField(searchField);
        if (inner == null) return;
        inner.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) {
                renderResults();
            }
        });
        // Up/Down move the highlighted result, Enter picks it, Escape closes the popup, so a
        // destination can be chosen without leaving the keyboard.
        inner.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (!popup.isVisible()) return;
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN: moveSelection(1); break;
                    case KeyEvent.VK_UP: moveSelection(-1); break;
                    case KeyEvent.VK_ENTER:
                        if (selectedResult < 0 || selectedResult >= resultEntries.size()) return;
                        selectEntry(resultEntries.get(selectedResult));
                        break;
                    case KeyEvent.VK_ESCAPE: popup.setVisible(false); break;
                    default: return;
                }
                e.consume();
            }
        });
    }

    /**
     * The nearest-X row: a compact "Find nearest" opener plus icon-only quick buttons for the most
     * common targets (bank, bank-and-back); the full-width button pulled attention away from the
     * search box above, the section's primary control.
     */
    private JPanel buildNearestRow() {
        var row = panel(new BorderLayout(4, 0), DARK_GRAY_COLOR);
        pad(row, 4, 0, 0, 0);

        JButton menuButton = subtleButton(new JButton("Find nearest…"));
        menuButton.setHorizontalAlignment(SwingConstants.CENTER);
        menuButton.setToolTipText(sidebarText("nearest"));
        menuButton.addActionListener(e -> showNearestMenu(menuButton));
        row.add(menuButton, BorderLayout.CENTER);

        var quick = panel(new FlowLayout(FlowLayout.LEADING, 4, 0), DARK_GRAY_COLOR);
        JButton bank = nearestQuickButton("bank");
        bankButton = bank;
        if (bank != null) quick.add(bank);
        JButton bankAndBack = nearestQuickButton("bank_round_trip");
        if (bankAndBack != null) quick.add(bankAndBack);
        row.add(quick, BorderLayout.EAST);

        return fullWidth(row);
    }

    /**
     * Shows on the Bank quick button whether a click adds a stop: with a route under way (or a bank
     * trip that will resume one) the route resumes after the bank, so the icon carries a "+" badge
     * and the tooltip says so. Bank (and back) keeps its look: it returns to where you are anyway.
     * Called on every render; restyles only on a change. EDT.
     */
    void showBankStop(boolean addsStop) {
        if (bankButton == null || addsStop == bankButtonAddsStop) return;
        bankButtonAddsStop = addsStop;
        bankButton.setIcon(bankButtonIcon(addsStop));
        bankButton.setToolTipText(BankDetour.bankButtonTooltip(addsStop));
    }

    /** An icon-only quick button running one nearest-X option directly (tooltip names it). */
    private JButton nearestQuickButton(String optionId) {
        for (var option : Destinations.NEAREST_OPTIONS) {
            if (option.id.equals(optionId)) {
                JButton button = subtleButton(new JButton(destinationIcon(option.id)));
                button.setToolTipText("Nearest " + option.label.toLowerCase(Locale.ROOT));
                button.addActionListener(e -> runNearestOption(option));
                return button;
            }
        }
        return null;
    }

    /** Runs one nearest-X option, shared by the menu items and the quick buttons (see DestinationController.goToNearest). */
    private void runNearestOption(NearestOption option) {
        plugin.goToNearest(option);
        searchField.setText("");
    }

    private void showNearestMenu(JComponent anchor) {
        var menu = darkMenu();
        for (var option : Destinations.NEAREST_OPTIONS) {
            var item = new JMenuItem(option.label, destinationIcon(option.id));
            styleMenuItem(item);
            item.setIconTextGap(6);
            item.addActionListener(e -> runNearestOption(option));
            menu.add(item);
        }
        menu.show(anchor, 0, anchor.getHeight());
    }

    /** The cached name-search index; (re)built only once the transport data is available. */
    private List<Entry> index() {
        List<Entry> cached = index;
        if (cached != null) return cached;
        List<Entry> built = Destinations.searchable(plugin.getTransports());
        if (plugin.getTransports() != null) index = built;
        return built;
    }

    private void renderResults() {
        results.removeAll();
        resultRows.clear();
        resultEntries.clear();
        selectedResult = -1;
        String query = searchField.getText().trim();
        int player = plugin.getLastKnownPlayerLocation();
        if (query.isEmpty()) {
            // An empty box offers the saved favourites and the recent selections instead of hiding:
            // reopening a frequent destination without retyping it.
            List<Entry> favorites = plugin.getFavoriteDestinations();
            List<Entry> history = plugin.getSearchHistory();
            if (favorites.isEmpty() && history.isEmpty()) {
                popup.setVisible(false);
                return;
            }
            if (!favorites.isEmpty()) {
                results.add(resultsHeader("Favourites"));
                for (var entry : favorites) addResultRow(entry, player);
            }
            if (!history.isEmpty()) {
                results.add(resultsHeader("Recent searches"));
                for (var entry : history) addResultRow(entry, player);
            }
            preselectFirstResult();
            showPopup();
            return;
        }

        // A typed coordinate pair ("3221, 3218", "3221 3218", optional plane "3221 3218 1") becomes
        // a direct route-to-tile result ahead of the name matches.
        int coordinate = parseCoordinateQuery(query);
        if (coordinate != UNDEFINED) {
            int plane = unpackWorldPlane(coordinate);
            addResultRow(new Entry("coordinates",
                "Tile (" + unpackWorldX(coordinate) + ", " + unpackWorldY(coordinate)
                    + (plane > 0 ? ", plane " + plane : "") + ")",
                coordinate), player);
        }

        // "nearest altar", or a bare category word: the category's nearest-of row comes first.
        NearestOption nearest = Destinations.parseNearest(query);
        if (nearest != null) {
            Set<Integer> tiles = Destinations.tilesForCategory(nearest.id, plugin.getTransports());
            if (!tiles.isEmpty()) {
                String label = nearest.label;
                addResultRow(new Entry("bank_round_trip".equals(nearest.id) ? "bank" : nearest.id,
                    "Nearest " + Character.toLowerCase(label.charAt(0)) + label.substring(1),
                    UNDEFINED, tiles, nearest), player);
            }
        }

        // Fuzzy match, best first (see rank). Saved favourites are part of the pool, matched by
        // their label.
        List<Entry> pool = new ArrayList<>(plugin.getFavoriteDestinations());
        pool.addAll(index());
        for (var entry : rank(pool, query, player)) addResultRow(entry, player);
        if (resultEntries.isEmpty()) {
            results.add(resultsHeader("No matching destination"));
        }
        preselectFirstResult();
        showPopup();
    }

    /** Builds a result row, adds it to the popup and tracks it for keyboard navigation. */
    private void addResultRow(Entry entry, int player) {
        JPanel row = destinationRow(entry, player);
        resultEntries.add(entry);
        resultRows.add(row);
        results.add(row);
    }

    /** A small grey group header inside the results popup ("Favourites", "Recent searches"). */
    private static JLabel resultsHeader(String text) {
        var header = smallLabel(text, Color.GRAY);
        pad(header, 2, 4, 2, 4);
        return header;
    }

    /** A small captioned row for the favourite editor (caption west, component center). */
    private static JPanel favoriteFieldRow(String caption, Component component) {
        var row = panel(new BorderLayout(6, 0), DARK_GRAY_COLOR);
        row.setAlignmentX(LEFT_ALIGNMENT);
        var label = smallLabel(caption, LIGHT_GRAY_COLOR);
        label.setPreferredSize(new Dimension(34, label.getPreferredSize().height));
        row.add(label, BorderLayout.WEST);
        row.add(component, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height + 4));
        return row;
    }

    /** The heart button: shows (or hides) the inline favourite editor, prefilled with the current tile. */
    private void toggleFavoriteEditor() {
        if (favoriteEditor.isVisible()) {
            favoriteEditor.setVisible(false);
            return;
        }
        int player = plugin.getLastKnownPlayerLocation();
        String prefill = "";
        if (player != UNDEFINED) {
            int plane = unpackWorldPlane(player);
            prefill = unpackWorldX(player) + " " + unpackWorldY(player) + (plane > 0 ? " " + plane : "");
        }
        favoriteLabelInput.setText("");
        favoritePositionInput.setText(prefill);
        favoriteError.setVisible(false);
        favoriteEditor.setVisible(true);
        favoriteEditor.revalidate();
        // Name first: type the label, Tab to adjust the (prefilled) position, Enter to save.
        favoriteLabelInput.requestFocusInWindow();
    }

    /** Enter/Save in the inline editor: label + position (empty position = current tile). */
    private void attemptSaveFavorite() {
        String label = favoriteLabelInput.getText().trim();
        if (label.isEmpty()) {
            favoriteInputError(sidebarText("missingName"));
            favoriteLabelInput.requestFocusInWindow();
            return;
        }
        String positionText = favoritePositionInput.getText().trim();
        int position = positionText.isEmpty() ? plugin.getLastKnownPlayerLocation() : parseCoordinateQuery(positionText);
        if (position == UNDEFINED) {
            favoriteInputError(positionText.isEmpty() ? sidebarText("missingPosition")
                : sidebarText("invalidPosition"));
            favoritePositionInput.requestFocusInWindow();
            return;
        }
        plugin.addFavoriteDestination(label, position);
        favoriteEditor.setVisible(false);
        if (popup.isVisible()) renderResults();
    }

    private void favoriteInputError(String message) {
        favoriteError.setText(message);
        favoriteError.setVisible(true);
        favoriteEditor.revalidate();
    }

    /** Preselects the top result so Enter works immediately; -1 when there are none. */
    private void preselectFirstResult() {
        selectedResult = resultRows.isEmpty() ? -1 : 0;
        applySelectionHighlight();
    }

    /** Highlights the selected row (shared by keyboard and mouse) and resets the rest. */
    private void applySelectionHighlight() {
        for (int i = 0; i < resultRows.size(); i++) {
            boolean selected = i == selectedResult;
            JPanel row = resultRows.get(i);
            row.setBackground(selected ? RESULT_SELECTED_BG : DARKER_GRAY_COLOR);
            // The accent bar replaces 3px of the left padding, so the row text does not shift.
            row.setBorder(selected ? BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, BANNER_INFO_ACCENT),
                    new EmptyBorder(3, 1, 3, 4)) : new EmptyBorder(3, 4, 3, 4));
        }
    }

    /** Moves the keyboard selection by {@code delta}, wrapping around the result list. */
    private void moveSelection(int delta) {
        if (resultRows.isEmpty()) return;
        selectedResult = Math.floorMod(selectedResult + delta, resultRows.size());
        applySelectionHighlight();
    }

    /** Commits a destination selection (from a click or Enter): route to it, remember it, close. */
    private void selectEntry(Entry entry) {
        Entry resolved = withTiles(entry);
        if (resolved.nearest != null) plugin.goToNearest(resolved.nearest);
        else if (resolved.tiles.size() > 1)
            // A named amenity (Falador Bank: every booth): the nearest of its tiles, like "nearest X".
            plugin.setNearestCategory(resolved.tiles, resolved.name);
        else plugin.setDestination(entry.packedPosition, "search");
        if (entry.nearest == null) plugin.recordSearchSelection(entry);
        // Clearing the text re-renders the popup with the recent list; a selection should end the
        // interaction instead.
        searchField.setText("");
        popup.setVisible(false);
    }

    /**
     * History and favourite entries persist one tile; a named amenity's full tile set comes back
     * from the index by category and name.
     */
    private Entry withTiles(Entry entry) {
        if (entry.tiles.size() > 1 || entry.nearest != null) return entry;
        for (var indexed : index()) {
            if (indexed.tiles.size() > 1 && indexed.category.equals(entry.category) && indexed.name.equals(entry.name))
                return indexed;
        }
        return entry;
    }

    /**
     * Floats the results over the panel, matching the search field's width. Re-showing on every
     * keystroke would flicker and can steal the caret, so a visible popup is resized in place.
     */
    private void showPopup() {
        int width = Math.max(searchField.getWidth(), 180);
        popup.setPreferredSize(new Dimension(width, results.getPreferredSize().height + 2));
        if (popup.isVisible()) {
            popup.revalidate();
            popup.repaint();
            popup.pack();
        }
        else popup.show(searchField, 0, searchField.getHeight());
    }

    private JPanel destinationRow(Entry entry, int player) {
        var row = panel(new BorderLayout(6, 0), DARKER_GRAY_COLOR);
        pad(row, 3, 4, 3, 4);
        row.setCursor(new Cursor(Cursor.HAND_CURSOR));

        var name = new JLabel(entry.name, destinationIcon(entry.category), SwingConstants.LEADING);
        name.setIconTextGap(3);
        name.setForeground(Color.WHITE);
        name.setFont(getRunescapeSmallFont());
        row.add(name, BorderLayout.CENTER);

        var east = transparentPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        if (entry.nearest == null && entry.tiles.size() > 1) {
            // A named amenity: say which kind, since "Falador Bank" and "Falador" sit side by side.
            var chip = smallLabel(Destinations.categoryLabel(entry.category), Color.GRAY);
            east.add(chip);
        }
        if (player != UNDEFINED && entry.packedPosition != UNDEFINED) {
            int distance = distanceBetween(player, entry.packedPosition);
            if (distance != Integer.MAX_VALUE) {
                var dist = smallLabel(distance + " tiles", Color.GRAY);
                east.add(dist);
            }
        }
        if ("favorite".equals(entry.category)) {
            east.add(new IconActionLabel(CROSS.icon, CROSS_HOVER.icon, "Remove this favourite", () -> {
                plugin.removeFavoriteDestination(entry);
                renderResults();
            }));
        }
        if (east.getComponentCount() > 0) row.add(verticallyCentered(east), BorderLayout.EAST);

        row.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                selectEntry(entry);
            }

            @Override public void mouseEntered(MouseEvent e) {
                // Move the shared selection to the hovered row so keyboard and mouse agree.
                selectedResult = resultRows.indexOf(row);
                applySelectionHighlight();
            }
        });
        return row;
    }
}

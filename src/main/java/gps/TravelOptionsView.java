package gps;

import java.awt.*;
import java.util.*;
import java.util.List;
import javax.swing.*;

import static net.runelite.client.ui.ColorScheme.*;
import static gps.PanelWidgets.*;

/**
 * The "Travel options" slot (panel series P3, out of the panel class): one collapsible home for
 * everything routing may use, the player-stated configuration sections and the teleport-methods
 * catalog, all sharing the same header style. The catalog rows retain their own scrollbar
 * within the sidebar controls. Rebuilt only when its
 * inputs change: routes stream several updates per generation, and rebuilding a thousand
 * catalog rows on the EDT for each of them made the toggles unresponsive (the row under the
 * cursor kept being replaced).
 */
final class TravelOptionsView extends JPanel {
    private final ShortestPathPlugin plugin;
    private final ConfigSectionsView sections;
    private final MethodCatalogView catalog;
    private boolean expanded;

    TravelOptionsView(ShortestPathPlugin plugin, Runnable refreshAll) {
        this.plugin = plugin;
        expanded = mainSectionOpen();
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(DARK_GRAY_COLOR);
        sections = new ConfigSectionsView(plugin, this::rebuild, refreshAll);
        catalog = new MethodCatalogView(plugin, this::rebuild, () -> {
            revalidate();
            repaint();
        });
    }

    private boolean mainSectionOpen() {
        return !Boolean.TRUE.equals(plugin.configValue("travelOptionsCollapsed", Boolean.class));
    }

    void openPanel() {
        expanded = mainSectionOpen();
        sections.collapse();
        catalog.collapse();
        rebuild();
    }

    private void toggle() {
        expanded = !expanded;
        plugin.setPanelConfig("travelOptionsCollapsed", !expanded);
        if (!expanded) {
            sections.collapse();
            catalog.collapse();
        }
    }

    /** Whether the inputs changed since the slot was last built. */
    boolean needsRebuild(List<TeleportMethod> newCatalog, Set<TeleportMethod> exclusions,
        Map<TeleportMethod, MethodAvailability> unavailable) {
        return getComponentCount() == 0 || !catalog.matchesInputs(newCatalog, exclusions, unavailable, plugin.getRoutesMode());
    }

    /** Rebuilds the slot for the given inputs, carrying the catalog rows' scroll position over. */
    void rebuild(List<TeleportMethod> newCatalog, Set<TeleportMethod> exclusions, Map<TeleportMethod, MethodAvailability> unavailable) {
        catalog.update(newCatalog, exclusions, unavailable);
        rebuild();
    }

    /** The Log-storage-low banner for the notes strip (see ConfigSectionsView). */
    JPanel balloonLowBanner(List<String> lowTypes) { return sections.balloonLowBanner(lowTypes); }

    /** The tier menu for a method, shared by the route cards and the catalog rows. */
    void showPriorityMenu(Component anchor, TeleportMethod method) { catalog.showPriorityMenu(anchor, method); }

    /** Rebuilds with the current inputs (a header toggle, a tier or funnel change). */
    private void rebuild() {
        // The rebuild replaces the method-rows scroll pane; carry its position over so toggling a
        // method or category (which regenerates routes and re-renders) does not jump the list back
        // to the top.
        int rowsScrollPosition = catalog.scrollPosition();
        catalog.countMethods(plugin.getRoutesMode());
        removeAll();
        add(section());
        revalidate();
        repaint();
        catalog.restoreScroll(rowsScrollPosition);
    }

    private JPanel section() {
        List<TeleportMethod> methods = catalog.catalog();
        JPanel section = sectionShell(new JLabel("Travel options"),
            sidebarText("travelOptions"),
            expanded, this::toggle,
            methods.isEmpty() ? "" : catalog.enabledCount() + "/" + methods.size(),
            LIGHT_GRAY_COLOR, true, this::rebuild);
        if (!expanded) {
            catalog.slotCollapsed();
            return section;
        }

        var body = column(DARK_GRAY_COLOR);
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        pad(body, 0, 8, 0, 0);
        for (var part : sections.sections()) body.add(part);
        if (!methods.isEmpty()) body.add(catalog.section());
        section.add(body);
        return section;
    }
}

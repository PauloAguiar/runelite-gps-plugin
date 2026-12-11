package gps;

import java.awt.*;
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
    final MethodCatalogView catalog;
    private boolean expanded;

    TravelOptionsView(ShortestPathPlugin plugin, Runnable refreshAll) {
        this.plugin = plugin;
        expanded = mainSectionOpen();
        configureColumn(this, DARK_GRAY_COLOR);
        sections = new ConfigSectionsView(plugin, this::rebuild, refreshAll);
        catalog = new MethodCatalogView(plugin, this::rebuild, () -> relayout(this));
        rebuild();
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

    /** Rebuilds with the current inputs (a header toggle, a tier or funnel change). */
    void rebuild() {
        catalog.countMethods(plugin.getRoutesMode());
        removeAll();
        add(section());
        relayout(this);
    }

    private JPanel section() {
        String count = catalog.summary();
        JPanel section = sectionShell(new JLabel("Travel options"), sidebarText("travelOptions"), expanded, this::toggle, count,
            LIGHT_GRAY_COLOR, true, this::rebuild);
        if (!expanded) {
            catalog.slotCollapsed();
            return section;
        }

        var body = column(DARK_GRAY_COLOR);
        insetRow(body, 0, 8, 0, 0);
        for (var part : sections.sections()) body.add(part);
        if (!count.isEmpty()) body.add(catalog.section());
        section.add(body);
        return section;
    }
}

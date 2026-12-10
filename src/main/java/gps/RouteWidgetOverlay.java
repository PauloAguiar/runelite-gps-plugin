package gps;

import java.awt.*;
import java.awt.geom.*;
import net.runelite.api.*;
import net.runelite.api.widgets.*;
import net.runelite.client.ui.overlay.*;

/** Frames the active route's destination in an open travel menu, or the next spell in the spellbook. */
final class RouteWidgetOverlay extends Overlay {
    private final Client client;
    private final ShortestPathPlugin plugin;
    private final FairyRingHighlighter fairyRing = new FairyRingHighlighter();

    RouteWidgetOverlay(Client client, ShortestPathPlugin plugin) {
        this.client = client;
        this.plugin = plugin;
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
        setPriority(PRIORITY_LOW);
    }

    @Override public Dimension render(Graphics2D graphics) {
        if (!plugin.display().highlightRouteItem) return null;
        RouteOption route = plugin.getDisplayedRoute();
        TeleportMethod method = route == null ? null : route.nextMenuMethod(plugin.displayedRouteProgress());
        if (method == null) return null;
        Widget target;
        switch (method.getType()) {
            case TELEPORTATION_ITEM: target = ScrollBookRows.target(client, method); break;
            case FAIRY_RING: target = fairyRing.find(client, method.getDisplayInfo()); break;
            case TELEPORTATION_SPELL: target = spell(); break;
            default: target = NetworkMenuRows.find(client, method);
        }
        if (target != null && !target.isHidden()) frame(graphics, target, plugin.display().colourRouteItem);
        return null;
    }

    private Widget spell() {
        RouteItemCue cue = plugin.nextStepItems();
        if (cue == null || cue.spell == null) return null;
        int component = SpellWidgets.componentFor(cue.spell);
        Widget spell = component < 0 ? null : client.getWidget(component);
        if ((spell == null || spell.isHidden()) && cue.swap != null && cue.swap.startsWith("Spellbook Swap"))
            spell = client.getWidget(SpellWidgets.componentFor("Spellbook Swap"));
        return spell;
    }

    static void frame(Graphics2D graphics, Widget target, Color colour) {
        Rectangle bounds = target.getBounds();
        Rectangle visible = new Rectangle(bounds);
        if (target.getType() == WidgetType.TEXT) visible.grow(4, 0);
        for (Widget parent = target.getParent(); parent != null; parent = parent.getParent()) {
            if (parent.getType() == WidgetType.LAYER) visible = visible.intersection(parent.getBounds());
        }
        if (!visible.intersects(bounds)) return;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            // Fit the sides to the visible column. Vertically, let scrolled rows slide out of view.
            g.clip(visible);
            g.setColor(colour);
            g.setStroke(new BasicStroke(2));
            g.draw(new RoundRectangle2D.Double(visible.x + 1, bounds.y + 1, visible.width - 2, bounds.height - 2, 6, 6));
        }
        finally {
            g.dispose();
        }
    }
}

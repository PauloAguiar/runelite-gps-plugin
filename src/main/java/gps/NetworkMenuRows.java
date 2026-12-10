package gps;

import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID.*;
import net.runelite.api.widgets.Widget;

/** Resolve the active transport against the destination text actually drawn by the opened menu. */
final class NetworkMenuRows {
    static Widget find(Client client, TeleportMethod method) {
        String name = method.getDisplayInfo();
        if (name == null) return null;
        switch (method.getType()) {
            case TELEPORTATION_PORTAL_POH:
                if (!name.startsWith("Portal Nexus: ")) return null;
                name = name.substring("Portal Nexus: ".length());
                if (name.equals("Kourend")) name = "Kourend Castle";
                if (name.equals("Fenkenstrain's Castle")) name = "Fenken' Castle";
                if (name.startsWith("Respawn (")) name = "Respawn";
                return row(client, name, TelenexusTeleport.TEXT1, TelenexusTeleport.EXTRAS);
            case SPIRIT_TREE:
                // Scripts 217 and 9142 reuse these components for many unrelated menus.
                int options;
                if (row(client, SpiritTreeSync.TITLE, Menu.LJ_LAYER2) != null) options = Menu.LJ_LAYER1;
                else if (row(client, SpiritTreeSync.TITLE, MenuNew.TITLE) != null) options = MenuNew.TEXT;
                else return null;
                return row(client, PohNexus.menuName(name), options);
            case TELEPORTATION_BOX:
                if (method.getMount() != null) return null;
                name = PohNexus.menuName(name);
                if (name.equals("Chasm of Tears")) name = "Tears of Guthix";
                if (name.equals("Edgeville Monastery")) name = "Monastery";
                return row(client, name, PohJewelleryBox.DUELING, PohJewelleryBox.GAMING,
                    PohJewelleryBox.COMBAT, PohJewelleryBox.SKILLS, PohJewelleryBox.WEALTH, PohJewelleryBox.GLORY);
            default:
                return null;
        }
    }

    private static Widget row(Client client, String name, int... components) {
        Widget match = null;
        for (int id : components) {
            Widget group = client.getWidget(id);
            if (group == null || group.isHidden()) continue;
            Widget[] rows = group.getDynamicChildren();
            if (rows == null) continue;
            for (Widget row : rows) {
                if (row == null || row.isHidden()) continue;
                String text = row.getText();
                if (text == null || text.isEmpty() || text.contains(SpiritTreeSync.DISABLED_COLOUR)
                    || text.contains("<str>")) continue;
                String label = PohNexus.menuName(text);
                if (!label.equalsIgnoreCase(name) && !(name.equals("Your house")
                    && label.startsWith("Your house (") && label.endsWith(")"))) continue;
                if (match != null) return null;
                match = row;
            }
        }
        return match;
    }
}

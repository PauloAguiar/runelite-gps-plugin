package gps;

import gps.transport.Transport;
import gps.transport.TransportType;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.WorldType;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.util.Text;
import static gps.WorldPointUtil.*;

/** A mushtree is discovered by using it locally. The pendant binding, unlike trees, can be undone. */
@RequiredArgsConstructor public final class FossilTravel {
    private static final int[] TREES = {packWorldPoint(3764, 3879, 1), packWorldPoint(3760, 3758, 0),
        packWorldPoint(3676, 3755, 0), packWorldPoint(3676, 3871, 0)};
    private static final int HOUSE = packWorldPoint(3763, 3869, 1), PENDANT = 16;
    private static final String KEY = "discoveredMushtrees";
    private final Client client;
    private final ConfigManager profiles;
    private int trees, expires, origin;
    private boolean pendant, fromTree, carried, charged;

    public static int required(Transport edge) {
        if (edge.getType() == TransportType.MAGIC_MUSHTREE) return treeAt(edge.getDestination());
        if (edge.getDestination() == HOUSE && (edge.getType() == TransportType.TELEPORTATION_ITEM
            || edge.getType() == TransportType.TELEPORTATION_BOX)) return PENDANT;
        return 0;
    }

    static int treeAt(int tile) {
        for (int i = 0; i < TREES.length; i++) if (distanceBetween(tile, TREES[i]) <= 5) return 1 << i;
        return 0;
    }

    void reset() {
        trees = 0;
        pendant = false;
        expires = 0;
    }

    void restore() {
        Integer stored = profiles.getRSProfileConfiguration(ShortestPathPlugin.CONFIG_GROUP, KEY, Integer.class);
        trees = stored == null ? 0 : stored & 15;
    }

    private void discover(int tree) {
        if (tree == 0 || (trees & tree) != 0 || profiles.getRSProfileKey() == null) return;
        trees |= tree;
        profiles.setRSProfileConfiguration(ShortestPathPlugin.CONFIG_GROUP, KEY, trees);
    }

    private int tile() {
        return fromLocalInstance(client, client.getLocalPlayer());
    }

    void menu(MenuOptionClicked click) {
        if (client.getLocalPlayer() == null) return;
        MenuAction action = click.getMenuAction();
        if (click.getId() == ObjectID.FOSSIL_LAB_NECKLACE_ENCHANTER
            && (action == MenuAction.WIDGET_TARGET_ON_GAME_OBJECT || action == MenuAction.ITEM_USE_ON_GAME_OBJECT)) {
            pendant = false;
            expires = 0;
            return;
        }
        int id = click.getItemId();
        boolean item = id >= ItemID.NECKLACE_OF_DIGSITE_1 && id <= ItemID.NECKLACE_OF_DIGSITE_5;
        boolean mount = (action == MenuAction.GAME_OBJECT_FIRST_OPTION || action == MenuAction.GAME_OBJECT_SECOND_OPTION)
            && PohMount.DIGSITE.matches(click.getId());
        String option = click.getMenuOption();
        if (!(item || mount) || !(option.equalsIgnoreCase("Rub") || option.equalsIgnoreCase("Fossil Island")
            || option.equalsIgnoreCase("Teleport menu"))) return;
        carried = item;
        charged = false;
        origin = tile();
        fromTree = false;
        expires = client.getTickCount() + 12;
    }

    void pendantMessage(String message) {
        if (expires < client.getTickCount() || !carried || fromTree) return;
        String text = Text.removeTags(message);
        if (text.startsWith("Your Digsite Pendant has ") || text.equals("Your Digsite Pendant crumbles to dust.")) charged = true;
    }

    void mushtreeMenu() {
        if (client.getLocalPlayer() == null) return;
        origin = tile();
        int tree = treeAt(origin);
        if (tree == 0) return;
        discover(tree);
        fromTree = true;
        expires = client.getTickCount() + 2;
    }

    int observe() {
        if (client.getLocalPlayer() == null || !client.getWorldType().contains(WorldType.MEMBERS)) return 0;
        int tile = tile();
        if (tile == UNDEFINED) return trees | (pendant ? PENDANT : 0);
        if (expires > 0 && expires >= client.getTickCount()) {
            if (fromTree && distanceBetween(origin, tile) <= 5) {
                var menu = client.getWidget(InterfaceID.FossilMushtrees.UNIVERSE);
                if (menu != null && !menu.isHidden()) expires = client.getTickCount() + 2;
            }
            if (distanceBetween(origin, tile) > 8 && (!carried || fromTree || charged)) {
                if (fromTree) discover(treeAt(tile));
                else if (distanceBetween(tile, HOUSE) <= 2) pendant = true;
                expires = 0;
            }
        }
        if (!pendant && distanceBetween(tile, HOUSE) <= 6) {
            var message = client.getWidget(InterfaceID.Objectbox.TEXT);
            if (message != null && !message.isHidden() && message.getText() != null
                && Text.removeTags(message.getText().replace("<br>", " ")).contains("It seems to bind its magic to this place.")) pendant = true;
        }
        return trees | (pendant ? PENDANT : 0);
    }
}

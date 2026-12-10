package gps;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.StructComposition;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.util.Text;
import static net.runelite.api.gameval.VarbitID.*;

/** The personal slot order and destination names used by the game's nexus menu. */
final class PohNexus {
    private static final int DESTINATION_STRUCTS = 1377;
    private static final int DESTINATION_NAME = 660;
    private static final Pattern MENU_SHORTCUT = Pattern.compile("^[A-Za-z0-9]\\s*:\\s*");
    private static final int[] SLOTS = {
        POH_NEXUS_TELE_1, POH_NEXUS_TELE_2, POH_NEXUS_TELE_3, POH_NEXUS_TELE_4, POH_NEXUS_TELE_5,
        POH_NEXUS_TELE_6, POH_NEXUS_TELE_7, POH_NEXUS_TELE_8, POH_NEXUS_TELE_9, POH_NEXUS_TELE_10,
        POH_NEXUS_TELE_11, POH_NEXUS_TELE_12, POH_NEXUS_TELE_13, POH_NEXUS_TELE_14, POH_NEXUS_TELE_15,
        POH_NEXUS_TELE_16, POH_NEXUS_TELE_17, POH_NEXUS_TELE_18, POH_NEXUS_TELE_19, POH_NEXUS_TELE_20,
        POH_NEXUS_TELE_21, POH_NEXUS_TELE_22, POH_NEXUS_TELE_23, POH_NEXUS_TELE_24, POH_NEXUS_TELE_25,
        POH_NEXUS_TELE_26, POH_NEXUS_TELE_27, POH_NEXUS_TELE_28, POH_NEXUS_TELE_29, POH_NEXUS_TELE_30,
        POH_NEXUS_TELE_31, POH_NEXUS_TELE_32, POH_NEXUS_TELE_33, POH_NEXUS_TELE_34, POH_NEXUS_TELE_35,
        POH_NEXUS_TELE_36, POH_NEXUS_TELE_37, POH_NEXUS_TELE_38, POH_NEXUS_TELE_39, POH_NEXUS_TELE_40,
        POH_NEXUS_TELE_41, POH_NEXUS_TELE_42, POH_NEXUS_TELE_43, POH_NEXUS_TELE_44, POH_NEXUS_TELE_45};

    private static final int[] MENU_SLOTS = {
        POH_NEXUS_TELE_1_TEMP, POH_NEXUS_TELE_2_TEMP, POH_NEXUS_TELE_3_TEMP, POH_NEXUS_TELE_4_TEMP,
        POH_NEXUS_TELE_5_TEMP, POH_NEXUS_TELE_6_TEMP, POH_NEXUS_TELE_7_TEMP, POH_NEXUS_TELE_8_TEMP,
        POH_NEXUS_TELE_9_TEMP, POH_NEXUS_TELE_10_TEMP, POH_NEXUS_TELE_11_TEMP, POH_NEXUS_TELE_12_TEMP,
        POH_NEXUS_TELE_13_TEMP, POH_NEXUS_TELE_14_TEMP, POH_NEXUS_TELE_15_TEMP, POH_NEXUS_TELE_16_TEMP,
        POH_NEXUS_TELE_17_TEMP, POH_NEXUS_TELE_18_TEMP, POH_NEXUS_TELE_19_TEMP, POH_NEXUS_TELE_20_TEMP,
        POH_NEXUS_TELE_21_TEMP, POH_NEXUS_TELE_22_TEMP, POH_NEXUS_TELE_23_TEMP, POH_NEXUS_TELE_24_TEMP,
        POH_NEXUS_TELE_25_TEMP, POH_NEXUS_TELE_26_TEMP, POH_NEXUS_TELE_27_TEMP, POH_NEXUS_TELE_28_TEMP,
        POH_NEXUS_TELE_29_TEMP, POH_NEXUS_TELE_30_TEMP, POH_NEXUS_TELE_31_TEMP, POH_NEXUS_TELE_32_TEMP,
        POH_NEXUS_TELE_33_TEMP, POH_NEXUS_TELE_34_TEMP, POH_NEXUS_TELE_35_TEMP, POH_NEXUS_TELE_36_TEMP,
        POH_NEXUS_TELE_37_TEMP, POH_NEXUS_TELE_38_TEMP, POH_NEXUS_TELE_39_TEMP, POH_NEXUS_TELE_40_TEMP,
        POH_NEXUS_TELE_41_TEMP, POH_NEXUS_TELE_42_TEMP, POH_NEXUS_TELE_43_TEMP, POH_NEXUS_TELE_44_TEMP,
        POH_NEXUS_TELE_45_TEMP};

    static boolean menuOpen(Client client) {
        var menu = client.getWidget(InterfaceID.TelenexusTeleport.UNIVERSE);
        return menu != null && !menu.isHidden();
    }

    /** The game renders installed and bonus menu rows in separate lists (client script 2674). */
    static List<String> visibleEntries(Client client, int component) {
        Widget group = client.getWidget(component);
        if (group == null || group.isHidden()) return List.of();
        Widget[] rows = group.getDynamicChildren();
        if (rows == null) return List.of();
        List<String> names = new ArrayList<>();
        for (Widget row : rows) {
            if (row == null || row.isHidden()) continue;
            String text = row.getText();
            if (text == null) continue;
            String label = Text.removeTags(text).replace('\u00a0', ' ').trim();
            String name = MENU_SHORTCUT.matcher(label).replaceFirst("");
            if (!name.isEmpty()) names.add(name);
        }
        return List.copyOf(names);
    }

    /** A different open teleport menu is positive evidence of a guest house. Closed menus can retain stale values. */
    static boolean differentOpenMenu(Client client) {
        if (!menuOpen(client)) return false;
        for (int i = 0; i < SLOTS.length; i++)
            if (client.getVarbitValue(SLOTS[i]) != client.getVarbitValue(MENU_SLOTS[i])) return true;
        return false;
    }

    static List<String> destinations(Client client) {
        EnumComposition entries = client.getEnum(DESTINATION_STRUCTS);
        List<String> names = new ArrayList<>();
        for (int slot : SLOTS) {
            int key = client.getVarbitValue(slot);
            if (key == 0) continue;
            int id = entries == null ? -1 : entries.getIntValue(key);
            StructComposition entry = id > 0 ? client.getStructComposition(id) : null;
            String name = entry == null ? null : entry.getStringValue(DESTINATION_NAME);
            names.add(name == null || name.isEmpty() ? "Destination " + key : name);
        }
        return List.copyOf(names);
    }
}

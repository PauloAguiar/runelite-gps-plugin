package gps;

import java.util.Arrays;
import java.util.regex.Pattern;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.util.Text;

import static gps.transport.TransportType.TELEPORTATION_ITEM;

final class ScrollBookRows {
    private static final String PREFIX = "Master scroll book: ";
    private static final Pattern POSITIVE_COUNT = Pattern.compile("[1-9][0-9]*");

    static Widget target(Client client, TeleportMethod method) {
        if (method == null || method.getType() != TELEPORTATION_ITEM) return null;
        String label = method.getDisplayInfo();
        if (label == null || !label.startsWith(PREFIX)) return null;
        Widget book = client.getWidget(InterfaceID.Bookofscrolls.CONTENTS);
        if (book == null || book.isHidden()) return null;
        String name = label.substring(PREFIX.length()) + " scroll";
        for (Widget entry : book.getStaticChildren()) {
            if (entry.isHidden() || entry.getName() == null
                || !name.equalsIgnoreCase(Text.removeTags(entry.getName()).replace('\u00a0', ' '))) continue;
            String[] actions = entry.getActions();
            if (actions == null || !Arrays.asList(actions).contains("Activate")) continue;
            // The game paints a numeric count even for the selected default and an empty slot.
            for (Widget child : entry.getStaticChildren()) {
                String text = child.getText();
                if (!child.isHidden() && text != null && POSITIVE_COUNT.matcher(text).matches()) return entry;
            }
        }
        return null;
    }
}

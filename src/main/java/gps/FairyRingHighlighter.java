package gps;

import net.runelite.api.Client;
import net.runelite.api.ScriptID;
import net.runelite.api.gameval.InterfaceID.FairyringsLog;
import net.runelite.api.widgets.Widget;

/** Reveal the recommended ring once, leaving the player free to scroll afterwards. */
final class FairyRingHighlighter {
    private Widget revealedList;
    private String revealedCode;

    Widget find(Client client, String code) {
        Widget list = client.getWidget(FairyringsLog.CONTENTS);
        if (list == null || list.isHidden() || code == null) {
            revealedList = null;
            return null;
        }
        Widget favourites = client.getWidget(FairyringsLog.FAVES);
        if (favourites != null && !favourites.isHidden()) {
            Widget row = match(favourites.getStaticChildren(), code);
            if (row != null) return row;
        }
        Widget row = match(list.getDynamicChildren(), code);
        if (row != null && (list != revealedList || !code.equals(revealedCode))) {
            revealedList = list;
            revealedCode = code;
            if (!list.getBounds().contains(row.getBounds())) {
                int y = Math.max(0, Math.min(row.getRelativeY(), list.getScrollHeight() - list.getHeight()));
                list.setScrollY(y);
                list.revalidateScroll();
                client.runScript(ScriptID.UPDATE_SCROLLBAR, FairyringsLog.SCROLLBAR, FairyringsLog.CONTENTS, y);
            }
        }
        return row;
    }

    private static Widget match(Widget[] rows, String code) {
        if (rows != null)
            for (Widget row : rows)
                if (row != null && !row.isHidden() && code.equals(row.getText())) return row;
        return null;
    }
}

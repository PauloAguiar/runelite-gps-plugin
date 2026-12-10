package gps;

import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import java.util.function.Consumer;

/**
 * A clickable icon control, modelled on the tile-packs panel action labels: shows a base icon, swaps
 * to a hover icon while the cursor is over it, runs an action on left-click, and carries a tooltip.
 */
class IconActionLabel extends JLabel {
    // The at-rest icon, swappable so a container (e.g. a route row) can reveal the control on its
    // own hover; the direct-hover icon still wins while the cursor is over the control itself.
    private ImageIcon restIcon;
    private boolean hovered;

    IconActionLabel(ImageIcon icon, ImageIcon hoverIcon, String tooltip, Runnable onClick) {
        this(icon, hoverIcon, tooltip, label -> onClick.run());
    }

    /** A menu can anchor itself to the label that was clicked. */
    IconActionLabel(ImageIcon icon, ImageIcon hoverIcon, String tooltip, Consumer<IconActionLabel> onClick) {
        this(icon, hoverIcon, tooltip, onClick, false);
    }

    IconActionLabel(ImageIcon icon, ImageIcon hoverIcon, String tooltip, Consumer<IconActionLabel> onClick, boolean anyButton) {
        this.restIcon = icon;
        setIcon(icon);
        setToolTipText(tooltip);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (anyButton || SwingUtilities.isLeftMouseButton(e)) onClick.accept(IconActionLabel.this);
            }

            @Override public void mouseEntered(MouseEvent e) {
                hovered = true;
                setIcon(hoverIcon);
            }

            @Override public void mouseExited(MouseEvent e) {
                hovered = false;
                setIcon(restIcon);
            }
        });
    }

    /** Sets the at-rest icon; applied immediately unless the cursor is directly over this control. */
    void setRestIcon(ImageIcon icon) {
        restIcon = icon;
        if (!hovered) setIcon(icon);
    }
}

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
    private final ImageIcon restIcon, hoverIcon;
    private Component hoverArea = this;
    private final MouseAdapter hover = new MouseAdapter() {
        @Override public void mouseEntered(MouseEvent e) { setIcon(hoverIcon); }

        @Override public void mouseExited(MouseEvent e) {
            if (!isFocusOwner() && !hoverArea.contains(SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), hoverArea)))
                setIcon(restIcon);
        }
    };

    IconActionLabel(ImageIcon icon, ImageIcon hoverIcon, String tooltip, Runnable onClick) {
        this(icon, hoverIcon, tooltip, label -> onClick.run());
    }

    /** A menu can anchor itself to the label that was clicked. */
    IconActionLabel(ImageIcon icon, ImageIcon hoverIcon, String tooltip, Consumer<IconActionLabel> onClick) {
        this(icon, hoverIcon, tooltip, onClick, false);
    }

    IconActionLabel(ImageIcon icon, ImageIcon hoverIcon, String tooltip, Consumer<IconActionLabel> onClick, boolean anyButton) {
        this.restIcon = icon;
        this.hoverIcon = hoverIcon;
        setIcon(icon);
        setToolTipText(tooltip);
        setCursor(PanelWidgets.HAND);
        setFocusable(true);
        getAccessibleContext().setAccessibleName(tooltip);
        for (int key : new int[]{KeyEvent.VK_SPACE, KeyEvent.VK_ENTER})
            registerKeyboardAction(e -> onClick.accept(this), KeyStroke.getKeyStroke(key, 0), WHEN_FOCUSED);
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { setIcon(hoverIcon); }
            @Override public void focusLost(FocusEvent e) { setIcon(restIcon); }
        });
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (anyButton || SwingUtilities.isLeftMouseButton(e)) onClick.accept(IconActionLabel.this);
            }
        });
        addMouseListener(hover);
    }

    /** Use the same hover state across the whole method row, including nested controls. */
    void highlightWithin(Component area) {
        removeMouseListener(hover);
        hoverArea = area;
        PanelWidgets.listenToRow(area, hover, true);
    }
}

package mod;

import java.awt.AWTEvent;
import java.awt.Dialog;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowEvent;

/**
 * With the UI multiplier, dialogs designed with fixed pixel sizes (the print dialog asks for 900x700)
 * can become taller than the screen, hiding their buttons. Shrinks such dialogs to the usable screen
 * area when they open; their own layouts and scroll panes handle the rest.
 */
final class WindowFit {
    static void install() {
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof Dialog) fit((Window) event.getSource());
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    static void fit(Window window) {
        GraphicsConfiguration config = window.getGraphicsConfiguration();
        if (config == null) return;
        Rectangle usable = usableArea(config.getBounds(), Toolkit.getDefaultToolkit().getScreenInsets(config));
        Rectangle fitted = fitted(window.getBounds(), usable);
        if (!fitted.equals(window.getBounds())) {
            window.setBounds(fitted);
            window.validate();
        }
    }

    static Rectangle usableArea(Rectangle screen, Insets insets) {
        return new Rectangle(screen.x + insets.left, screen.y + insets.top,
            screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom);
    }

    /** Same bounds if they already fit; otherwise no larger than the usable area and moved inside it. */
    static Rectangle fitted(Rectangle bounds, Rectangle usable) {
        Rectangle result = new Rectangle(bounds);
        result.width = Math.min(result.width, usable.width);
        result.height = Math.min(result.height, usable.height);
        if (result.width != bounds.width) result.x = usable.x + (usable.width - result.width) / 2;
        if (result.height != bounds.height) result.y = usable.y + (usable.height - result.height) / 2;
        result.x = Math.max(usable.x, Math.min(result.x, usable.x + usable.width - result.width));
        result.y = Math.max(usable.y, Math.min(result.y, usable.y + usable.height - result.height));
        return result;
    }
}

package mod;

import java.awt.*;
import java.awt.event.*;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;
import java.util.List;
import javax.swing.*;

/**
 * Centres each newly opened map on its central idea once it can actually be seen.
 *
 * iMindMap centres a map with a single invokeLater when the editor is created (MindMapView$b):
 * at that point the file may still be loading, or the tab may be hidden with a zero-size
 * viewport. Opening many maps makes both likely, so maps appear scrolled into empty space.
 * Here every editor is checked until it is showing, loaded and stable; if the central idea is
 * then far from the middle of the window it is scrolled there with the native action. An editor
 * is only handled once, and never after the user has clicked, scrolled or typed in it.
 */
final class MapCentering {
    private static final String SCROLL_ACTION = "com.thinkbuzan.gaia.editor.actions.ScrollToPositionAction";
    private static final String EDITOR_ACTION = "com.thinkbuzan.gaia.editor.actions.AbstractEditorAction";
    /** Rectangle of the central idea seen on the previous check, until the editor is handled. */
    private final Map<Object, Rectangle> pending = new WeakHashMap<Object, Rectangle>();
    private final Map<Object, Boolean> done = new WeakHashMap<Object, Boolean>();
    private final Map<Object, Boolean> watched = new WeakHashMap<Object, Boolean>();
    private final Object services;
    private int logs;

    private MapCentering(Object services) { this.services = services; }

    static void start(Object services) {
        MapCentering centering = new MapCentering(services);
        watchUser();
        new javax.swing.Timer(300, e -> centering.check()).start();
    }

    private void check() {
        try {
            Object manager = Reflect.call(services, "getEditorManager");
            if (manager == null) return;
            List<?> editors = (List<?>) Reflect.call(manager, "getAllEditorComponents");
            for (Object editor : editors) if (!done.containsKey(editor)) {
                try { check(editor); }
                catch (Exception e) { done.put(editor, Boolean.TRUE); Agent.report(e); }
            }
        } catch (Exception e) { Agent.report(e); }
    }

    private void check(Object editor) throws Exception {
        JComponent graph = (JComponent) Reflect.call(editor, "getGraphComponent");
        if (graph == null || !(graph instanceof JScrollPane)) return;
        JScrollPane scroll = (JScrollPane) graph;
        watch(editor, scroll);
        scroll.putClientProperty(WATCHED, Boolean.TRUE);
        if (userMoved(scroll)) { done.put(editor, Boolean.TRUE); pending.remove(editor); return; }
        if (!scroll.isShowing()) return;
        Rectangle visible = scroll.getViewport().getViewRect();
        if (visible.width <= 0 || visible.height <= 0) return;
        Object idea = centralIdea(editor);
        Rectangle bounds = idea == null ? null : bounds(scroll, idea);
        if (bounds == null || bounds.isEmpty()) { pending.remove(editor); return; } // still loading
        // Wait for two equal readings so the opening layout and the native scroll have finished.
        Rectangle previous = pending.put(editor, bounds);
        if (!bounds.equals(previous)) return;
        done.put(editor, Boolean.TRUE);
        pending.remove(editor);
        if (!needsCentering(bounds, visible)) return;
        if (logs++ < 20 && Agent.log != null)
            Agent.log.println("Mappa decentrata all'apertura, ricentrata: " + Reflect.call(editor, "getEditorName"));
        scrollTo(editor, scroll, idea, bounds);
    }

    /** True if the idea's centre lies outside the middle half of the visible area. */
    static boolean needsCentering(Rectangle idea, Rectangle visible) {
        double x = idea.getCenterX(), y = idea.getCenterY();
        return Math.abs(x - visible.getCenterX()) > visible.width / 4.0
            || Math.abs(y - visible.getCenterY()) > visible.height / 4.0;
    }

    /** Viewport position that puts {@code target}'s centre in the middle, kept within the view. */
    static Point centredPosition(Rectangle target, Dimension viewport, Dimension view) {
        int x = (int) Math.round(target.getCenterX() - viewport.width / 2.0);
        int y = (int) Math.round(target.getCenterY() - viewport.height / 2.0);
        x = Math.max(0, Math.min(x, view.width - viewport.width));
        y = Math.max(0, Math.min(y, view.height - viewport.height));
        return new Point(x, y);
    }

    /** Same choice as iMindMap's own opening scroll: the first floating idea, text or image. */
    private static Object centralIdea(Object editor) throws Exception {
        for (String getter : new String[]{"getFloatingIdeas", "getFloatingTexts", "getFloatingImages"}) {
            List<?> cells = (List<?>) Reflect.call(editor, getter);
            if (cells != null && !cells.isEmpty()) return cells.get(0);
        }
        return null;
    }

    /** The idea's rectangle in the coordinates of the scrolled graph control. */
    private static Rectangle bounds(JScrollPane graph, Object cell) throws Exception {
        Object view = Reflect.call(Reflect.call(graph, "getGraph"), "getView");
        Object state = Reflect.call(view, "getState", new Class<?>[]{Object.class}, cell);
        if (state == null) return null;
        return (Rectangle) Reflect.call(state, "getRectangle");
    }

    private static void scrollTo(Object editor, JScrollPane scroll, Object idea, Rectangle bounds) {
        try {
            ClassLoader loader = editor.getClass().getClassLoader();
            Class<?> action = Class.forName(SCROLL_ACTION, true, loader);
            Constructor<?> create = action.getConstructor(Object.class);
            Method run = editor.getClass().getMethod("runAction", Class.forName(EDITOR_ACTION, true, loader));
            run.setAccessible(true);
            run.invoke(editor, create.newInstance(idea));
            return;
        } catch (Throwable e) {
            Agent.report(e);
        }
        JViewport viewport = scroll.getViewport();
        Component view = viewport.getView();
        if (view != null) viewport.setViewPosition(centredPosition(bounds, viewport.getExtentSize(), view.getSize()));
    }

    private static final String USER_MOVED = "immod.centering.userMoved";

    /** Re-checks as soon as a hidden tab appears. */
    private void watch(Object editor, JScrollPane scroll) {
        if (watched.put(editor, Boolean.TRUE) != null) return;
        scroll.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0 || !scroll.isShowing()) return;
            SwingUtilities.invokeLater(() -> {
                if (done.containsKey(editor)) return;
                try { check(editor); } catch (Exception error) { done.put(editor, Boolean.TRUE); Agent.report(error); }
            });
        });
    }

    /** True once the user clicked, scrolled or typed inside this map: it is then left where it is. */
    private static boolean userMoved(JScrollPane scroll) { return scroll.getClientProperty(USER_MOVED) != null; }

    /**
     * Marks the map under any click, wheel turn or key press. A global listener, because a wheel
     * listener added to the graph control itself would stop wheel scrolling from reaching the pane.
     */
    private static void watchUser() {
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            int id = event.getID();
            if (id != MouseEvent.MOUSE_PRESSED && id != MouseEvent.MOUSE_WHEEL && id != KeyEvent.KEY_PRESSED) return;
            if (!(event.getSource() instanceof Component)) return;
            for (Component c = (Component) event.getSource(); c != null; c = c.getParent())
                if (c instanceof JScrollPane && ((JScrollPane) c).getClientProperty(WATCHED) != null) {
                    ((JScrollPane) c).putClientProperty(USER_MOVED, Boolean.TRUE);
                    return;
                }
        }, AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_WHEEL_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
    }
    private static final String WATCHED = "immod.centering.watched";
}

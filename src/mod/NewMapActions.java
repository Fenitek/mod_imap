package mod;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.ContainerAdapter;
import java.awt.event.ContainerEvent;
import java.beans.PropertyChangeListener;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

/** Keeps the active view's create actions above the scrollable File content. */
final class NewMapActions {
    private static final String LABEL_BUTTON = "com.thinkbuzan.apollo.ui.core.win.component.LabelButton";

    private final JPanel tab;
    private final JScrollPane scroll;
    private final FlowLayout actionRow = new FlowLayout(FlowLayout.LEADING, 8, 5);
    private final GridLayout actionColumn = new GridLayout(0, 1, 0, 4);
    private final JPanel strip = new JPanel(actionRow);
    private final JButton start;
    private final JButton browse;
    private final JComponent mapBrowse;
    private final JComponent[] nativeStarts;
    private final PropertyChangeListener enabledChanged = event -> updateButtonStates();
    private JComponent activeStart;
    private boolean refreshPending;

    static void install(JPanel tab, JScrollPane scroll) throws Exception {
        NewMapActions actions = new NewMapActions(tab, scroll);
        Container parent = scroll.getParent();
        parent.remove(scroll);
        JPanel content = new JPanel(new BorderLayout());
        content.add(scroll, BorderLayout.CENTER);
        content.add(actions.strip, BorderLayout.NORTH);
        parent.add(content, BorderLayout.CENTER);
        actions.refresh();
    }

    private NewMapActions(JPanel tab, JScrollPane scroll) throws Exception {
        this.tab = tab;
        this.scroll = scroll;
        Component chooser = (Component) Reflect.field(tab, "_ideaChooser");
        Container chooserPanel = chooser.getParent();
        Container footer = (Container) ((BorderLayout) chooserPanel.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        JComponent first = null;
        JComponent second = null;
        for (Component component : footer.getComponents()) {
            if (!component.getClass().getName().equals(LABEL_BUTTON)) continue;
            if (first == null) first = (JComponent) component;
            else second = (JComponent) component;
        }
        if (first == null || second == null) throw new IllegalStateException("Comandi originali di Nuovo non trovati");
        mapBrowse = first;
        nativeStarts = new JComponent[]{second, control("_startFastCaptureButton"),
            control("_startBrainstormButton"), control("_startTimelineButton")};
        start = new JButton((String) Reflect.field(tab.getClass(), "START_LABEL_TEXT"));
        browse = new JButton((String) Reflect.field(tab.getClass(), "BROWSE_LABEL_TEXT"));
        strip.add(start);
        strip.add(browse);
        strip.setVisible(false);
        start.addActionListener(event -> click(activeStart));
        browse.addActionListener(event -> click(mapBrowse));
        mapBrowse.addPropertyChangeListener("enabled", enabledChanged);
        ComponentAdapter resizedOrShown = new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { scheduleRefresh(); }
            @Override public void componentShown(ComponentEvent event) { scheduleRefresh(); }
            @Override public void componentHidden(ComponentEvent event) { scheduleRefresh(); }
        };
        tab.addComponentListener(resizedOrShown);
        scroll.addComponentListener(resizedOrShown);
        tab.addContainerListener(new ContainerAdapter() {
            @Override public void componentAdded(ContainerEvent event) { scheduleRefresh(); }
            @Override public void componentRemoved(ContainerEvent event) { scheduleRefresh(); }
        });
    }

    private JComponent control(String field) throws Exception {
        return (JComponent) Reflect.field(tab, field);
    }

    private void scheduleRefresh() {
        if (refreshPending) return;
        refreshPending = true;
        SwingUtilities.invokeLater(() -> {
            refreshPending = false;
            refresh();
        });
    }

    private void refresh() {
        JComponent next = null;
        if (tab.isVisible()) {
            for (JComponent candidate : nativeStarts) {
                if (SwingUtilities.isDescendingFrom(candidate, tab)) {
                    next = candidate;
                    break;
                }
            }
        }
        if (next != activeStart) {
            if (activeStart != null) activeStart.removePropertyChangeListener("enabled", enabledChanged);
            activeStart = next;
            if (activeStart != null) activeStart.addPropertyChangeListener("enabled", enabledChanged);
        }
        Dimension full = tab.getPreferredSize();
        // Measure the container, whose height is independent of the strip itself.
        Container available = strip.getParent();
        boolean narrow = available.getWidth() < full.width || available.getHeight() < full.height;
        browse.setVisible(activeStart == nativeStarts[0]);
        int rowWidth = start.getPreferredSize().width + browse.getPreferredSize().width + 3 * actionRow.getHgap();
        boolean wrap = browse.isVisible() && available.getWidth() < rowWidth;
        if (wrap != (strip.getLayout() == actionColumn)) {
            strip.setLayout(wrap ? actionColumn : actionRow);
            strip.revalidate();
        }
        strip.setVisible(activeStart != null && narrow);
        updateButtonStates();
    }

    private void updateButtonStates() {
        start.setEnabled(activeStart != null && activeStart.isEnabled());
        browse.setEnabled(mapBrowse.isEnabled());
    }

    private void click(JComponent button) {
        if (button == null || !button.isEnabled() || !tab.isShowing() ||
            !SwingUtilities.isDescendingFrom(button, tab)) return;
        try { Reflect.call(button, "doClick"); }
        catch (Exception error) { Agent.report(error); }
    }
}

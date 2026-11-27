package mod;

import com.thinkbuzan.apollo.ui.core.win.component.LabelButton;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

public final class NarrowNewMapTest {
    private static final class NewTabFixture extends JPanel {
        private static final String START_LABEL_TEXT = "Inizia";
        private static final String BROWSE_LABEL_TEXT = "Sfoglia";
        private final JPanel _ideaChooser = new JPanel();
        private final LabelButton _startFastCaptureButton = new LabelButton("Inizia");
        private final LabelButton _startBrainstormButton = new LabelButton("Inizia");
        private final LabelButton _startTimelineButton = new LabelButton("Inizia");
        private final JPanel mapPanel = new JPanel(new BorderLayout());
        private final LabelButton mapStart = new LabelButton("Inizia");
        private final LabelButton browse = new LabelButton("Sfoglia");

        NewTabFixture(AtomicInteger mapClicks, AtomicInteger otherClicks, AtomicInteger browseClicks) {
            super(new BorderLayout());
            JPanel footer = new JPanel();
            footer.add(browse);
            footer.add(mapStart);
            mapPanel.add(_ideaChooser, BorderLayout.CENTER);
            mapPanel.add(footer, BorderLayout.SOUTH);
            add(mapPanel);
            setPreferredSize(new Dimension(1000, 770));
            mapStart.addActionListener(event -> mapClicks.incrementAndGet());
            _startBrainstormButton.addActionListener(event -> otherClicks.incrementAndGet());
            browse.addActionListener(event -> browseClicks.incrementAndGet());
        }

        @Override public boolean isShowing() { return isVisible(); }
    }

    public static void main(String[] args) throws Exception {
        AtomicInteger mapClicks = new AtomicInteger();
        AtomicInteger otherClicks = new AtomicInteger();
        AtomicInteger browseClicks = new AtomicInteger();
        NewTabFixture tab = new NewTabFixture(mapClicks, otherClicks, browseClicks);
        JPanel parent = new JPanel(new BorderLayout());
        JScrollPane scroll = new JScrollPane(tab);
        JPanel[] actionStrip = new JPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                parent.add(scroll);
                parent.setSize(520, 580);
                parent.doLayout();
                NewMapActions.install(tab, scroll);
                JPanel wrapper = (JPanel) parent.getComponent(0);
                actionStrip[0] = (JPanel) ((BorderLayout) wrapper.getLayout()).getLayoutComponent(BorderLayout.NORTH);
                CardRegressionTest.layout(parent);
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            JPanel strip = actionStrip[0];
            JButton start = (JButton) strip.getComponent(0);
            JButton browse = (JButton) strip.getComponent(1);
            check(strip.isVisible() && browse.isVisible() && strip.getY() == 0, "narrow window exposes both Mind Map actions");
            start.doClick();
            browse.doClick();
            check(mapClicks.get() == 1 && browseClicks.get() == 1, "actions invoke the original handlers exactly once");
            tab.mapStart.setEnabled(false);
            check(!start.isEnabled(), "disabled original action stays disabled");
            tab.remove(tab.mapPanel);
            tab.add(tab._startBrainstormButton);
            CardRegressionTest.layout(parent);
        });
        SwingUtilities.invokeAndWait(() -> {
            JPanel strip = actionStrip[0];
            JButton start = (JButton) strip.getComponent(0);
            check(start.isEnabled() && !strip.getComponent(1).isVisible(), "switching to Brainstorm updates the active actions");
            start.doClick();
            check(otherClicks.get() == 1 && mapClicks.get() == 1, "Start now uses Brainstorm's handler");
            parent.setSize(1240, 940);
            CardRegressionTest.layout(parent);
        });
        SwingUtilities.invokeAndWait(() -> {});
        SwingUtilities.invokeAndWait(() -> {
            check(!actionStrip[0].isVisible(), "wide and tall windows use the original action placement");
            parent.setSize(520, 580);
            CardRegressionTest.layout(parent);
            tab.setVisible(false);
        });
        SwingUtilities.invokeAndWait(() -> {});
        SwingUtilities.invokeAndWait(() -> check(!actionStrip[0].isVisible(), "actions stay hidden on other File cards"));
        System.exit(0);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("PASS " + message);
    }
}

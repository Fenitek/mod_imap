package mod;

import java.awt.*;
import java.awt.event.*;
import java.awt.print.*;
import java.io.*;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;

public final class Agent {
    static final String SERVICE = "com.thinkbuzan.apollo.ui.win.osgi.ServiceManager";
    static final String CLEAN = "com.thinkbuzan.gaia.actions.CondenseAction";
    static final String FIT = "com.thinkbuzan.gaia.actions.FitMapToScreenAction";
    static final String EXPORT = "mod.exportAll";
    static final String OPEN_MANY = "mod.openMany";
    static Instrumentation instrumentation;
    static Class<?> services;
    static JDialog exportDialog;
    static PrintWriter log;
    private static Path stallLog;
    private static Path instanceFile;
    static final Set<Integer> pressed = new HashSet<Integer>();

    public static void premain(String options, Instrumentation inst) {
        instrumentation = inst;
        try {
            Path base = Paths.get(Agent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
            stallLog = base.resolve("blocchi-ui.log");
            instanceFile = base.resolve(InstanceServer.FILE);
            log = new PrintWriter(Files.newBufferedWriter(base.resolve("mod.log")), true);
            log.println("Mod v7 caricata; Java " + System.getProperty("java.version") + "; scala UI=" + System.getProperty("imindmap.uiScale")
                + "; heap massimo=" + Runtime.getRuntime().maxMemory() / (1024 * 1024) + " MiB");
        } catch (Exception ignored) { }
        ContextLoaderFix.start();
        SwingUtilities.invokeLater(() -> {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(Agent::dispatch);
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventPostProcessor(Agent::postProcess);
            new javax.swing.Timer(1500, e -> tick()).start();
            WindowFit.install();
        });
    }
    static void tick() {
        try {
            if (services == null) for (Class<?> c : instrumentation.getAllLoadedClasses())
                if (c.getName().equals(SERVICE)) {
                    services = c;
                    if (log != null) log.println("Servizi iMindMap rilevati");
                    try { MapCentering.start(services); } catch (Exception e) { report(e); }
                    break;
                }
            if (services == null) return;
            if (instanceFile != null) {
                // The application is up: maps sent by a second launcher can now be opened here.
                Path file = instanceFile;
                instanceFile = null;
                try {
                    new InstanceServer(file, InstanceServer::openWithEntryPoint).start();
                    if (log != null) log.println("Apertura file da altri avvii attiva");
                } catch (Exception e) { report(e); }
            }
            ContextLoaderFix.repairFormat(instrumentation);
            for (Window w : Window.getWindows()) if (w instanceof JFrame && w.isDisplayable()) {
                try { DesktopFrame.install((JFrame) w); } catch (Exception e) { report(e); }
                scan(w);
            }
        } catch (Exception e) { report(e); }
    }
    static boolean dispatch(KeyEvent event) {
        int key = event.getKeyCode();
        if (event.getID() == KeyEvent.KEY_RELEASED) { pressed.remove(key); return false; }
        if (event.getID() != KeyEvent.KEY_PRESSED || services == null) return false;
        Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        // Dialog text fields and other applications retain their ordinary key handling.
        if (!(active instanceof JFrame) || !belongsToApp(active)) return false;
        int mods = event.getModifiersEx() & (InputEvent.ALT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK | InputEvent.META_DOWN_MASK);
        String command = commandFor(key, mods);
        if (command == null) return false;
        if (!pressed.add(key)) return true;
        SwingUtilities.invokeLater(() -> {
            // A modal dialog can swallow the key release, so forget the key once the command is done.
            try { if (command.equals(EXPORT)) showExport(active); else if (command.equals(OPEN_MANY)) showOpenMany(active); else runAction(command, active); }
            finally { pressed.remove(key); }
        });
        return true;
    }
    static int clipboardLogs;
    /**
     * Ctrl+C/X/V on branches are root-pane bindings of the main frame (win_shortcuts.xml), so they
     * only fire when the focused component lets them through. If nothing consumed the key, run the
     * same native action here; text fields and any working binding keep their own handling.
     */
    static boolean postProcess(KeyEvent event) {
        if (event.getID() != KeyEvent.KEY_PRESSED || services == null) return false;
        int mods = event.getModifiersEx() & (InputEvent.ALT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK | InputEvent.META_DOWN_MASK);
        if (mods != InputEvent.CTRL_DOWN_MASK) return false;
        String id = event.getKeyCode() == KeyEvent.VK_C ? "com.thinkbuzan.gaia.actions.CopyAction"
            : event.getKeyCode() == KeyEvent.VK_X ? "com.thinkbuzan.gaia.actions.CutAction"
            : event.getKeyCode() == KeyEvent.VK_V ? "com.thinkbuzan.gaia.actions.PasteAction" : null;
        if (id == null) return false;
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        if (log != null && clipboardLogs++ < 30)
            log.println("Ctrl+" + KeyEvent.getKeyText(event.getKeyCode()) + (event.isConsumed() ? " gestito da iMindMap" : " non gestito")
                + "; focus: " + (focus == null ? "nessuno" : focus.getClass().getName()));
        if (event.isConsumed() || focus instanceof javax.swing.text.JTextComponent) return false;
        if (!(active instanceof JFrame) || !belongsToApp(active)) return false;
        try {
            Object manager = Reflect.call(services, "getActionManager");
            if (manager == null || !Boolean.TRUE.equals(Reflect.call(manager, "isActionRegistered", new Class<?>[]{String.class}, id))) return false;
            Reflect.call(manager, "runAction", new Class<?>[]{String.class, Object[].class}, id, new Object[0]);
            event.consume();
            return true;
        } catch (Exception e) { report(e); return false; }
    }
    static String commandFor(int key, int mods) {
        if (key == KeyEvent.VK_F8 && mods == 0) return CLEAN;
        if (key == KeyEvent.VK_ENTER && mods == InputEvent.ALT_DOWN_MASK) return FIT;
        if (key == KeyEvent.VK_P && mods == (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK)) return EXPORT;
        if (key == KeyEvent.VK_O && (mods == InputEvent.CTRL_DOWN_MASK || mods == (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK))) return OPEN_MANY;
        return null;
    }
    static boolean belongsToApp(Component c) {
        if (c.getClass().getName().startsWith("com.thinkbuzan.")) return true;
        if (c instanceof Container) for (Component child : ((Container)c).getComponents()) if (belongsToApp(child)) return true;
        return false;
    }
    static void runAction(String id, Window owner) {
        try {
            Object manager = Reflect.call(services, "getActionManager");
            if (manager == null || !Boolean.TRUE.equals(Reflect.call(manager, "isActionRegistered", new Class<?>[]{String.class}, id)))
                throw new IllegalStateException("Comando non disponibile in questa vista");
            Reflect.call(manager, "runAction", new Class<?>[]{String.class, Object[].class}, id, new Object[0]);
        } catch (Exception e) { error(owner, e); }
    }
    static void scan(Component c) throws Exception {
        if (c instanceof JComponent && c.getClass().getName().equals("com.thinkbuzan.apollo.ui.win.frame.ui.tabs.file.FileMenu")) {
            JComponent menu = (JComponent)c;
            if (menu.getClientProperty("immod") == null) {
                menu.putClientProperty("immod", "patching");
                patchMenu(menu);
                menu.putClientProperty("immod", Boolean.TRUE);
                if (log != null) log.println("Menu PDF e scorrimento esterno applicati; schede native conservate");
                if (stallLog != null) {
                    new UiStallMonitor(stallLog, 4000, 1000).start();
                    stallLog = null;
                }
            }
        }
        if (c instanceof JComponent && c.getClass().getName().equals(OPEN_ITEM) && ((JComponent)c).getClientProperty("immod") == null) {
            ((JComponent)c).putClientProperty("immod", Boolean.TRUE);
            patchOpenItem((JComponent)c);
        }
        if (c instanceof Container) for (Component child : ((Container)c).getComponents()) scan(child);
    }
    static final String OPEN_ITEM = "com.thinkbuzan.apollo.ui.win.frame.ui.tabs.file.opentab.OpenMenuItem";
    /** Open > Computer runs ImportAction, which picks a single file; route it to the multi-file dialog. */
    @SuppressWarnings("unchecked")
    static void patchOpenItem(JComponent item) {
        try {
            List<ActionListener> listeners = (List<ActionListener>) Reflect.field(item, "_actionListeners");
            for (int i = 0; i < listeners.size(); i++) {
                // OpenTab$3 is the "Computer" entry: ActionManager.runAction("...ImportAction")
                if (!listeners.get(i).getClass().getName().endsWith("opentab.OpenTab$3")) continue;
                listeners.set(i, e -> showOpenMany(SwingUtilities.getWindowAncestor(item)));
                if (log != null) log.println("Apri > Computer: selezione multipla attiva");
            }
        } catch (Exception e) { report(e); }
    }
    static void patchMenu(JComponent menu) throws Exception {
        JPanel sidebar = (JPanel) Reflect.field(menu, "_menuPanel");
        Component originalExport = (Component) Reflect.call(sidebar, "getExportMenuItem");
        JComponent export = menuItem(originalExport, "Esporta tutto PDF...",
            "Tutte le schede aperte, una mappa per pagina (Ctrl+Maiusc+P)", "Esporta tutte le mappe in PDF",
            e -> showExport(SwingUtilities.getWindowAncestor(menu)));
        // Multi-open lives in the native Apri > Computer entry (see patchOpenItem), so no extra sidebar item.
        int index = sidebar.getComponentZOrder(originalExport);
        sidebar.add(export, index < 0 ? 1 : index + 1);
        // Keep every command reachable when the application window is shorter than the sidebar.
        JPanel sideContent = new JPanel(new BorderLayout());
        sideContent.add(sidebar);
        Dimension sideSize = sidebar.getPreferredSize();
        sideContent.setPreferredSize(new Dimension(sideSize.width, sideSize.height));
        menu.remove(sidebar);
        JScrollPane sideScroll = scroll(sideContent);
        int sidebarWidth = sideSize.width + sideScroll.getVerticalScrollBar().getPreferredSize().width;
        Runnable sizeSidebar = () -> {
            int width = menu.getWidth() > 0 ? Math.min(sidebarWidth, menu.getWidth() / 2) : sidebarWidth;
            if (width != sideScroll.getPreferredSize().width) {
                sideScroll.setPreferredSize(new Dimension(width, sideSize.height));
                menu.revalidate();
            }
        };
        sizeSidebar.run();
        menu.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { sizeSidebar.run(); }
        });
        menu.add(sideScroll, BorderLayout.WEST);

        JPanel cards = (JPanel) Reflect.field(menu, "_cardPanel");
        JScrollPane cardScroll = addCardScroll(menu,cards);
        try {
            JPanel newTab = (JPanel) Reflect.field(menu, "_newTab");
            NewMapActions.install(newTab, cardScroll);
        } catch (Exception e) {
            report(e);
        }
        // Tab navigation follows offscreen controls instead of leaving keyboard focus hidden.
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("focusOwner", e -> {
            if (e.getNewValue() instanceof JComponent) {
                JComponent focused = (JComponent)e.getNewValue();
                if (SwingUtilities.isDescendingFrom(focused, cards)) focused.scrollRectToVisible(new Rectangle(0,0,focused.getWidth(),focused.getHeight()));
            }
        });
        menu.revalidate();
    }
    static JComponent menuItem(Component original, String label, String tip, String accessible, ActionListener action) throws Exception {
        JComponent item = (JComponent) original.getClass().getConstructor(String.class).newInstance(label);
        item.setToolTipText(tip);
        item.setFocusable(true);
        item.getAccessibleContext().setAccessibleName(accessible);
        Reflect.call(item,"addActionListener",new Class<?>[]{ActionListener.class},action);
        item.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,0),"run");
        item.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE,0),"run");
        item.getActionMap().put("run",new AbstractAction(){public void actionPerformed(ActionEvent e){action.actionPerformed(e);}});
        item.addFocusListener(new FocusAdapter(){
            public void focusGained(FocusEvent e){selected(true);}
            public void focusLost(FocusEvent e){selected(false);}
            private void selected(boolean value){try{Reflect.call(item,"setSelected",new Class<?>[]{boolean.class},value);}catch(Exception ex){report(ex);}}
        });
        return item;
    }
    static File lastOpenDir, lastPdfDir;
    static FileDialog fileDialog(Window owner, String title, int mode) {
        return owner instanceof Dialog ? new FileDialog((Dialog) owner, title, mode)
            : new FileDialog(owner instanceof Frame ? (Frame) owner : null, title, mode);
    }
    /** Lets the user pick several maps at once and opens each through the native open action. */
    static void showOpenMany(Window owner) {
        try {
            // Native Windows dialog: Windows owns its look, size and DPI (JFileChooser looked dated and opened tiny).
            FileDialog chooser = fileDialog(owner, "Apri più mappe", FileDialog.LOAD);
            chooser.setMultipleMode(true);
            if (lastOpenDir != null) chooser.setDirectory(lastOpenDir.getAbsolutePath());
            chooser.setFile("*.imx;*.imm;*.mm;*.xmind;*.mmap;*.opml"); // on Windows this pattern becomes the file filter
            chooser.setFilenameFilter((dir, name) -> name.toLowerCase(Locale.ROOT).matches(".*\\.(imx|imm|mm|xmind|mmap|opml)"));
            chooser.setVisible(true);
            File[] files = chooser.getFiles();
            chooser.dispose();
            if (files == null || files.length == 0) return;
            lastOpenDir = files[0].getParentFile();
            Object manager = Reflect.call(services, "getActionManager");
            // OpenFileAction launches a second iMindMap process; this action imports inside the running one.
            String id = "com.thinkbuzan.gaia.actions.ImportFileFromPathAction";
            if (manager == null || !Boolean.TRUE.equals(Reflect.call(manager, "isActionRegistered", new Class<?>[]{String.class}, id)))
                throw new IllegalStateException("Comando Apri non disponibile");
            if (log != null) log.println("Apri più file: " + files.length + " selezionati");
            // Called directly on the EDT, the import builds the editor inside this click handler and
            // Java 8's EventQueue.getCurrentEvent() throws an NPE from the sketch JComboBox. Like the
            // native open path, call it off the EDT: EDTUtilities.runOnEDT then posts the editor
            // creation as its own event.
            // The import manager is a singleton that keeps the running import in its own fields and
            // loads the file in a background SwingWorker; its completion step then works on the
            // "current editor". Overlapping imports therefore break each other ("Importazione fallita"),
            // so each file must finish completely before the next one starts.
            List<?> pending = pendingImports(manager, id);
            Thread worker = new Thread(() -> {
                StringBuilder failed = new StringBuilder();
                for (File file : files) {
                    try {
                        AtomicBoolean completed = new AtomicBoolean();
                        Object listener = importListener(completed);
                        Object[] args = listener == null ? new Object[]{file.getAbsolutePath()} : new Object[]{file.getAbsolutePath(), listener};
                        Reflect.call(manager, "runAction", new Class<?>[]{String.class, Object[].class}, id, args);
                        SwingUtilities.invokeAndWait(() -> {}); // the editor has been built and the load started
                        if (!awaitImport(completed, pending, listener != null))
                            failed.append("\n").append(file.getName()).append(": importazione fallita");
                    } catch (Throwable e) {
                        Throwable cause = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null ? e.getCause() : e;
                        report(cause);
                        failed.append("\n").append(file.getName()).append(": ").append(cause.getMessage() == null ? cause.toString() : cause.getMessage());
                    }
                }
                if (log != null) log.println("Apri più file: completato" + (failed.length() > 0 ? "; non aperti:" + failed : ""));
                if (failed.length() > 0) SwingUtilities.invokeLater(() ->
                    JOptionPane.showMessageDialog(owner, "Alcuni file non sono stati aperti:" + failed, "iMindMap Mod", JOptionPane.ERROR_MESSAGE));
            }, "iMindMap Mod - Apri più file");
            worker.setDaemon(true);
            worker.start();
        } catch (Exception e) { error(owner, e); }
    }
    /** The import manager's list of files still loading (field g of importmanager.b), or null if not found. */
    static List<?> pendingImports(Object actionManager, String id) {
        try {
            for (Class<?> c = actionManager.getClass(); c != null; c = c.getSuperclass())
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (!Map.class.isAssignableFrom(f.getType())) continue;
                    f.setAccessible(true);
                    Object action = ((Map<?, ?>) f.get(actionManager)).get(id);
                    if (action == null) continue;
                    Object importManager = Reflect.field(action, "a");
                    Object list = Reflect.field(importManager, "g");
                    if (list instanceof List) return (List<?>) list;
                }
        } catch (Exception e) { report(e); }
        if (log != null) log.println("Apri più file: elenco importazioni non trovato, uso solo l'attesa del completamento");
        return null;
    }
    /** A proxy for the host's IImportListener that records importCompleted. */
    static Object importListener(AtomicBoolean completed) {
        for (Class<?> c : instrumentation.getAllLoadedClasses()) {
            if (!c.getName().equals("com.thinkbuzan.gaia.importmanager.IImportListener")) continue;
            return java.lang.reflect.Proxy.newProxyInstance(c.getClassLoader(), new Class<?>[]{c}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "importCompleted": completed.set(true); return null;
                    case "equals": return proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "iMindMap Mod import listener";
                    default: return null;
                }
            });
        }
        return null;
    }
    /** Waits until the current import has finished; true if it completed successfully. */
    static boolean awaitImport(AtomicBoolean completed, List<?> pending, boolean hasListener) throws Exception {
        if (pending == null && !hasListener) return true; // nothing to wait on: behave as before
        long end = System.currentTimeMillis() + (pending == null ? 120_000 : 300_000);
        while (System.currentTimeMillis() < end) {
            if (completed.get()) return true;
            if (pending != null) {
                // Read on the EDT, where the list is changed; the completion step runs in the same EDT event.
                boolean[] idle = {false};
                SwingUtilities.invokeAndWait(() -> idle[0] = pending.isEmpty());
                if (idle[0]) return completed.get() || !hasListener;
            }
            Thread.sleep(150);
        }
        throw new IllegalStateException("tempo scaduto durante l'apertura");
    }
    static JScrollPane addCardScroll(JComponent menu,JPanel cards) {
        // Never reparent an individual card: CardLayout owns each native panel's
        // visible flag and componentShown events (which initialize NewTab).
        menu.remove(cards);
        JScrollPane pane=scroll(new ScrollContent(cards));
        menu.add(pane,BorderLayout.CENTER);
        return pane;
    }
    static JScrollPane scroll(Component content) {
        JScrollPane pane = new JScrollPane(content);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getVerticalScrollBar().setUnitIncrement(24);
        pane.getHorizontalScrollBar().setUnitIncrement(24);
        pane.setMinimumSize(new Dimension(0, 0));
        return pane;
    }
    static final class ScrollContent extends JPanel implements Scrollable {
        ScrollContent(Component child) { super(new BorderLayout()); add(child); }
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(Math.max(1100, d.width), Math.max(780, d.height));
        }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 24; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(24, (o == SwingConstants.VERTICAL ? r.height : r.width) - 24); }
        public boolean getScrollableTracksViewportWidth() { return getParent() != null && getParent().getWidth() >= getPreferredSize().width; }
        public boolean getScrollableTracksViewportHeight() { return getParent() != null && getParent().getHeight() >= getPreferredSize().height; }
    }
    static Class<?> appClass(String name) throws Exception {
        for (Class<?> c : instrumentation.getAllLoadedClasses()) if (c.getName().equals(name)) return c;
        if (name.startsWith("com.thinkbuzan.gaia.editor.")) return bundleClass("com.thinkbuzan.gaia.editor",name);
        return Class.forName(name, true, services.getClassLoader());
    }
    static Class<?> bundleClass(String symbolicName, String className) throws Exception {
        Class<?> framework = Class.forName("org.osgi.framework.FrameworkUtil",true,services.getClassLoader());
        Object bundle = Reflect.call(framework, "getBundle", new Class<?>[]{Class.class}, services);
        Object context = Reflect.call(bundle, "getBundleContext");
        Object[] bundles = (Object[]) Reflect.call(context, "getBundles");
        for (Object b : bundles) if (symbolicName.equals(Reflect.call(b, "getSymbolicName")))
            return (Class<?>) Reflect.call(b, "loadClass", new Class<?>[]{String.class}, className);
        throw new ClassNotFoundException("Modulo iMindMap non disponibile: " + symbolicName);
    }
    static ClassLoader pdfLoader() throws Exception {
        return bundleClass("com.thinkbuzan.gaia.export.image","org.freehep.graphicsio.pdf.PDFGraphics2D").getClassLoader();
    }
    static PdfExport.Page nativePage(Object view, PageFormat format) throws Exception {
        Class<?> editor = appClass("com.thinkbuzan.gaia.editor.IEditorComponent");
        // MindMapPrintable owns native paint, font/image rendering and any licence watermark.
        Class<?> printableType = bundleClass("com.thinkbuzan.gaia.printing.service","com.thinkbuzan.gaia.printing.service.MindMapPrintable");
        ClassLoader loader = printableType.getClassLoader();
        // The stock printable subscribes to model updates for its live print-preview dialog.
        // This one-shot renderer delegates to the same editor without retaining that listener.
        Object printView = java.lang.reflect.Proxy.newProxyInstance(editor.getClassLoader(), new Class<?>[]{editor}, (proxy, method, args) -> {
            if (method.getName().equals("addModelListener") || method.getName().equals("removeModelListener")) return null;
            try { return method.invoke(view,args); }
            catch (java.lang.reflect.InvocationTargetException ex) { throw ex.getCause(); }
        });
        final Object printable = printableType.getConstructor(editor).newInstance(printView);
        Class<?> scaleType = Class.forName("com.thinkbuzan.gaia.printing.service.model.ScaleMode$ScaleType",true,loader);
        Class<?> scale = Class.forName("com.thinkbuzan.gaia.printing.service.model.ScaleMode",true,loader);
        Object mode = scale.getConstructor(scaleType,int.class,int.class).newInstance(scaleType.getField("SCALE_TO_PAGES").get(null),1,1);
        Reflect.call(printable,"setScaleMode",new Class<?>[]{scale},mode);
        Reflect.call(printable,"setPageFormat",new Class<?>[]{PageFormat.class},format);
        Reflect.call(printable,"setBackgroundPainted",new Class<?>[]{boolean.class},true);
        final String title = String.valueOf(Reflect.call(view,"getEditorName"));
        return new PdfExport.Page() {
            public String title() { return title; }
            public void paint(Graphics2D g, PageFormat pageFormat) throws Exception {
                int result = ((Printable)printable).print(g,pageFormat,0);
                if (result != Printable.PAGE_EXISTS) throw new IOException("Nessuna pagina stampabile: " + title);
            }
        };
    }
    static final class Row {
        final Object view; final String name; final boolean supported; boolean selected;
        Row(Object v, String n, boolean s) { view=v; name=n; supported=s; selected=s; }
    }
    static final class Maps extends AbstractTableModel {
        final List<Row> rows;
        Maps(List<Row> r) { rows=r; }
        public int getRowCount() { return rows.size(); }
        public int getColumnCount() { return 3; }
        public String getColumnName(int c) { return new String[]{"Includi", "Pagina", "Mappa aperta"}[c]; }
        public Class<?> getColumnClass(int c) { return c==0 ? Boolean.class : c==1 ? Integer.class : String.class; }
        public Object getValueAt(int r,int c) {
            Row row=rows.get(r);
            if(c==0) return row.selected;
            if(c==2) return row.name + (row.supported ? "" : " (vista non stampabile come mappa)");
            if(!row.selected) return null;
            int page=0; for(int i=0;i<=r;i++) if(rows.get(i).selected) page++;
            return page;
        }
        public boolean isCellEditable(int r,int c) { return c==0 && rows.get(r).supported; }
        public void setValueAt(Object v,int r,int c) { rows.get(r).selected=Boolean.TRUE.equals(v); fireTableDataChanged(); }
        void move(int from,int to) { if(from<0 || to<0 || to>=rows.size()) return; Collections.swap(rows,from,to); fireTableDataChanged(); }
    }
    static void showExport(Window owner) {
        if(exportDialog!=null) { exportDialog.toFront(); return; }
        try {
            Object manager=Reflect.call(services,"getEditorManager");
            List<?> views=(List<?>)Reflect.call(manager,"getAllEditorViews");
            List<Row> rows=new ArrayList<Row>();
            Class<?> editor=appClass("com.thinkbuzan.gaia.editor.IEditorComponent");
            for(Object view:views) if(!Boolean.TRUE.equals(Reflect.call(view,"isClosed")))
                rows.add(new Row(view,String.valueOf(Reflect.call(view,"getEditorName")),editor.isInstance(view)));
            if(rows.isEmpty()) { JOptionPane.showMessageDialog(owner,"Apri le mappe da esportare, poi usa Esporta tutto in PDF."); return; }
            final JDialog dialog=new JDialog(owner,"Esporta tutto in PDF",Dialog.ModalityType.APPLICATION_MODAL);
            exportDialog=dialog;
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            Maps model=new Maps(rows);
            JTable table=new JTable(model);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setRowHeight(Math.max(28,table.getRowHeight()));
            table.getColumnModel().getColumn(0).setMaxWidth(70);
            table.getColumnModel().getColumn(1).setMaxWidth(65);
            table.getAccessibleContext().setAccessibleName("Mappe nell'ordine delle pagine PDF");
            JPanel body=new JPanel(new BorderLayout(10,10));
            body.setBorder(BorderFactory.createEmptyBorder(16,16,16,16));
            body.add(new JLabel("Una mappa per pagina. Cambia l'ordine con Su e Giu."),BorderLayout.NORTH);
            body.add(new JScrollPane(table));
            JPanel order=new JPanel(new GridLayout(0,1,0,8));
            JButton up=new JButton("Su"),down=new JButton("Giu");
            order.add(up); order.add(down);
            JPanel orderWrap=new JPanel(new BorderLayout()); orderWrap.add(order,BorderLayout.NORTH);
            body.add(orderWrap,BorderLayout.EAST);
            up.addActionListener(e -> move(table,model,-1)); down.addActionListener(e -> move(table,model,1));
            JPanel settings=new JPanel(new GridBagLayout());
            JComboBox<String> paper=new JComboBox<String>(new String[]{"A4","A3","A5","Letter","Legal"});
            JComboBox<String> orientation=new JComboBox<String>(new String[]{"Orizzontale","Verticale"});
            JSpinner margin=new JSpinner(new SpinnerNumberModel(10,0,50,1));
            addSetting(settings,0,"Formato",paper); addSetting(settings,1,"Orientamento",orientation); addSetting(settings,2,"Margini (mm)",margin);
            JLabel status=new JLabel(" ");
            status.getAccessibleContext().setAccessibleName("Stato esportazione");
            JButton save=new JButton("Esporta PDF..."),cancel=new JButton("Chiudi");
            JPanel actions=new JPanel(new FlowLayout(FlowLayout.RIGHT)); actions.add(cancel); actions.add(save);
            JPanel footer=new JPanel(new BorderLayout(8,8)); footer.add(settings,BorderLayout.NORTH); footer.add(status); footer.add(actions,BorderLayout.SOUTH);
            body.add(footer,BorderLayout.SOUTH); dialog.setContentPane(body);
            AtomicBoolean cancelled=new AtomicBoolean(); AtomicBoolean busy=new AtomicBoolean();
            dialog.addWindowListener(new WindowAdapter(){ public void windowClosed(WindowEvent e){cancelled.set(true);exportDialog=null;} });
            cancel.addActionListener(e -> { if(busy.get()){cancelled.set(true);status.setText("Annullamento in corso...");} else dialog.dispose(); });
            dialog.getRootPane().registerKeyboardAction(e -> cancel.doClick(),KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE,0),JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.getRootPane().setDefaultButton(save);
            save.addActionListener(e -> {
                if(busy.get()) return;
                try {
                    if(table.isEditing()) table.getCellEditor().stopCellEditing();
                    margin.commitEdit();
                    double[][] sizes={{210,297},{297,420},{148,210},{215.9,279.4},{215.9,355.6}};
                    double[] mm=sizes[paper.getSelectedIndex()];
                    PageFormat format=PdfExport.format(mm[0],mm[1],orientation.getSelectedIndex()==0,((Number)margin.getValue()).doubleValue());
                    List<PdfExport.Page> pages=new ArrayList<PdfExport.Page>();
                    for(Row row:rows) if(row.selected) {
                        if(Boolean.TRUE.equals(Reflect.call(row.view,"isClosed"))) throw new IOException("La mappa " + row.name + " e stata chiusa. Riapri questa finestra.");
                        pages.add(nativePage(row.view,format));
                    }
                    if(pages.isEmpty()) { status.setText("Seleziona almeno una mappa nella colonna Includi.");table.requestFocusInWindow();return; }
                    FileDialog chooser=fileDialog(dialog,"Salva tutte le mappe in un PDF",FileDialog.SAVE);
                    if(lastPdfDir!=null)chooser.setDirectory(lastPdfDir.getAbsolutePath());
                    chooser.setFile("Mappe.pdf");
                    chooser.setVisible(true);
                    File[] picked=chooser.getFiles();
                    chooser.dispose();
                    if(picked==null||picked.length==0)return;
                    lastPdfDir=picked[0].getParentFile();
                    Path chosen=picked[0].toPath();
                    if(!chosen.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))chosen=chosen.resolveSibling(chosen.getFileName()+".pdf");
                    final Path destination=chosen;
                    final boolean replace=Files.exists(destination);
                    if(replace && JOptionPane.showConfirmDialog(dialog,"Sostituire il PDF esistente?\n"+destination.getFileName(),"Sostituisci PDF",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
                    ClassLoader loader=pdfLoader();
                    busy.set(true);cancelled.set(false);
                    save.setEnabled(false);table.setEnabled(false);up.setEnabled(false);down.setEnabled(false);
                    paper.setEnabled(false);orientation.setEnabled(false);margin.setEnabled(false);cancel.setText("Annulla");
                    status.setText("Esportazione: 0 / "+pages.size());
                    new SwingWorker<Void,Void>() {
                        protected Void doInBackground() throws Exception {
                            PdfExport.write(loader,destination,replace,format,pages,new PdfExport.Progress(){
                                public boolean cancelled(){return cancelled.get();}
                                public void page(int done,int total){SwingUtilities.invokeLater(() -> status.setText("Esportazione: "+done+" / "+total));}
                            }); return null;
                        }
                        protected void done(){
                            try {get();status.setText("PDF salvato: "+destination);status.setToolTipText(destination.toString());}
                            catch(Exception ex){Throwable cause=ex.getCause();if(cause instanceof CancellationException)status.setText("Esportazione annullata. Nessun PDF modificato.");else {status.setText("Esportazione non riuscita. Puoi riprovare.");error(dialog,cause==null?ex:cause);}}
                            busy.set(false);save.setEnabled(true);table.setEnabled(true);up.setEnabled(true);down.setEnabled(true);
                            paper.setEnabled(true);orientation.setEnabled(true);margin.setEnabled(true);cancel.setText("Chiudi");
                        }
                    }.execute();
                } catch(Exception ex){error(dialog,ex);}
            });
            Rectangle screen=owner.getGraphicsConfiguration().getBounds();
            dialog.setSize(Math.min(760,screen.width-60),Math.min(540,screen.height-80));
            dialog.setMinimumSize(new Dimension(Math.min(460,screen.width-60),Math.min(380,screen.height-80)));
            dialog.setLocationRelativeTo(owner);dialog.setVisible(true);
        } catch(Exception e){exportDialog=null;error(owner,e);}
    }
    static void move(JTable table,Maps model,int delta){
        int from=table.getSelectedRow(),to=from+delta;
        if(from<0||to<0||to>=model.rows.size())return;
        if(table.isEditing())table.getCellEditor().stopCellEditing();
        model.move(from,to);table.setRowSelectionInterval(to,to);table.scrollRectToVisible(table.getCellRect(to,0,true));
    }
    static void addSetting(JPanel panel,int row,String label,JComponent field){
        GridBagConstraints c=new GridBagConstraints();c.gridy=row;c.anchor=GridBagConstraints.WEST;c.insets=new Insets(3,0,3,12);
        JLabel text=new JLabel(label);text.setLabelFor(field);panel.add(text,c);
        c.gridx=1;c.weightx=1;c.fill=GridBagConstraints.HORIZONTAL;panel.add(field,c);
    }
    static void report(Throwable e){if(log!=null)e.printStackTrace(log);}
    static void error(Component owner,Throwable e){report(e);JOptionPane.showMessageDialog(owner,e.getMessage()==null?e.toString():e.getMessage(),"iMindMap Mod",JOptionPane.ERROR_MESSAGE);}
}

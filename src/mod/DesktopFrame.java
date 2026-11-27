package mod;

import java.awt.Component;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.MouseMotionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Lets the Windows frame own move, resize and maximize for the main window. */
final class DesktopFrame implements Opcodes {
    static final String CLASS_NAME = "com/thinkbuzan/apollo/ui/win/frame/ui/MindMapFrame";
    private static final String DOT_NAME = CLASS_NAME.replace('/', '.');

    static boolean rewrite(ClassNode type) {
        MethodNode constructor = find(type, "<init>", "()V");
        MethodNode maximize = find(type, "maximise", "()V");
        MethodNode restore = find(type, "minimise", "()V");
        MethodNode isMaximized = find(type, "isMaximised", "()Z");
        if (constructor == null || maximize == null || restore == null || isMaximized == null) return false;

        MethodInsnNode undecorated = call(constructor, "setUndecorated", "(Z)V");
        MethodInsnNode stateListener = call(constructor, "addWindowStateListener", "(Ljava/awt/event/WindowStateListener;)V");
        MethodInsnNode docker = call(constructor, "addKeyEventDispatcher", "(Ljava/awt/KeyEventDispatcher;)V");
        MethodInsnNode normalBounds = call(constructor, "setMinimiseBounds", "(Ljava/awt/Rectangle;)V");
        MethodInsnNode mouseListener = call(constructor, "addMouseListener", "(Ljava/awt/event/MouseListener;)V");
        MethodInsnNode motionListener = call(constructor, "addMouseMotionListener", "(Ljava/awt/event/MouseMotionListener;)V");
        if (undecorated == null || stateListener == null || docker == null || normalBounds == null ||
            mouseListener == null || motionListener == null) return false;

        InsnList decorate = new InsnList();
        decorate.add(new InsnNode(POP));
        decorate.add(new InsnNode(ICONST_0));
        constructor.instructions.insertBefore(undecorated, decorate);
        constructor.instructions.set(stateListener, new InsnNode(POP2));
        constructor.instructions.set(docker, new InsnNode(POP2));
        constructor.instructions.set(mouseListener, new InsnNode(POP2));
        constructor.instructions.set(motionListener, new InsnNode(POP2));

        // Seed Windows' restore bounds from the application's saved normal bounds.
        InsnList seedBounds = new InsnList();
        seedBounds.add(new VarInsnNode(ALOAD, 0));
        seedBounds.add(new VarInsnNode(ALOAD, 0));
        seedBounds.add(invoke("getMinimiseBounds", "()Ljava/awt/Rectangle;"));
        seedBounds.add(invoke("setBounds", "(Ljava/awt/Rectangle;)V"));
        constructor.instructions.insert(normalBounds, seedBounds);

        replaceWithStateChange(maximize, Frame.MAXIMIZED_BOTH);
        replaceWithStateChange(restore, Frame.NORMAL);
        resetBody(isMaximized, 2);
        isMaximized.instructions.add(new VarInsnNode(ALOAD, 0));
        isMaximized.instructions.add(invoke("getExtendedState", "()I"));
        isMaximized.instructions.add(new InsnNode(ICONST_1)); // Ignore the ICONIFIED bit.
        isMaximized.instructions.add(new InsnNode(IUSHR));
        isMaximized.instructions.add(new InsnNode(DUP));
        isMaximized.instructions.add(new InsnNode(ICONST_1));
        isMaximized.instructions.add(new InsnNode(IUSHR));
        isMaximized.instructions.add(new InsnNode(IAND));
        isMaximized.instructions.add(new InsnNode(ICONST_1));
        isMaximized.instructions.add(new InsnNode(IAND));
        isMaximized.maxStack = 3;
        isMaximized.instructions.add(new InsnNode(IRETURN));
        Bootstrap.write("Barra del titolo di Windows attivata");
        return true;
    }

    private static MethodNode find(ClassNode type, String name, String descriptor) {
        for (Object entry : type.methods) {
            MethodNode method = (MethodNode) entry;
            if (method.name.equals(name) && method.desc.equals(descriptor)) return method;
        }
        return null;
    }

    private static MethodInsnNode call(MethodNode method, String name, String descriptor) {
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.name.equals(name) && call.desc.equals(descriptor)) return call;
            }
        }
        return null;
    }

    private static MethodInsnNode invoke(String method, String descriptor) {
        return new MethodInsnNode(INVOKEVIRTUAL, CLASS_NAME, method, descriptor, false);
    }

    private static void resetBody(MethodNode method, int stackSize) {
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        method.localVariables = null;
        method.maxStack = stackSize;
        method.maxLocals = 1;
    }

    private static void replaceWithStateChange(MethodNode method, int state) {
        resetBody(method, 2);
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new IntInsnNode(BIPUSH, state));
        method.instructions.add(invoke("setExtendedState", "(I)V"));
        method.instructions.add(new InsnNode(RETURN));
    }

    static void install(JFrame frame) throws Exception {
        if (!frame.getClass().getName().equals(DOT_NAME) || frame.isUndecorated() ||
            frame.getRootPane().getClientProperty("immod.windowsCaption") != null) return;
        JPanel buttons = (JPanel) Reflect.field(frame, "_rightCommandPanel");
        JLabel title = (JLabel) Reflect.field(frame, "_titleLabel");
        JPanel topBar = (JPanel) Reflect.field(frame, "_topBar");
        Component closeButton = buttons.getComponent(buttons.getComponentCount() - 1);
        // The host's old resize grips also cover the content edges.
        removeLegacyGrips(frame.getContentPane());
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                try {
                    if (frame.getExtendedState() == Frame.NORMAL) {
                        Reflect.call(frame, "setMinimiseBounds", new Class<?>[]{Rectangle.class}, frame.getBounds());
                    }
                } catch (Exception error) {
                    Agent.report(error);
                }
                // Use the application's usual close path, including its save prompts.
                ((MouseListener) closeButton).mouseClicked(new MouseEvent(closeButton,
                    MouseEvent.MOUSE_CLICKED, EventQueue.getMostRecentEventTime(), 0, 1, 1, 1, false, MouseEvent.BUTTON1));
            }
        });
        title.addPropertyChangeListener("text", event -> frame.setTitle(title.getText()));
        frame.setTitle(title.getText());
        title.setVisible(false);
        for (int index = 1; index < buttons.getComponentCount(); index++) {
            buttons.getComponent(index).setVisible(false);
        }
        topBar.revalidate();
        topBar.repaint();
        frame.getRootPane().putClientProperty("immod.windowsCaption", Boolean.TRUE);
    }

    private static void removeLegacyGrips(Component component) {
        for (MouseListener listener : component.getMouseListeners()) {
            if (listener.getClass().getName().equals(DOT_NAME + "$15")) {
                component.removeMouseListener(listener);
                component.setCursor(null);
            }
        }
        for (MouseMotionListener listener : component.getMouseMotionListeners()) {
            if (listener.getClass().getName().equals(DOT_NAME + "$15")) {
                component.removeMouseMotionListener(listener);
            }
        }
        if (component instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container) component).getComponents()) removeLegacyGrips(child);
        }
    }
}

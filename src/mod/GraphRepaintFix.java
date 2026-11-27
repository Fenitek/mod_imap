package mod;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FrameNode;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LabelNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Retains a usable repaint rectangle when the graph has invalidated a cell's rendered bounds. */
final class GraphRepaintFix implements ClassFileTransformer, Opcodes {
    static final String HANDLER = "com/mxgraph/mindmap/handler/mmMindMapHandler";
    private static final String STATE = "com/mxgraph/view/mxCellState";
    private static final String BOUNDS = "com/mxgraph/util/mxRectangle";
    static final String HELPER = "immod$repaintBounds";
    private static final String REPAINT_RECT = "(L" + STATE + ";)Ljava/awt/Rectangle;";
    private static final String GET_BOUNDS = "()L" + BOUNDS + ";";

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] bytes) {
        if (!HANDLER.equals(name)) return null;
        try {
            return rewrite(bytes);
        } catch (RuntimeException error) {
            Bootstrap.write("Correzione ridisegno rami non applicata: " + error);
            return null;
        }
    }

    static byte[] rewrite(byte[] bytes) {
        ClassNode type = new ClassNode(ASM5);
        new ClassReader(bytes).accept(type, 0);
        int matches = 0;
        for (Object item : type.methods) {
            MethodNode method = (MethodNode) item;
            if (!method.name.equals("b") || !method.desc.equals(REPAINT_RECT)) continue;
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (!call.owner.equals(STATE) || !call.name.equals("getBoundingBox") ||
                    !call.desc.equals(GET_BOUNDS) || !(call.getNext() instanceof MethodInsnNode)) continue;
                MethodInsnNode next = (MethodInsnNode) call.getNext();
                if (!next.owner.equals(BOUNDS) || !next.name.equals("getRectangle") ||
                    !next.desc.equals("()Ljava/awt/Rectangle;")) continue;
                method.instructions.set(call, new MethodInsnNode(INVOKESTATIC, type.name, HELPER, REPAINT_RECT, false));
                method.instructions.remove(next);
                matches++;
            }
        }
        if (matches == 0) {
            Bootstrap.write("Correzione ridisegno rami: versione del componente non riconosciuta");
            return null;
        }
        type.methods.add(repaintBounds());
        ClassWriter writer = new ClassWriter(0);
        type.accept(writer);
        Bootstrap.write("Correzione ridisegno rami applicata (" + matches + " punti)");
        return writer.toByteArray();
    }

    private static MethodNode repaintBounds() {
        MethodNode helper = new MethodNode(ASM5, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, HELPER, REPAINT_RECT, null, null);
        LabelNode haveBounds = new LabelNode();
        helper.instructions.add(new VarInsnNode(ALOAD, 0));
        helper.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, STATE, "getBoundingBox", GET_BOUNDS, false));
        helper.instructions.add(new InsnNode(DUP));
        helper.instructions.add(new JumpInsnNode(IFNONNULL, haveBounds));
        helper.instructions.add(new InsnNode(POP));
        helper.instructions.add(new VarInsnNode(ALOAD, 0)); // mxCellState also represents the cell's geometry.
        helper.instructions.add(haveBounds);
        helper.instructions.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{BOUNDS}));
        helper.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, BOUNDS, "getRectangle", "()Ljava/awt/Rectangle;", false));
        helper.instructions.add(new InsnNode(ARETURN));
        helper.maxLocals = 1;
        helper.maxStack = 2;
        return helper;
    }
}

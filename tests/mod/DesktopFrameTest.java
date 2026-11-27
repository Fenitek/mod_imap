package mod;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

public final class DesktopFrameTest {
    public static void main(String[] args) throws Exception {
        ClassLoader loader = DesktopFrameTest.class.getClassLoader();
        String resource = DesktopFrame.CLASS_NAME + ".class";
        byte[] original;
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int count; (count = stream.read(buffer)) != -1;) output.write(buffer, 0, count);
            original = output.toByteArray();
        }
        for (double scale : new double[]{1, 1.5, 2, 3}) {
            byte[] transformed = new UiScaleTransformer(scale).rewrite(DesktopFrame.CLASS_NAME, original);
            ClassNode type = new ClassNode(Opcodes.ASM5);
            new ClassReader(transformed).accept(type, 0);
            boolean decorated = false;
            for (Object entry : type.methods) {
                MethodNode method = (MethodNode) entry;
                if (method.name.equals("<init>")) {
                    for (AbstractInsnNode node : method.instructions.toArray()) {
                        if (!(node instanceof MethodInsnNode)) continue;
                        String call = ((MethodInsnNode) node).name;
                        if (call.equals("setUndecorated")) decorated = node.getPrevious().getOpcode() == Opcodes.ICONST_0;
                        if (call.equals("addKeyEventDispatcher") || call.equals("addWindowStateListener"))
                            throw new AssertionError("Legacy keyboard dock or window state listener retained");
                    }
                } else if (method.name.equals("createImageIcon")) {
                    List<Number> sizes = new ArrayList<Number>();
                    for (AbstractInsnNode node : method.instructions.toArray()) {
                        Number number = UiScaleTransformer.number(node);
                        if (number != null) sizes.add(number);
                    }
                    int size = (int) Math.round(15 * scale);
                    if (!sizes.equals(Arrays.asList(size, size, 4))) throw new AssertionError("Unexpected bitmap dimensions " + sizes);
                }
            }
            if (!decorated) throw new AssertionError("Native caption was not enabled");
            System.out.println("PASS original main frame transformation at " + scale + "x");
        }
        System.setProperty("imindmap.windowsCaption", "false");
        if (new UiScaleTransformer(1).transform(loader, DesktopFrame.CLASS_NAME, null, null, original) != null)
            throw new AssertionError("At 1x with native caption disabled the original frame must be used");
        Class<?> realFrame = Class.forName(DesktopFrame.CLASS_NAME.replace('/', '.'), false, loader);
        realFrame.getDeclaredMethods(); // Force JVM verification under -Xverify:all.
        System.out.println("PASS JVM verification of the installed frame with the active agent");
        System.exit(0);
    }
}

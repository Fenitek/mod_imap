package mod;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.*;

/**
 * Sends iMindMap's print jobs through {@link PrintRedirect}, which fixes landscape output on PDF printers.
 * Every PrinterJob.print(attributes) call in PrintingServiceImpl is replaced by a static helper added
 * to the same class. The bundle cannot see the mod's classes, so the helper looks PrintRedirect up
 * through the system class loader and, if that is not possible, prints exactly as before.
 */
final class PrintServiceFix implements ClassFileTransformer, Opcodes {
    private static final String JOB = "java/awt/print/PrinterJob";
    private static final String ATTRIBUTES = "javax/print/attribute/PrintRequestAttributeSet";
    private static final String PRINT_DESC = "(L" + ATTRIBUTES + ";)V";
    static final String HELPER = "immod$print";
    private static final String HELPER_DESC = "(L" + JOB + ";L" + ATTRIBUTES + ";)V";

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] bytes) {
        if (!PrintRedirect.SERVICE.equals(name)) return null;
        try {
            return rewrite(bytes);
        } catch (RuntimeException error) {
            Bootstrap.write("Correzione stampa PDF non applicata: " + error);
            return null;
        }
    }

    static byte[] rewrite(byte[] bytes) {
        ClassNode type = new ClassNode(ASM5);
        new ClassReader(bytes).accept(type, 0);
        if (type.version > V1_5) { // the helper is written without stack map frames
            Bootstrap.write("Correzione stampa PDF: versione del servizio di stampa non riconosciuta");
            return null;
        }
        int calls = 0;
        for (Object item : type.methods) {
            MethodNode method = (MethodNode) item;
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) insn;
                if (call.getOpcode() != INVOKEVIRTUAL || !call.owner.equals(JOB) || !call.name.equals("print") || !call.desc.equals(PRINT_DESC)) continue;
                method.instructions.set(call, new MethodInsnNode(INVOKESTATIC, type.name, HELPER, HELPER_DESC, false));
                calls++;
            }
        }
        if (calls == 0) {
            Bootstrap.write("Correzione stampa PDF: versione del servizio di stampa non riconosciuta");
            return null;
        }
        type.methods.add(helper());
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        Bootstrap.write("Correzione stampa PDF applicata (" + calls + " punti)");
        return writer.toByteArray();
    }

    /**
     * static void immod$print(PrinterJob job, PrintRequestAttributeSet attributes) {
     *     Method m;
     *     try { m = ClassLoader.getSystemClassLoader().loadClass("mod.PrintRedirect")
     *                  .getMethod("print", PrinterJob.class, PrintRequestAttributeSet.class); }
     *     catch (ReflectiveOperationException e) { job.print(attributes); return; }
     *     try { m.invoke(null, job, attributes); }
     *     catch (InvocationTargetException e) { throw e.getCause(); }
     * }
     */
    private static MethodNode helper() {
        MethodNode m = new MethodNode(ASM5, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, HELPER, HELPER_DESC, null,
            new String[]{"java/awt/print/PrinterException"});
        InsnList c = m.instructions;
        LabelNode lookupStart = new LabelNode(), lookupEnd = new LabelNode(), invokeEnd = new LabelNode(),
            fallback = new LabelNode(), failed = new LabelNode();
        c.add(lookupStart);
        c.add(new MethodInsnNode(INVOKESTATIC, "java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", false));
        c.add(new LdcInsnNode("mod.PrintRedirect"));
        c.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/ClassLoader", "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;", false));
        c.add(new LdcInsnNode("print"));
        c.add(new InsnNode(ICONST_2));
        c.add(new TypeInsnNode(ANEWARRAY, "java/lang/Class"));
        c.add(new InsnNode(DUP));
        c.add(new InsnNode(ICONST_0));
        c.add(new LdcInsnNode(Type.getObjectType(JOB)));
        c.add(new InsnNode(AASTORE));
        c.add(new InsnNode(DUP));
        c.add(new InsnNode(ICONST_1));
        c.add(new LdcInsnNode(Type.getObjectType(ATTRIBUTES)));
        c.add(new InsnNode(AASTORE));
        c.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Class", "getMethod",
            "(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;", false));
        c.add(new VarInsnNode(ASTORE, 2));
        c.add(lookupEnd);
        c.add(new VarInsnNode(ALOAD, 2));
        c.add(new InsnNode(ACONST_NULL));
        c.add(new InsnNode(ICONST_2));
        c.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
        c.add(new InsnNode(DUP));
        c.add(new InsnNode(ICONST_0));
        c.add(new VarInsnNode(ALOAD, 0));
        c.add(new InsnNode(AASTORE));
        c.add(new InsnNode(DUP));
        c.add(new InsnNode(ICONST_1));
        c.add(new VarInsnNode(ALOAD, 1));
        c.add(new InsnNode(AASTORE));
        c.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/reflect/Method", "invoke",
            "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;", false));
        c.add(new InsnNode(POP));
        c.add(invokeEnd);
        c.add(new InsnNode(RETURN));
        c.add(failed); // InvocationTargetException: rethrow what PrintRedirect threw
        c.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/reflect/InvocationTargetException", "getCause", "()Ljava/lang/Throwable;", false));
        c.add(new InsnNode(ATHROW));
        c.add(fallback); // PrintRedirect not reachable: original behaviour
        c.add(new InsnNode(POP));
        c.add(new VarInsnNode(ALOAD, 0));
        c.add(new VarInsnNode(ALOAD, 1));
        c.add(new MethodInsnNode(INVOKEVIRTUAL, JOB, "print", PRINT_DESC, false));
        c.add(new InsnNode(RETURN));
        m.tryCatchBlocks.add(new TryCatchBlockNode(lookupEnd, invokeEnd, failed, "java/lang/reflect/InvocationTargetException"));
        m.tryCatchBlocks.add(new TryCatchBlockNode(lookupStart, lookupEnd, fallback, "java/lang/ReflectiveOperationException"));
        m.maxLocals = 3;
        return m;
    }
}

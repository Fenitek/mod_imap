package mod;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.*;

/**
 * Keeps the editor responsive while iMindMap refreshes its licence in the background.
 *
 * The licence client (com.thinkbuzan.phoenix.i / j) refreshes plug-in licences every few minutes on a
 * daemon thread. The refresh holds the client's ReentrantLock while it waits, without a timeout, for a
 * network check. ThinkBuzan's licence servers no longer answer, so that wait lasts as long as the
 * connection timeouts (71 s in blocchi-ui.log). Meanwhile every licence query from the Swing thread
 * (adding a branch asks whether Smart Layout is licensed) waits for the same lock and the whole
 * window freezes.
 *
 * The rewritten query methods behave exactly as before when the lock is free or when they run on a
 * background thread. Only when the Swing thread would have to wait for a lock held by another thread,
 * and the same query has already been answered once, do they return that last answer instead.
 * The licence itself, its checks and the refresh are not changed.
 */
final class LicenseGuard implements ClassFileTransformer, Opcodes {
    static final String BASE = "com/thinkbuzan/phoenix/i";
    static final String PLUGINS = "com/thinkbuzan/phoenix/j";
    static final String LICENSE = "Lcom/thinkbuzan/phoenix/licensing/License;";
    static final String PLUGIN_LICENSE = "Lcom/thinkbuzan/phoenix/licensing/PluginLicense;";
    private static final String LOCK = "java/util/concurrent/locks/ReentrantLock";
    private static final String MAP = "java/util/Map";
    private static final String CACHE = "immod$licenceCache";
    private static final String CACHE_MAP = "immod$cacheMap";
    private static final String LOOKUP = "immod$lookup";
    private static final String STORE = "immod$store";

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                      ProtectionDomain domain, byte[] bytes) {
        if (!BASE.equals(name) && !PLUGINS.equals(name)) return null;
        try {
            return rewrite(name, bytes);
        } catch (RuntimeException error) {
            Bootstrap.write("Licenza non bloccante non applicata a " + name + ": " + error);
            return null;
        }
    }

    static byte[] rewrite(String name, byte[] bytes) {
        ClassNode type = new ClassNode(ASM5);
        new ClassReader(bytes).accept(type, 0);
        // The generated code has no stack map frames, which class files before Java 6 do not use.
        if (type.version > V1_5) {
            Bootstrap.write("Licenza non bloccante: versione del client licenze non riconosciuta (" + name + ")");
            return null;
        }
        int wrapped = 0;
        if (BASE.equals(name)) {
            wrapped += wrap(type, "getLicense", "(Z)" + LICENSE) ? 1 : 0;
            wrapped += wrap(type, "isLicenseValid", "(Z)Z") ? 1 : 0;
        } else {
            wrapped += wrap(type, "getPluginLicense", "(Ljava/lang/String;)" + PLUGIN_LICENSE) ? 1 : 0;
            wrapped += wrap(type, "getPluginLicenses", "()Ljava/util/Map;") ? 1 : 0;
        }
        if (wrapped == 0) {
            Bootstrap.write("Licenza non bloccante: versione del client licenze non riconosciuta (" + name + ")");
            return null;
        }
        addCache(type);
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        Bootstrap.write("Licenza non bloccante applicata a " + name + " (" + wrapped + " metodi)");
        return writer.toByteArray();
    }

    private static MethodNode find(ClassNode type, String name, String desc) {
        for (Object item : type.methods) {
            MethodNode method = (MethodNode) item;
            if (method.name.equals(name) && method.desc.equals(desc)) return method;
        }
        return null;
    }

    /** Renames the original method and puts a wrapper with the original name and access in its place. */
    static boolean wrap(ClassNode type, String name, String desc) {
        MethodNode original = find(type, name, desc);
        if (original == null || (original.access & ACC_STATIC) != 0 || (original.access & ACC_ABSTRACT) != 0) return false;
        String renamed = "immod$" + name;
        if (find(type, renamed, desc) != null) return false;
        int access = original.access;
        original.name = renamed;
        original.access = (access & ~(ACC_PUBLIC | ACC_PROTECTED)) | ACC_PRIVATE | ACC_SYNTHETIC;

        Type[] args = Type.getArgumentTypes(desc);
        Type result = Type.getReturnType(desc);
        boolean keyedByArgument = args.length == 1 && args[0].getSort() == Type.OBJECT;
        MethodNode wrapper = new MethodNode(ASM5, access, name, desc, original.signature,
            original.exceptions == null ? null : (String[]) original.exceptions.toArray(new String[0]));
        InsnList code = wrapper.instructions;
        LabelNode busy = new LabelNode(), slow = new LabelNode(), tryStart = new LabelNode(),
            tryEnd = new LabelNode(), handler = new LabelNode(), cachedValue = new LabelNode();
        int lock = 1 + args.length, value = lock + 1;

        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, BASE, "f", "()L" + LOCK + ";", false));
        code.add(new VarInsnNode(ASTORE, lock));
        code.add(new VarInsnNode(ALOAD, lock));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LOCK, "tryLock", "()Z", false));
        code.add(new JumpInsnNode(IFEQ, busy));
        // Lock free (or already ours): run the original query while holding it, as before.
        code.add(tryStart);
        callOriginal(code, type.name, renamed, desc, args, result, value);
        code.add(tryEnd);
        code.add(new VarInsnNode(ALOAD, lock));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LOCK, "unlock", "()V", false));
        code.add(returnValue(value, result));
        code.add(handler);
        code.add(new VarInsnNode(ASTORE, value));
        code.add(new VarInsnNode(ALOAD, lock));
        code.add(new MethodInsnNode(INVOKEVIRTUAL, LOCK, "unlock", "()V", false));
        code.add(new VarInsnNode(ALOAD, value));
        code.add(new InsnNode(ATHROW));
        // Lock held by another thread: only the Swing thread uses the last known answer.
        code.add(busy);
        code.add(new MethodInsnNode(INVOKESTATIC, "java/awt/EventQueue", "isDispatchThread", "()Z", false));
        code.add(new JumpInsnNode(IFEQ, slow));
        pushKey(code, name, keyedByArgument);
        code.add(new MethodInsnNode(INVOKESTATIC, type.name, LOOKUP, "(Ljava/lang/Object;)Ljava/lang/Object;", false));
        code.add(new VarInsnNode(ASTORE, value));
        code.add(new VarInsnNode(ALOAD, value));
        code.add(new JumpInsnNode(IFNULL, slow));
        if (result.getSort() != Type.BOOLEAN) { // boolean answers are boxed, never null
            code.add(new VarInsnNode(ALOAD, value));
            code.add(new MethodInsnNode(INVOKESTATIC, type.name, CACHE_MAP, "()L" + MAP + ";", false));
            code.add(new JumpInsnNode(IF_ACMPNE, cachedValue));
            code.add(new InsnNode(ACONST_NULL)); // the map itself marks a remembered null answer
            code.add(new InsnNode(ARETURN));
            code.add(cachedValue);
        }
        code.add(new VarInsnNode(ALOAD, value));
        if (result.getSort() == Type.BOOLEAN) {
            code.add(new TypeInsnNode(CHECKCAST, "java/lang/Boolean"));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false));
            code.add(new InsnNode(IRETURN));
        } else {
            code.add(new TypeInsnNode(CHECKCAST, result.getInternalName()));
            code.add(new InsnNode(ARETURN));
        }
        // No answer yet, or a background thread: wait for the lock exactly like the original.
        code.add(slow);
        callOriginal(code, type.name, renamed, desc, args, result, value);
        code.add(returnValue(value, result));
        wrapper.tryCatchBlocks.add(new TryCatchBlockNode(tryStart, tryEnd, handler, null));
        wrapper.maxLocals = value + 1;
        type.methods.add(wrapper);
        return true;
    }

    private static void pushKey(InsnList code, String name, boolean keyedByArgument) {
        if (keyedByArgument) code.add(new VarInsnNode(ALOAD, 1));
        else code.add(new LdcInsnNode(name));
    }

    /** Calls the renamed original, remembers its answer and leaves it (boxed if boolean) in {@code value}. */
    private static void callOriginal(InsnList code, String owner, String renamed, String desc,
                                     Type[] args, Type result, int value) {
        code.add(new VarInsnNode(ALOAD, 0));
        for (int i = 0; i < args.length; i++) code.add(new VarInsnNode(args[i].getOpcode(ILOAD), 1 + i));
        code.add(new MethodInsnNode(INVOKESPECIAL, owner, renamed, desc, false));
        if (result.getSort() == Type.BOOLEAN)
            code.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Boolean", "valueOf", "(Z)Ljava/lang/Boolean;", false));
        code.add(new VarInsnNode(ASTORE, value));
        boolean keyedByArgument = args.length == 1 && args[0].getSort() == Type.OBJECT;
        String name = renamed.substring("immod$".length());
        pushKey(code, name, keyedByArgument);
        code.add(new VarInsnNode(ALOAD, value));
        code.add(new MethodInsnNode(INVOKESTATIC, owner, STORE, "(Ljava/lang/Object;Ljava/lang/Object;)V", false));
    }

    private static InsnList returnValue(int value, Type result) {
        InsnList code = new InsnList();
        code.add(new VarInsnNode(ALOAD, value));
        if (result.getSort() == Type.BOOLEAN) {
            code.add(new TypeInsnNode(CHECKCAST, "java/lang/Boolean"));
            code.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false));
            code.add(new InsnNode(IRETURN));
        } else {
            code.add(new TypeInsnNode(CHECKCAST, result.getInternalName()));
            code.add(new InsnNode(ARETURN));
        }
        return code;
    }

    /** Adds a per-class map of last answers plus lookup/store helpers that only use java.* classes. */
    private static void addCache(ClassNode type) {
        type.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC, CACHE, "L" + MAP + ";", null, null));

        MethodNode map = new MethodNode(ASM5, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, CACHE_MAP, "()L" + MAP + ";", null, null);
        LabelNode ready = new LabelNode();
        map.instructions.add(new FieldInsnNode(GETSTATIC, type.name, CACHE, "L" + MAP + ";"));
        map.instructions.add(new InsnNode(DUP));
        map.instructions.add(new JumpInsnNode(IFNONNULL, ready));
        map.instructions.add(new InsnNode(POP));
        map.instructions.add(new TypeInsnNode(NEW, "java/util/concurrent/ConcurrentHashMap"));
        map.instructions.add(new InsnNode(DUP));
        map.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/util/concurrent/ConcurrentHashMap", "<init>", "()V", false));
        map.instructions.add(new InsnNode(DUP));
        map.instructions.add(new FieldInsnNode(PUTSTATIC, type.name, CACHE, "L" + MAP + ";"));
        map.instructions.add(ready);
        map.instructions.add(new InsnNode(ARETURN));
        type.methods.add(map);

        // lookup(key): the remembered answer, the map itself for a remembered null, or null if unknown.
        MethodNode lookup = new MethodNode(ASM5, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, LOOKUP,
            "(Ljava/lang/Object;)Ljava/lang/Object;", null, null);
        LabelNode haveKey = new LabelNode();
        lookup.instructions.add(new VarInsnNode(ALOAD, 0));
        lookup.instructions.add(new JumpInsnNode(IFNONNULL, haveKey));
        lookup.instructions.add(new InsnNode(ACONST_NULL));
        lookup.instructions.add(new InsnNode(ARETURN));
        lookup.instructions.add(haveKey);
        lookup.instructions.add(new MethodInsnNode(INVOKESTATIC, type.name, CACHE_MAP, "()L" + MAP + ";", false));
        lookup.instructions.add(new VarInsnNode(ALOAD, 0));
        lookup.instructions.add(new MethodInsnNode(INVOKEINTERFACE, MAP, "get", "(Ljava/lang/Object;)Ljava/lang/Object;", true));
        lookup.instructions.add(new InsnNode(ARETURN));
        type.methods.add(lookup);

        // store(key, value): remembers value, using the map itself to stand for null.
        MethodNode store = new MethodNode(ASM5, ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, STORE,
            "(Ljava/lang/Object;Ljava/lang/Object;)V", null, null);
        LabelNode end = new LabelNode(), put = new LabelNode();
        store.instructions.add(new VarInsnNode(ALOAD, 0));
        store.instructions.add(new JumpInsnNode(IFNULL, end));
        store.instructions.add(new MethodInsnNode(INVOKESTATIC, type.name, CACHE_MAP, "()L" + MAP + ";", false));
        store.instructions.add(new VarInsnNode(ASTORE, 2));
        store.instructions.add(new VarInsnNode(ALOAD, 1));
        store.instructions.add(new JumpInsnNode(IFNONNULL, put));
        store.instructions.add(new VarInsnNode(ALOAD, 2));
        store.instructions.add(new VarInsnNode(ASTORE, 1));
        store.instructions.add(put);
        store.instructions.add(new VarInsnNode(ALOAD, 2));
        store.instructions.add(new VarInsnNode(ALOAD, 0));
        store.instructions.add(new VarInsnNode(ALOAD, 1));
        store.instructions.add(new MethodInsnNode(INVOKEINTERFACE, MAP, "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", true));
        store.instructions.add(new InsnNode(POP));
        store.instructions.add(end);
        store.instructions.add(new InsnNode(RETURN));
        type.methods.add(store);
    }
}

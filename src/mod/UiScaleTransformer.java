package mod;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.*;
import jdk.internal.org.objectweb.asm.*;
import jdk.internal.org.objectweb.asm.tree.*;
import jdk.internal.org.objectweb.asm.tree.analysis.*;

/** Scales pixel constants at UI geometry call sites; never touches model or map painting classes. */
public final class UiScaleTransformer implements ClassFileTransformer, Opcodes {
    final double scale;
    private final boolean windowsCaption = Boolean.parseBoolean(System.getProperty("imindmap.windowsCaption", "true"));
    public UiScaleTransformer(double value){scale=value;}
    public static boolean accepts(String name){
        return name!=null && (name.startsWith("com/thinkbuzan/apollo/ui/") ||
            name.startsWith("com/thinkbuzan/apollo/dialogs/") ||
            name.startsWith("com/thinkbuzan/pascal/guielements/") ||
            name.startsWith("com/thinkbuzan/gaia/ui/") ||
            // Print dialog: its fixed sizes (e.g. 150x25 paper box) must grow with the scaled fonts.
            // The printing *service* (map rendering for paper/PDF) stays excluded.
            name.startsWith("com/thinkbuzan/gaia/printing/ui/") || name.equals("mod/Agent"));
    }
    public byte[] transform(ClassLoader loader,String name,Class<?> old,ProtectionDomain domain,byte[] bytes){
        if(!accepts(name) || (scale==1 && !(windowsCaption && DesktopFrame.CLASS_NAME.equals(name))))return null;
        try{return rewrite(name,bytes);}catch(Throwable ex){Bootstrap.write("Scala non applicata a "+name+": "+ex);return null;}
    }
    public byte[] rewrite(String name,byte[] bytes)throws Exception {
        ClassNode type=new ClassNode(ASM5);new ClassReader(bytes).accept(type,0);
        boolean nativeFrame = windowsCaption && DesktopFrame.CLASS_NAME.equals(name) && DesktopFrame.rewrite(type);
        if (scale == 1) return nativeFrame ? writeClass(type) : null;
        Set<AbstractInsnNode> pixels=Collections.newSetFromMap(new IdentityHashMap<AbstractInsnNode,Boolean>());
        for(Object raw:type.methods){
            MethodNode method=(MethodNode)raw;
            if(method.instructions.size()==0)continue;
            try{
                Frame<SourceValue>[] frames=new Analyzer<SourceValue>(new PixelSources()).analyze(name,method);
                int index=0;
                for(AbstractInsnNode insn:method.instructions.toArray()){
                    Frame<SourceValue> frame=frames[index++];if(frame==null)continue;
                    if(insn instanceof MethodInsnNode){
                        MethodInsnNode call=(MethodInsnNode)insn;
                        Type[] args=Type.getArgumentTypes(call.desc);
                        for(int a=0;a<args.length;a++)if(isPixelArgument(call,a,args) ||
                            (DesktopFrame.CLASS_NAME.equals(name) && method.name.equals("createImageIcon") &&
                            call.name.equals("getScaledInstance") && call.desc.equals("(III)Ljava/awt/Image;") && a<2)){
                            SourceValue value=frame.getStack(frame.getStackSize()-args.length+a);
                            pixels.addAll(value.insns);
                        }
                    }else if(insn.getOpcode()==IRETURN && isMetricReturn(method.name)){
                        pixels.addAll(frame.getStack(frame.getStackSize()-1).insns);
                    }
                }
            }catch(AnalyzerException ex){Bootstrap.write("Analisi geometria saltata: "+name+"."+method.name);}
        }
        int changed=0;
        for(Object raw:type.methods){MethodNode method=(MethodNode)raw;for(AbstractInsnNode insn:method.instructions.toArray()){
            if(!pixels.contains(insn))continue;
            Number value=number(insn);if(value==null)continue;
            double n=value.doubleValue();
            if(n<=0 || n>10000 || n*scale>32767)continue;
            Object replacement;
            if(value instanceof Float)replacement=Float.valueOf((float)(n*scale));
            else if(value instanceof Double)replacement=Double.valueOf(n*scale);
            else replacement=Integer.valueOf(Math.max(1,(int)Math.round(n*scale)));
            method.instructions.set(insn,new LdcInsnNode(replacement));changed++;
        }}
        if(changed==0 && !nativeFrame)return null;
        Bootstrap.write("Scala "+scale+"x: "+name+" ("+changed+" costanti grafiche)");
        return writeClass(type);
    }
    private static byte[] writeClass(ClassNode type) {
        ClassWriter writer=new ClassWriter(0);type.accept(writer);
        return writer.toByteArray();
    }
    static boolean isMetricReturn(String name){
        return name.equals("calculateTabHeight") || name.equals("calculateTabWidth") || name.equals("getTabHeight");
    }
    static boolean isPixelArgument(MethodInsnNode m,int a,Type[] args){
        int sort=args[a].getSort();
        if(sort!=Type.INT && sort!=Type.FLOAT && sort!=Type.DOUBLE)return false;
        String owner=m.owner,n=m.name;
        if(n.equals("<init>")){
            if(owner.equals("java/awt/Dimension") || owner.equals("java/awt/Insets") || owner.equals("java/awt/Rectangle"))return true;
            if(owner.equals("java/awt/Font"))return a==2;
            if(owner.equals("java/awt/BorderLayout"))return true;
            if(owner.equals("java/awt/FlowLayout"))return a>=1;
            if(owner.equals("java/awt/GridLayout"))return a>=2;
            if(owner.endsWith("/EmptyBorder") || owner.endsWith("/MatteBorder"))return a<4;
        }
        if(owner.endsWith("/ApplicationFont") && (n.equals("getRegularFont") || n.equals("getInformalFont") || n.equals("getSafeFont")))return a==args.length-1;
        if(owner.equals("java/awt/Font") && n.equals("deriveFont"))return sort==Type.FLOAT;
        if(owner.equals("javax/swing/BorderFactory")){
            if(n.equals("createEmptyBorder") || n.equals("createMatteBorder"))return a<4;
            if(n.equals("createLineBorder"))return a==1;
        }
        if(owner.equals("javax/swing/Box") && (n.equals("createVerticalStrut") || n.equals("createHorizontalStrut")))return true;
        if(n.equals("getImageIcon") && (m.desc.endsWith("Ljavax/swing/ImageIcon;") || m.desc.endsWith("Ljavax/swing/Icon;")))return true;
        if(n.equals("createIconLabel"))return true;
        if(n.equals("setBounds") && m.desc.equals("(IIII)V"))return true;
        if(n.equals("setSize") && m.desc.equals("(II)V"))return true;
        if(n.equals("setRowHeight") || n.equals("setFixedCellHeight") || n.equals("setFixedCellWidth") || n.equals("setDividerSize") || n.equals("setMaxWidth") || n.equals("setMinWidth") || n.equals("setPreferredWidth"))return true;
        if((owner.equals("java/awt/Graphics") || owner.equals("java/awt/Graphics2D")) &&
            (n.equals("drawString") || n.equals("drawRect") || n.equals("fillRect") || n.equals("drawRoundRect") || n.equals("fillRoundRect") || n.equals("drawLine") || n.equals("drawOval") || n.equals("fillOval")))return true;
        return false;
    }
    static Number number(AbstractInsnNode i){
        if(i instanceof LdcInsnNode){Object v=((LdcInsnNode)i).cst;return v instanceof Integer || v instanceof Float || v instanceof Double?(Number)v:null;}
        if(i instanceof IntInsnNode && (i.getOpcode()==BIPUSH || i.getOpcode()==SIPUSH))return ((IntInsnNode)i).operand;
        int op=i.getOpcode();
        if(op>=ICONST_M1 && op<=ICONST_5)return op-ICONST_0;
        if(op>=FCONST_0 && op<=FCONST_2)return Float.valueOf(op-FCONST_0);
        if(op>=DCONST_0 && op<=DCONST_1)return Double.valueOf(op-DCONST_0);
        return null;
    }
    /** Preserve numeric origins through locals, additions and min/max; divisors are unitless. */
    static final class PixelSources extends SourceInterpreter {
        PixelSources(){super(ASM5);}
        public SourceValue copyOperation(AbstractInsnNode i,SourceValue value){return value;}
        public SourceValue unaryOperation(AbstractInsnNode i,SourceValue value){
            int op=i.getOpcode();
            if(op==INEG || op==FNEG || op==DNEG || op==I2F || op==I2D || op==F2I || op==F2D || op==D2I || op==D2F){
                SourceValue result=super.unaryOperation(i,value);return new SourceValue(result.size,value.insns);
            }
            return super.unaryOperation(i,value);
        }
        public SourceValue binaryOperation(AbstractInsnNode i,SourceValue left,SourceValue right){
            SourceValue result=super.binaryOperation(i,left,right);int op=i.getOpcode();
            if(op==IADD || op==ISUB || op==FADD || op==FSUB || op==DADD || op==DSUB){
                Set<AbstractInsnNode> sources=new HashSet<AbstractInsnNode>(left.insns);sources.addAll(right.insns);
                return new SourceValue(result.size,sources);
            }
            return result;
        }
        public SourceValue naryOperation(AbstractInsnNode i,List<? extends SourceValue> values){
            SourceValue result=super.naryOperation(i,values);
            if(i instanceof MethodInsnNode){MethodInsnNode m=(MethodInsnNode)i;
                if(m.owner.equals("java/lang/Math") && (m.name.equals("min") || m.name.equals("max"))){
                    Set<AbstractInsnNode> sources=new HashSet<AbstractInsnNode>();for(SourceValue v:values)sources.addAll(v.insns);
                    return new SourceValue(result.size,sources);
                }
            }
            return result;
        }
    }
}

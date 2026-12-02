package mod;

import java.io.*;
import java.lang.instrument.Instrumentation;
import java.nio.file.*;

public final class Bootstrap {
    static PrintWriter log;
    public static void write(String text){if(log!=null)log.println(text);}
    public static void premain(String options,Instrumentation inst)throws Exception {
        double scale=Double.parseDouble(System.getProperty("imindmap.uiScale","2.0"));
        if(!Double.isFinite(scale) || scale<1 || scale>3)throw new IllegalArgumentException("Scala UI consentita: da 1.0 a 3.0");
        Path base=Paths.get(Bootstrap.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent();
        log=new PrintWriter(Files.newBufferedWriter(base.resolve("ui-scale.log")),true);
        write("Mod v7; moltiplicatore UI="+scale+"x; Java="+System.getProperty("java.version"));
        // Initialize analysis code before registering, avoiding recursive class loading in callbacks.
        UiScaleTransformer transformer=new UiScaleTransformer(scale);
        transformer.rewrite("mod/empty",emptyClass());
        inst.addTransformer(transformer);
        inst.addTransformer(new GraphRepaintFix());
        inst.addTransformer(new LicenseGuard());
        inst.addTransformer(new PrintServiceFix());
        UiDefaults.install(scale);
        Class<?> agent=Class.forName("mod.Agent");
        agent.getMethod("premain",String.class,Instrumentation.class).invoke(null,options,inst);
    }
    static byte[] emptyClass(){
        jdk.internal.org.objectweb.asm.ClassWriter w=new jdk.internal.org.objectweb.asm.ClassWriter(0);
        w.visit(52,1,"mod/empty",null,"java/lang/Object",null);w.visitEnd();return w.toByteArray();
    }
}

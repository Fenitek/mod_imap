package mod;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class ScaleTest {
    static int checks;
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);checks++;System.out.println("PASS "+message);}
    static final class Loader extends ClassLoader {
        Class<?> define(byte[] bytes){return defineClass(null,bytes,0,bytes.length);}
    }
    static Object call(Class<?> type,String name)throws Exception{return type.getMethod(name).invoke(null);}
    public static void main(String[] args)throws Exception {
        byte[] original=Files.readAllBytes(Paths.get(args[0]));
        byte[] changed=new UiScaleTransformer(2).rewrite("com/thinkbuzan/apollo/ui/fixture/ScaleFixture",original);
        Class<?> normal=new Loader().define(original),large=new Loader().define(changed);
        check(call(large,"buttonSize").equals(new Dimension(160,140)),"button geometry is exactly 2x");
        check(((Font)call(large,"captionFont")).getSize()==24,"UI text grows from 12 to 24 points");
        check(call(large,"padding").equals(new Insets(6,10,6,10)),"spacing is exactly 2x");
        check(((ImageIcon)call(large,"icon")).getIconWidth()==60,"icon requests grow from 30 to 60 pixels");
        check(call(large,"color").equals(new Color(28,70,200)),"color values remain unchanged");
        check(call(large,"actionId").equals(28),"action numbers remain unchanged");
        check(large.getMethod("halfWidth",int.class).invoke(null,800).equals(new Dimension(400,140)),"layout divisors are not scaled");
        check(large.getMethod("frameContent",int.class,int.class).invoke(null,800,600).equals(new Rectangle(0,96,800,504)),"frame offset and remaining content agree");
        check(new UiScaleTransformer(2).transform(null,"com/thinkbuzan/gaia/editor/Model",null,null,original)==null,"map model is outside the scaling scope");
        check(new UiScaleTransformer(1).transform(null,"com/thinkbuzan/apollo/ui/fixture/ScaleFixture",null,null,original)==null,"1x leaves original bytecode unchanged");
        Class<?> fractional=new Loader().define(new UiScaleTransformer(1.5).rewrite("com/thinkbuzan/apollo/ui/fixture/ScaleFixture",original));
        check(call(fractional,"buttonSize").equals(new Dimension(120,105)),"1.5x multiplier is supported");
        SwingUtilities.invokeAndWait(() -> {
            try{
                JPanel display=new JPanel(new FlowLayout(FlowLayout.LEFT,20,20));
                JButton first=(JButton)call(normal,"button"),second=(JButton)call(large,"button");
                final int[] clicks={0};second.addActionListener(e -> clicks[0]++);
                display.add(first);display.add(second);display.setSize(400,220);display.doLayout();
                Component hit=SwingUtilities.getDeepestComponentAt(display,second.getX()+second.getWidth()-5,second.getY()+second.getHeight()-5);
                check(hit==second,"enlarged button has a matching physical hit area");
                second.doClick();check(clicks[0]==1,"enlarged button preserves its command");
                BufferedImage image=new BufferedImage(400,220,BufferedImage.TYPE_INT_RGB);Graphics2D g=image.createGraphics();display.printAll(g);g.dispose();
                ImageIO.write(image,"png",Paths.get(args[1]).toFile());
                Font base=UIManager.getFont("Label.font");UiDefaults.install(2);
                check(UIManager.getFont("Label.font").getSize2D()==base.getSize2D()*2,"default controls use doubled fonts");
                UiDefaults.apply(2);check(UIManager.getFont("Label.font").getSize2D()==base.getSize2D()*2,"reapplying does not multiply twice");
                UIManager.setLookAndFeel(new javax.swing.plaf.metal.MetalLookAndFeel());
                check(UIManager.getFont("Label.font").getSize2D()==base.getSize2D()*2,"look-and-feel changes do not multiply twice");
            }catch(Exception e){throw new RuntimeException(e);}
        });
        // Analyze every real Windows UI class, without loading or starting the application.
        Path bundles=Paths.get(args[2]);int altered=0,classes=0;
        try(DirectoryStream<Path> jars=Files.newDirectoryStream(bundles,"*.jar")){
            for(Path jar:jars)try(ZipFile zip=new ZipFile(jar.toFile())){
                Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){
                    ZipEntry entry=entries.nextElement();String name=entry.getName();
                    if(name.endsWith(".class") && UiScaleTransformer.accepts(name.substring(0,name.length()-6))){
                        byte[] bytes;try(java.io.InputStream in=zip.getInputStream(entry);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                            byte[] chunk=new byte[8192];int count;while((count=in.read(chunk))!=-1)out.write(chunk,0,count);bytes=out.toByteArray();
                        }
                        byte[] result=new UiScaleTransformer(2).rewrite(name.substring(0,name.length()-6),bytes);classes++;
                        if(result!=null){new jdk.internal.org.objectweb.asm.ClassReader(result);altered++;}
                    }
                }
            }
        }
        check(altered>100,"real installed UI has scaling call sites");
        System.out.println("Analyzed "+classes+" installed UI classes; modified "+altered+". TOTAL "+checks+" scale checks");System.exit(0);
    }
}

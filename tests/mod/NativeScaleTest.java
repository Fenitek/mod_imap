package mod;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import javax.swing.*;

/** Instantiates original ribbon controls only; never starts iMindMap or creates a window. */
public final class NativeScaleTest {
    public static void main(String[] args)throws Exception {
        java.util.List<URL> paths=new ArrayList<URL>();
        for(String dir:new String[]{"bundles","lib"})try(DirectoryStream<Path> files=Files.newDirectoryStream(Paths.get(args[0],dir),"*.jar")){
            for(Path path:files)paths.add(path.toUri().toURL());
        }
        URLClassLoader loader=new URLClassLoader(paths.toArray(new URL[0]),NativeScaleTest.class.getClassLoader());
        Class<?> type=Class.forName("com.thinkbuzan.apollo.ui.core.win.component.LargeRibbonButton",true,loader);
        Class<?> assets=Class.forName("com.thinkbuzan.apollo.ui.win.frame.ui.assets.ResourceManager",true,loader);
        ImageIcon cleanup=(ImageIcon)assets.getMethod("getImageIcon",String.class,int.class).invoke(null,"home/clean-up-30px.png",60);
        if(cleanup.getIconWidth()!=60 || cleanup.getIconHeight()!=60)throw new AssertionError("Native icon factory did not return 60px icon");
        System.out.println("PASS original cleanup icon factory returns 60x60 pixels");
        final JComponent[] button={null};
        SwingUtilities.invokeAndWait(() -> {
            try{
                button[0]=(JComponent)type.getConstructor(String.class,ImageIcon.class,JPopupMenu.class)
                    .newInstance("Pulisci",cleanup,null);
                Dimension size=button[0].getPreferredSize();
                System.out.println("Original LargeRibbonButton preferred size: "+size.width+"x"+size.height);
                java.lang.reflect.Field label=type.getDeclaredField("d");label.setAccessible(true);
                JLabel caption=(JLabel)label.get(button[0]);
                System.out.println("Original caption font: "+caption.getFont().getSize2D());
                if(size.height!=140 || caption.getFont().getSize2D()<20)throw new AssertionError("Native ribbon button not enlarged");
                System.out.println("PASS real iMindMap ribbon control: 140px height and doubled caption");
            }catch(Exception e){throw new RuntimeException(e);}
        });
        System.exit(0);
    }
}

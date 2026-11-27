package mod;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Reproduces NewTab being inactive when the mod patches the existing File menu. */
public final class CardRegressionTest {
    static JPanel menu,cards,newTab,openTab;
    static AtomicInteger shown=new AtomicInteger();
    static int checks;
    static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);checks++;System.out.println("PASS "+message);}
    static void layout(Container container){container.doLayout();for(Component child:container.getComponents())if(child instanceof Container)layout((Container)child);}
    public static void main(String[] args)throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            menu=new JPanel(new BorderLayout());cards=new JPanel(new CardLayout());
            newTab=new JPanel(new BorderLayout());newTab.setBackground(new Color(40,160,80));
            newTab.add(new JLabel("Nuova mappa - contenuto nativo di prova"),BorderLayout.NORTH);
            openTab=new JPanel();
            cards.add(newTab,"New");cards.add(openTab,"Open");menu.add(cards);
            ((CardLayout)cards.getLayout()).show(cards,"Open");
        });
        SwingUtilities.invokeAndWait(() -> {
            newTab.addComponentListener(new ComponentAdapter(){public void componentShown(ComponentEvent e){shown.incrementAndGet();}});
            Agent.addCardScroll(menu,cards);
            check(newTab.getParent()==cards,"native New panel remains a direct CardLayout child");
            check(openTab.getParent()==cards,"other native cards retain their parent");
            check(!newTab.isVisible() && openTab.isVisible(),"patch preserves the currently selected card");
            ((CardLayout)cards.getLayout()).show(cards,"New");
            menu.setSize(700,500);layout(menu);
            check(newTab.isVisible() && !openTab.isVisible(),"selecting New makes the native panel visible");
            check(newTab.getWidth()>=1100 && newTab.getHeight()>=780,"native controls retain reachable scrollable dimensions");
            BufferedImage image=new BufferedImage(700,500,BufferedImage.TYPE_INT_RGB);
            Graphics2D g=image.createGraphics();menu.printAll(g);g.dispose();
            Point sample=SwingUtilities.convertPoint(newTab,20,100,menu);
            check(image.getRGB(sample.x,sample.y)==newTab.getBackground().getRGB(),"New content actually paints in the viewport instead of blank gray");
            try{ImageIO.write(image,"png",Paths.get(args[0]).toFile());}catch(Exception e){throw new RuntimeException(e);}
        });
        SwingUtilities.invokeAndWait(() -> {
            check(shown.get()==1,"native componentShown initialization still fires when opening New");
            ((CardLayout)cards.getLayout()).show(cards,"Open");
        });
        SwingUtilities.invokeAndWait(() -> ((CardLayout)cards.getLayout()).show(cards,"New"));
        SwingUtilities.invokeAndWait(() -> check(shown.get()==2,"native initialization fires again after returning to New"));
        System.out.println("TOTAL "+checks+" card regression checks");System.exit(0);
    }
}

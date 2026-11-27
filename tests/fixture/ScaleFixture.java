package com.thinkbuzan.apollo.ui.fixture;

import java.awt.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

public final class ScaleFixture {
    public static ImageIcon getImageIcon(String key,int size){return new ImageIcon(new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB));}
    public static ImageIcon icon(){return getImageIcon("cleanup",30);}
    public static Dimension buttonSize(){return new Dimension(80,70);}
    public static Font captionFont(){return new Font("Dialog",Font.PLAIN,12);}
    public static Insets padding(){return new Insets(3,5,3,5);}
    public static Color color(){return new Color(28,70,200);}
    public static int actionId(){return 28;}
    public static Dimension halfWidth(int width){JPanel panel=new JPanel();panel.setSize(width/2,70);return panel.getSize();}
    public static Rectangle frameContent(int width,int height){
        JPanel panel=new JPanel();panel.setBounds(0,48,width,height-48);return panel.getBounds();
    }
    public static JButton button(){
        JButton b=new JButton("Pulisci");b.setFont(new Font("Dialog",Font.PLAIN,12));
        b.setPreferredSize(new Dimension(80,70));return b;
    }
}

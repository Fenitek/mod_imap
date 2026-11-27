package mod;

import java.awt.*;
import java.util.*;
import javax.swing.*;
import javax.swing.plaf.*;

final class UiDefaults {
    static final Map<Object,Object> applied=new HashMap<Object,Object>();
    static void install(final double scale){
        if(scale==1)return;
        apply(scale);
        UIManager.addPropertyChangeListener(event -> {
            if("lookAndFeel".equals(event.getPropertyName())){applied.clear();apply(scale);}
        });
    }
    static void apply(double scale){
        UIDefaults defaults=UIManager.getLookAndFeelDefaults();
        for(Object key:new ArrayList<Object>(defaults.keySet())){
            Object value=defaults.get(key);if(value==null || value==applied.get(key))continue;
            Object next=null;String name=key.toString();
            if(value instanceof Font){Font font=(Font)value;next=new FontUIResource(font.deriveFont((float)(font.getSize2D()*scale)));}
            else if(value instanceof Insets){Insets in=(Insets)value;next=new InsetsUIResource(px(in.top,scale),px(in.left,scale),px(in.bottom,scale),px(in.right,scale));}
            else if(value instanceof Dimension){Dimension d=(Dimension)value;next=new DimensionUIResource(px(d.width,scale),px(d.height,scale));}
            else if(value instanceof Integer && (name.endsWith(".width") || name.endsWith(".height") || name.endsWith(".rowHeight") || name.endsWith(".dividerSize")))next=Integer.valueOf(px((Integer)value,scale));
            else if(value instanceof ImageIcon && !(value instanceof ScaledIcon))next=new ScaledIcon((ImageIcon)value,scale);
            if(next!=null){defaults.put(key,next);applied.put(key,next);}
        }
    }
    static int px(int n,double scale){return n<=0?n:Math.max(1,(int)Math.round(n*scale));}
    static final class ScaledIcon extends ImageIcon implements UIResource {
        final Icon source;final double scale;
        ScaledIcon(ImageIcon source,double scale){super(source.getImage());this.source=source;this.scale=scale;}
        public int getIconWidth(){return px(source.getIconWidth(),scale);}
        public int getIconHeight(){return px(source.getIconHeight(),scale);}
        public void paintIcon(Component c,Graphics graphics,int x,int y){
            Graphics2D g=(Graphics2D)graphics.create();try{g.translate(x,y);g.scale(scale,scale);source.paintIcon(c,g,0,0);}finally{g.dispose();}
        }
    }
}

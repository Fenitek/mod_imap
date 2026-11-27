package mod;

import java.awt.*;
import java.awt.print.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.swing.*;

/** Integration tests use the installed FreeHEP engine, without starting iMindMap. */
public final class ExportTest {
    static int checks;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);checks++;System.out.println("PASS "+label);}
    static PdfExport.Page page(final String title,final Color color){
        return new PdfExport.Page(){
            public String title(){return title;}
            public void paint(Graphics2D g,PageFormat f){
                check(SwingUtilities.isEventDispatchThread(),"render on Swing event thread: "+title);
                g.setColor(Color.WHITE);g.fillRect(0,0,(int)Math.ceil(f.getWidth()),(int)Math.ceil(f.getHeight()));
                g.setColor(color);g.setStroke(new BasicStroke(2));
                g.draw(new java.awt.geom.Rectangle2D.Double(f.getImageableX()+1,f.getImageableY()+1,f.getImageableWidth()-2,f.getImageableHeight()-2));
                g.setFont(new Font("Dialog",Font.PLAIN,18));
                g.drawString(title,(float)f.getImageableX()+10,(float)f.getImageableY()+30);
                g.drawLine((int)f.getImageableX(),(int)f.getImageableY(),(int)(f.getImageableX()+f.getImageableWidth()),(int)(f.getImageableY()+f.getImageableHeight()));
            }
        };
    }
    static class Progress implements PdfExport.Progress {
        boolean cancelled;int done;
        public boolean cancelled(){return cancelled;}
        public void page(int n,int total){done=n;}
    }
    public static void main(String[] args)throws Exception {
        Path lib=Paths.get(args[0]),out=Paths.get(args[1]);Files.createDirectories(out);
        ClassLoader loader=new URLClassLoader(new URL[]{lib.toUri().toURL()},ExportTest.class.getClassLoader());
        List<PdfExport.Page> pages=Arrays.asList(page("MAPPA C - prima",Color.RED),page("MAPPA A - seconda",Color.BLUE),page("MAPPA B - terza",Color.GREEN.darker()));
        Progress progress=new Progress();
        PageFormat a4=PdfExport.format(210,297,true,10);
        check(Math.abs(a4.getWidth()-841.89)<0.1,"A4 landscape width");
        PdfExport.write(loader,out.resolve("ordine-a4.pdf"),false,a4,pages,progress);
        check(progress.done==3,"all three pages exported");
        PdfExport.write(loader,out.resolve("verticale-letter.pdf"),false,PdfExport.format(215.9,279.4,false,12),pages.subList(0,1),new Progress());
        Path sentinel=out.resolve("original.pdf");byte[] original="existing PDF must survive".getBytes("UTF-8");Files.write(sentinel,original);
        Progress cancel=new Progress();cancel.cancelled=true;
        try{PdfExport.write(loader,sentinel,true,a4,pages,cancel);throw new AssertionError("expected cancel");}catch(CancellationException expected){}
        check(Arrays.equals(original,Files.readAllBytes(sentinel)),"cancellation preserves existing destination");
        try{PdfExport.write(loader,sentinel,false,a4,pages,new Progress());throw new AssertionError("expected existing file");}catch(FileAlreadyExistsException expected){}
        check(Arrays.equals(original,Files.readAllBytes(sentinel)),"unconfirmed overwrite rejected");
        PdfExport.Page broken=new PdfExport.Page(){public String title(){return "Errore";}public void paint(Graphics2D g,PageFormat f)throws Exception{throw new IOException("simulated rendering error");}};
        try{PdfExport.write(loader,sentinel,true,a4,Arrays.asList(broken),new Progress());throw new AssertionError("expected render failure");}catch(IOException expected){}
        check(Arrays.equals(original,Files.readAllBytes(sentinel)),"render failure preserves destination");
        Progress midway=new Progress(){public void page(int n,int total){super.page(n,total);cancelled=true;}};
        Path incomplete=out.resolve("cancelled.pdf");
        try{PdfExport.write(loader,incomplete,false,a4,pages,midway);throw new AssertionError("expected midway cancel");}catch(CancellationException expected){}
        check(!Files.exists(incomplete),"mid-document cancellation leaves no partial PDF");
        try{PdfExport.format(100,100,false,50);throw new AssertionError("invalid margins");}catch(IllegalArgumentException expected){checks++;}
        try{PdfExport.write(loader,sentinel,true,a4,Collections.<PdfExport.Page>emptyList(),new Progress());throw new AssertionError("empty export");}catch(IllegalArgumentException expected){checks++;}
        List<Agent.Row> rows=new ArrayList<Agent.Row>();rows.add(new Agent.Row(null,"A",true));rows.add(new Agent.Row(null,"B",true));rows.add(new Agent.Row(null,"C",false));
        Agent.Maps model=new Agent.Maps(rows);model.move(0,1);
        check(rows.get(0).name.equals("B"),"page reorder retains map identity");
        model.setValueAt(false,0,0);check(model.getValueAt(1,1).equals(1),"deselection renumbers PDF pages");
        check(!model.isCellEditable(2,0),"unsupported views cannot be silently selected");
        check(Agent.CLEAN.equals(Agent.commandFor(java.awt.event.KeyEvent.VK_F8,0)),"F8 invokes native cleanup action");
        check(Agent.FIT.equals(Agent.commandFor(java.awt.event.KeyEvent.VK_ENTER,java.awt.event.InputEvent.ALT_DOWN_MASK)),"Alt Enter invokes native fit-to-screen action");
        check(Agent.commandFor(java.awt.event.KeyEvent.VK_ENTER,0)==null,"plain Enter is preserved");
        check(Agent.commandFor(java.awt.event.KeyEvent.VK_F8,java.awt.event.InputEvent.CTRL_DOWN_MASK)==null,"modified F8 is preserved");
        SwingUtilities.invokeAndWait(() -> {
            Agent.ScrollContent content=new Agent.ScrollContent(new JPanel());
            JViewport viewport=new JViewport();viewport.setView(content);viewport.setSize(500,400);
            check(!content.getScrollableTracksViewportWidth(),"narrow window keeps horizontal scroll");
            check(!content.getScrollableTracksViewportHeight(),"short window keeps vertical scroll");
            viewport.setSize(1500,1000);check(content.getScrollableTracksViewportWidth(),"wide window expands content");
        });
        try(DirectoryStream<Path> stream=Files.newDirectoryStream(out,".imindmap-*")){check(!stream.iterator().hasNext(),"temporary PDFs cleaned after failures");}
        System.out.println("TOTAL "+checks+" checks; Java "+System.getProperty("java.version"));
        System.exit(0);
    }
}

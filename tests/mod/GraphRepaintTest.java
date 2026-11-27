package mod;

import com.mxgraph.mindmap.handler.ITargetHandler;
import com.mxgraph.mindmap.handler.mmITargetHandle;
import com.mxgraph.mindmap.handler.mmMindMapHandler;
import com.mxgraph.swing.mxGraphComponent;
import com.mxgraph.util.mxRectangle;
import com.mxgraph.view.mxCellState;
import com.mxgraph.view.mxGraph;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import javax.swing.SwingUtilities;
import sun.misc.Unsafe;

/** Exercises the installed repaint method with a cell state invalidated by graph layout. */
public final class GraphRepaintTest {
    public static void main(String[] args) throws Exception {
        boolean patched = Boolean.parseBoolean(args[0]);
        SwingUtilities.invokeAndWait(() -> {
            try {
                checkRepaint(patched);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        System.exit(0);
    }

    private static void checkRepaint(boolean patched) throws ReflectiveOperationException {
        // Supply just the graph and target geometry dependencies of the original repaint method.
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe) unsafeField.get(null);
        mmMindMapHandler handler = (mmMindMapHandler) unsafe.allocateInstance(mmMindMapHandler.class);
        mxGraph graph = new mxGraph();
        mxGraphComponent component = (mxGraphComponent) unsafe.allocateInstance(mxGraphComponent.class);
        setField(mxGraphComponent.class, component, "graph", graph);
        setField(mmMindMapHandler.class, handler, "graphComponent", component);
        mmITargetHandle target = (mmITargetHandle) Proxy.newProxyInstance(mmITargetHandle.class.getClassLoader(),
            new Class<?>[]{mmITargetHandle.class}, (proxy, method, arguments) -> 0);
        ITargetHandler handles = (ITargetHandler) Proxy.newProxyInstance(ITargetHandler.class.getClassLoader(),
            new Class<?>[]{ITargetHandler.class}, (proxy, method, arguments) -> target);
        setField(mmMindMapHandler.class, handler, "targetHandle", handles);

        Method repaint = mmMindMapHandler.class.getDeclaredMethod("b", mxCellState.class);
        repaint.setAccessible(true);
        mxCellState state = new mxCellState(graph.getView(), new Object(), null);
        state.setRect(40, 50, 80, 20);
        if (!patched) {
            try {
                repaint.invoke(handler, state);
                throw new AssertionError("The stock repaint should fail with a missing bounding box");
            } catch (InvocationTargetException error) {
                if (!(error.getCause() instanceof NullPointerException)) throw error;
                System.out.println("PASS reproduced the installed handler's NullPointerException, line " +
                    error.getCause().getStackTrace()[0].getLineNumber());
            }
            return;
        }

        Rectangle cell = new Rectangle(40, 50, 80, 20);
        mxRectangle rendered = new mxRectangle(35, 45, 90, 30);
        for (int count = 0; count < 500; count++) {
            state.setBoundingBox(null);
            if (!cell.equals(repaint.invoke(handler, state))) throw new AssertionError("Missing cell repaint area");
            state.setBoundingBox(rendered);
            if (!rendered.getRectangle().equals(repaint.invoke(handler, state))) throw new AssertionError("Rendered bounds changed");
        }
        System.out.println("PASS installed handler used valid repaint rectangles across 1000 alternating calls");
    }

    private static void setField(Class<?> owner, Object receiver, String name, Object value) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(receiver, value);
    }
}

package mod;

import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;

public final class MapCenteringTest {
    public static void main(String[] args) {
        Rectangle visible = new Rectangle(1000, 1000, 800, 600);
        check(!MapCentering.needsCentering(new Rectangle(1350, 1250, 100, 100), visible), "centred idea is left alone");
        check(!MapCentering.needsCentering(new Rectangle(1500, 1350, 100, 100), visible), "idea near the middle is left alone");
        check(MapCentering.needsCentering(new Rectangle(3000, 3000, 100, 100), visible), "idea off screen is centred");
        check(MapCentering.needsCentering(new Rectangle(1010, 1010, 40, 40), visible), "idea in a corner is centred");

        Point p = MapCentering.centredPosition(new Rectangle(2950, 2950, 100, 100), new Dimension(800, 600), new Dimension(6000, 6000));
        check(p.equals(new Point(2600, 2700)), "idea placed in the middle of the viewport: " + p);
        p = MapCentering.centredPosition(new Rectangle(10, 10, 20, 20), new Dimension(800, 600), new Dimension(6000, 6000));
        check(p.equals(new Point(0, 0)), "position clamped at the start: " + p);
        p = MapCentering.centredPosition(new Rectangle(5990, 5990, 10, 10), new Dimension(800, 600), new Dimension(6000, 6000));
        check(p.equals(new Point(5200, 5400)), "position clamped at the end: " + p);
        System.out.println("PASS map centering decisions");
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}

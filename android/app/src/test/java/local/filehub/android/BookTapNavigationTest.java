package local.filehub.android;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BookTapNavigationTest {
    @Test public void leftToRightUsesOuterThirdsForPreviousAndNext() {
        assertEquals(-1, BookTapNavigation.pageDelta(.1, false));
        assertEquals(1, BookTapNavigation.pageDelta(.9, false));
    }
    @Test public void rightToLeftReversesThePhysicalTapSides() {
        assertEquals(1, BookTapNavigation.pageDelta(.1, true));
        assertEquals(-1, BookTapNavigation.pageDelta(.9, true));
    }
    @Test public void middleThirdLeavesReaderControlsAvailable() {
        for (boolean rtl : new boolean[]{true, false}) {
            assertEquals(0, BookTapNavigation.pageDelta(1d / 3, rtl));
            assertEquals(0, BookTapNavigation.pageDelta(.5, rtl));
            assertEquals(0, BookTapNavigation.pageDelta(2d / 3, rtl));
        }
    }
    @Test public void invalidCoordinatesCannotTurnAPage() {
        for (double x : new double[]{-.01, 1.01, Double.NaN, Double.POSITIVE_INFINITY})
            assertEquals(0, BookTapNavigation.pageDelta(x, false));
    }
}

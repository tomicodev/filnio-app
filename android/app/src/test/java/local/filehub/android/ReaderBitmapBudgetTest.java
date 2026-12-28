package local.filehub.android;

import org.junit.Test;
import static org.junit.Assert.*;

public final class ReaderBitmapBudgetTest {
    @Test public void portraitScansRespectTheFivePageMemoryBudget(){
        long pixels=3_000_000;int sample=ReaderBitmapBudget.sample(4000,6000,pixels,2560);
        assertTrue((long)(4000/sample)*(6000/sample)<=pixels);assertTrue(6000/sample<=2560);
    }
    @Test public void veryTallPdfCannotAllocateAnUnboundedBitmap(){
        int[] size=ReaderBitmapBudget.renderSize(2160,100_000,3_000_000,2560);
        assertTrue((long)size[0]*size[1]<=3_000_000);assertTrue(size[1]<=2560);assertTrue(size[0]>0);
    }
    @Test public void smallPagesKeepTheirResolution(){assertEquals(1,ReaderBitmapBudget.sample(800,1200,3_000_000,2560));}
}

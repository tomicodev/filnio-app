package local.filehub.android;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class NaturalNameOrderTest {
    @Test
    public void numericRunsUseTheirValueInsteadOfTextOrder() {
        List<String> names = new ArrayList<>(Arrays.asList("10", "2", "20", "1", "0"));
        names.sort(NaturalNameOrder::compare);
        assertEquals(Arrays.asList("0", "1", "2", "10", "20"), names);
    }

    @Test
    public void namesWithPrefixesAndJapaneseTextSortNaturally() {
        List<String> names = new ArrayList<>(Arrays.asList("旅10.png", "旅2.png", "旅1.png"));
        names.sort(NaturalNameOrder::compare);
        assertEquals(Arrays.asList("旅1.png", "旅2.png", "旅10.png"), names);
        names.sort(Collections.reverseOrder(NaturalNameOrder::compare));
        assertEquals(Arrays.asList("旅10.png", "旅2.png", "旅1.png"), names);
    }

    @Test
    public void leadingZeroesAreStableAndLargeNumbersDoNotOverflow() {
        List<String> names = new ArrayList<>(Arrays.asList("item001", "item10", "item01", "item1", "item999999999999999999999"));
        names.sort(NaturalNameOrder::compare);
        assertEquals(Arrays.asList("item1", "item01", "item001", "item10", "item999999999999999999999"), names);
    }

    @Test
    public void fullWidthDigitsAlsoSortByNumericValue() {
        List<String> names = new ArrayList<>(Arrays.asList("項目１０", "項目２", "項目１"));
        names.sort(NaturalNameOrder::compare);
        assertEquals(Arrays.asList("項目１", "項目２", "項目１０"), names);
    }
}

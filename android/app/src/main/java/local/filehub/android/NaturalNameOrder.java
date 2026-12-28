package local.filehub.android;

final class NaturalNameOrder {
    private NaturalNameOrder() {}

    static int compare(String left, String right) {
        int i = 0;
        int j = 0;
        while (i < left.length() && j < right.length()) {
            int a = left.codePointAt(i);
            int b = right.codePointAt(j);
            if (Character.digit(a, 10) >= 0 && Character.digit(b, 10) >= 0) {
                int endA = digitRunEnd(left, i);
                int endB = digitRunEnd(right, j);
                int significantA = skipZeroes(left, i, endA);
                int significantB = skipZeroes(right, j, endB);
                int digitsA = left.codePointCount(significantA, endA);
                int digitsB = right.codePointCount(significantB, endB);
                if (digitsA != digitsB) return Integer.compare(digitsA, digitsB);
                int p = significantA;
                int q = significantB;
                while (p < endA) {
                    int digitA = Character.digit(left.codePointAt(p), 10);
                    int digitB = Character.digit(right.codePointAt(q), 10);
                    if (digitA != digitB) return Integer.compare(digitA, digitB);
                    p += Character.charCount(left.codePointAt(p));
                    q += Character.charCount(right.codePointAt(q));
                }
                int runA = left.codePointCount(i, endA);
                int runB = right.codePointCount(j, endB);
                if (runA != runB) return Integer.compare(runA, runB);
                i = endA;
                j = endB;
                continue;
            }
            int foldedA = Character.toLowerCase(a);
            int foldedB = Character.toLowerCase(b);
            if (foldedA != foldedB) return Integer.compare(foldedA, foldedB);
            i += Character.charCount(a);
            j += Character.charCount(b);
        }
        return Integer.compare(left.length() - i, right.length() - j);
    }

    private static int digitRunEnd(String value, int start) {
        int end = start;
        while (end < value.length()) {
            int codePoint = value.codePointAt(end);
            if (Character.digit(codePoint, 10) < 0) break;
            end += Character.charCount(codePoint);
        }
        return end;
    }

    private static int skipZeroes(String value, int start, int end) {
        int index = start;
        while (index < end) {
            int codePoint = value.codePointAt(index);
            if (Character.digit(codePoint, 10) != 0) break;
            index += Character.charCount(codePoint);
        }
        return index;
    }
}

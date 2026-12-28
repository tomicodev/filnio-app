package local.filehub.android;

/** Reading-order page offset; the middle third remains available for reader controls. */
final class BookTapNavigation {
    static int pageDelta(double xFraction, boolean rtl) {
        if (!Double.isFinite(xFraction) || xFraction < 0 || xFraction > 1) return 0;
        int direction = xFraction < 1d / 3 ? -1 : xFraction > 2d / 3 ? 1 : 0;
        return rtl ? -direction : direction;
    }
}

package local.filehub.android;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;

import java.util.Locale;

final class Ui {
    static final int PRIMARY = 1;
    static final int SECONDARY = 2;
    static final int BACKGROUND = 3;
    static final int SURFACE = 4;
    static final int SURFACE_VARIANT = 5;
    static final int ON_SURFACE = 6;
    static final int ON_SURFACE_VARIANT = 7;
    static final int OUTLINE = 8;
    static final int ERROR = 9;
    static final int SCRIM = 10;

    private Ui() {
    }

    static boolean dark(Context context) {
        if (context == null) return false;
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    static int color(Context context, int token) {
        boolean dark = dark(context);
        switch (token) {
            case PRIMARY: return dark ? Color.rgb(112, 190, 255) : Color.rgb(22, 103, 239);
            case SECONDARY: return dark ? Color.rgb(164, 218, 255) : Color.rgb(49, 157, 241);
            case BACKGROUND: return dark ? Color.rgb(16, 18, 20) : Color.rgb(247, 248, 250);
            case SURFACE: return dark ? Color.rgb(26, 29, 33) : Color.WHITE;
            case SURFACE_VARIANT: return dark ? Color.rgb(35, 39, 44) : Color.rgb(238, 240, 244);
            case ON_SURFACE: return dark ? Color.rgb(227, 229, 232) : Color.rgb(26, 28, 30);
            case ON_SURFACE_VARIANT: return dark ? Color.rgb(154, 160, 166) : Color.rgb(95, 99, 104);
            case OUTLINE: return dark ? Color.rgb(60, 64, 67) : Color.rgb(218, 220, 224);
            case ERROR: return dark ? Color.rgb(248, 113, 113) : Color.rgb(220, 38, 38);
            case SCRIM: return Color.argb(153, 0, 0, 0);
            default: return dark ? Color.rgb(26, 29, 33) : Color.WHITE;
        }
    }

    static int spacing(Context context, int units) {
        return dp(context, units);
    }

    static int radiusSmall(Context context) {
        return dp(context, 8);
    }

    static int radiusCard(Context context) {
        return dp(context, 12);
    }

    static int radiusSheet(Context context) {
        return dp(context, 16);
    }

    static int radiusPill(Context context) {
        return dp(context, 28);
    }

    static int minTouch(Context context) {
        return dp(context, 48);
    }

    static int kindColor(Context context, String kind) {
        String value = kind == null ? "" : kind.toLowerCase(Locale.ROOT);
        if (value.contains("image") || value.contains("photo")) return dark(context) ? Color.rgb(74, 222, 128) : Color.rgb(22, 163, 74);
        if (value.contains("video") || value.contains("movie")) return dark(context) ? Color.rgb(196, 181, 253) : Color.rgb(124, 58, 237);
        if (value.contains("audio") || value.contains("music")) return dark(context) ? Color.rgb(251, 191, 36) : Color.rgb(217, 119, 6);
        if (value.contains("document") || value.contains("pdf") || value.contains("text")) return dark(context) ? Color.rgb(96, 165, 250) : Color.rgb(37, 99, 235);
        if (value.contains("remote") || value.contains("server") || value.contains("sftp")) return color(context, PRIMARY);
        if (value.contains("lifeos") || value.contains("cloud")) return color(context, SECONDARY);
        return color(context, ON_SURFACE_VARIANT);
    }

    static void applySystemBars(Activity activity) {
        Window window = activity.getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        }
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(color(activity, BACKGROUND));
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        int flags = window.getDecorView().getSystemUiVisibility();
        if (!dark(activity)) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!dark(activity)) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}

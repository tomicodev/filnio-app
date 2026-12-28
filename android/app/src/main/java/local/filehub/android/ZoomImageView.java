package local.filehub.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;
import android.widget.ImageView;

final class ZoomImageView extends ImageView {
    private final Matrix viewMatrix = new Matrix();
    private final float[] matrixValues = new float[9];
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private float fitScale = 1f;
    private boolean releasedToParent = false;
    private final float touchSlop;
    private final float swipeDismissStart;
    private final float swipeDismissCommit;
    private float downX;
    private float downY;
    private boolean movedSinceDown;
    private boolean swipeDownDismiss;
    private boolean horizontalPageGesture;
    Runnable onSingleTap;
    java.util.function.DoublePredicate onPageTap;
    Runnable onSwipeDown;

    ZoomImageView(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        setBackgroundColor(Color.BLACK);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        float density = getResources().getDisplayMetrics().density;
        swipeDismissStart = 112f * density;
        swipeDismissCommit = 168f * density;
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                if (getDrawable() == null) return false;
                float scale = currentScale();
                float target = Math.max(fitScale, Math.min(fitScale * 6f, scale * detector.getScaleFactor()));
                float factor = target / scale;
                viewMatrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                clampTranslation();
                setImageMatrix(viewMatrix);
                return true;
            }
        });
        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!zoomed() && getWidth() > 0 && onPageTap != null && onPageTap.test(e.getX() / getWidth())) return true;
                if (onSingleTap != null) onSingleTap.run();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (getDrawable() == null) return true;
                if (zoomed()) {
                    resetToFit();
                } else {
                    float factor = fitScale * 2.5f / currentScale();
                    viewMatrix.postScale(factor, factor, e.getX(), e.getY());
                    clampTranslation();
                    setImageMatrix(viewMatrix);
                }
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                if (!zoomed() || getDrawable() == null) return false;
                viewMatrix.postTranslate(-distanceX, -distanceY);
                int edges = clampTranslation();
                setImageMatrix(viewMatrix);
                boolean releaseToPager = (distanceX > 0 && (edges & 2) != 0) || (distanceX < 0 && (edges & 1) != 0);
                if (releaseToPager && Math.abs(distanceX) > Math.abs(distanceY) && getParent() != null) {
                    releasedToParent = true;
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            }
        });
    }

    void setBitmapFit(Bitmap bitmap) {
        setImageBitmap(bitmap);
        resetToFit();
    }

    boolean zoomed() {
        return getDrawable() != null && currentScale() > fitScale * 1.03f;
    }

    private float currentScale() {
        viewMatrix.getValues(matrixValues);
        return matrixValues[Matrix.MSCALE_X];
    }

    private void resetToFit() {
        Drawable drawable = getDrawable();
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        if (drawable == null || viewWidth == 0 || viewHeight == 0) return;
        float drawableWidth = drawable.getIntrinsicWidth();
        float drawableHeight = drawable.getIntrinsicHeight();
        if (drawableWidth <= 0 || drawableHeight <= 0) return;
        fitScale = Math.min(viewWidth / drawableWidth, viewHeight / drawableHeight);
        viewMatrix.reset();
        viewMatrix.postScale(fitScale, fitScale);
        viewMatrix.postTranslate((viewWidth - drawableWidth * fitScale) / 2f, (viewHeight - drawableHeight * fitScale) / 2f);
        setImageMatrix(viewMatrix);
    }

    private int clampTranslation() {
        Drawable drawable = getDrawable();
        if (drawable == null) return 3;
        RectF rect = new RectF(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
        viewMatrix.mapRect(rect);
        int viewWidth = getWidth();
        int viewHeight = getHeight();
        float dx = 0f;
        float dy = 0f;
        if (rect.width() <= viewWidth) dx = (viewWidth - rect.width()) / 2f - rect.left;
        else if (rect.left > 0) dx = -rect.left;
        else if (rect.right < viewWidth) dx = viewWidth - rect.right;
        if (rect.height() <= viewHeight) dy = (viewHeight - rect.height()) / 2f - rect.top;
        else if (rect.top > 0) dy = -rect.top;
        else if (rect.bottom < viewHeight) dy = viewHeight - rect.bottom;
        viewMatrix.postTranslate(dx, dy);
        rect.offset(dx, dy);
        int edges = 0;
        if (rect.left >= -0.5f) edges |= 1;
        if (rect.right <= viewWidth + 0.5f) edges |= 2;
        return edges;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        resetToFit();
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            releasedToParent = false;
            swipeDownDismiss = false;
            horizontalPageGesture = false;
            movedSinceDown = false;
            downX = event.getX();
            downY = event.getY();
        }
        if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1 && !zoomed() && onSwipeDown != null) {
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            float absDx = Math.abs(dx);
            float absDy = Math.abs(dy);
            if (absDx > touchSlop || absDy > touchSlop) movedSinceDown = true;
            if (!swipeDownDismiss && absDx > touchSlop * 1.25f && absDx >= absDy) {
                horizontalPageGesture = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return false;
            }
            if (!horizontalPageGesture && dy > swipeDismissStart * 1.25f && absDy > absDx * 3.0f) {
                swipeDownDismiss = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
        }
        if (action == MotionEvent.ACTION_UP && !movedSinceDown && !swipeDownDismiss && !scaleDetector.isInProgress()) {
            performClick();
        }
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && swipeDownDismiss) {
            float totalDx = event.getX() - downX;
            float totalDy = event.getY() - downY;
            boolean deliberateVertical = totalDy > swipeDismissCommit * 1.15f && Math.abs(totalDy) > Math.abs(totalDx) * 3.0f;
            swipeDownDismiss = false;
            if (deliberateVertical && onSwipeDown != null) onSwipeDown.run();
            return true;
        }
        if (!releasedToParent && getParent() != null && (event.getPointerCount() > 1 || zoomed())) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        scaleDetector.onTouchEvent(event);
        gestureDetector.onTouchEvent(event);
        return true;
    }
}

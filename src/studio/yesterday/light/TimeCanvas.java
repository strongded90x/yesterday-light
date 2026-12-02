package studio.yesterday.light;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.Arrays;

final class TimeCanvas extends View {
    interface Listener {
        void timeChanged(long available, long brushAge);
        void editingChanged(boolean edited);
    }

    private static final int PEACH = 0xffefbb97;
    private final History history = new History();
    private final Bitmap[] frames = new Bitmap[History.CAPACITY];
    private final Paint imagePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint overlay = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PorterDuffXfermode eraseMode = new PorterDuffXfermode(PorterDuff.Mode.DST_OUT);
    private final Path clip = new Path();
    private final Matrix transform = new Matrix();
    private final DemoScene demoScene = new DemoScene();
    private final Listener listener;
    private final float dp;
    private Bitmap live;
    private Canvas livePaper;
    private Bitmap edits;
    private Canvas editPaper;
    private boolean demo;
    private boolean erasing;
    private boolean edited;
    private int delayMs = 2000;
    private int finger = -1;
    private float lastX;
    private float lastY;
    private long settled;
    private float scale = 1;
    private float offsetX;
    private float offsetY;

    TimeCanvas(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        dp = getResources().getDisplayMetrics().density;
        setContentDescription("Кадр. Проведите по изображению, чтобы вернуть прошлое.");
    }

    void reset(boolean demo) {
        finger = -1;
        releaseParent();
        this.demo = demo;
        live = null;
        livePaper = null;
        edits = null;
        editPaper = null;
        Arrays.fill(frames, null);
        history.clear();
        setEdited(false);
        listener.timeChanged(0, -1);
        invalidate();
    }

    void accept(int[] pixels, int width, int height, long now) {
        if (demo) return;
        prepare(width, height);
        live.setPixels(pixels, 0, width, 0, 0, width, height);
        archive(now);
        invalidate();
    }

    void setDelay(int milliseconds) {
        delayMs = milliseconds;
        invalidate();
    }

    void setErasing(boolean erasing) {
        this.erasing = erasing;
        invalidate();
    }

    void clearEdits() {
        if (edits != null) edits.eraseColor(Color.TRANSPARENT);
        setEdited(false);
        invalidate();
    }

    private void setEdited(boolean value) {
        if (edited != value) {
            edited = value;
            listener.editingChanged(value);
        }
    }

    private void prepare(int width, int height) {
        if (live != null && live.getWidth() == width && live.getHeight() == height) return;
        history.clear();
        Arrays.fill(frames, null);
        setEdited(false);
        live = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        live.setHasAlpha(false);
        livePaper = new Canvas(live);
        edits = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        editPaper = new Canvas(edits);
        updateTransform(getWidth(), getHeight());
    }

    private void archive(long now) {
        int slot = history.add(now);
        if (slot < 0) return;
        if (frames[slot] == null) {
            frames[slot] = Bitmap.createBitmap(live.getWidth(), live.getHeight(), Bitmap.Config.RGB_565);
        }
        new Canvas(frames[slot]).drawBitmap(live, 0, 0, imagePaint);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        clip.reset();
        clip.addRoundRect(new RectF(0, 0, width, height), dp * 21, dp * 21, Path.Direction.CW);
        updateTransform(width, height);
    }

    private void updateTransform(int width, int height) {
        if (live == null || width == 0 || height == 0) return;
        scale = Math.max((float) width / live.getWidth(), (float) height / live.getHeight());
        offsetX = (width - live.getWidth() * scale) / 2;
        offsetY = (height - live.getHeight() * scale) / 2;
        transform.setScale(scale, scale);
        transform.postTranslate(offsetX, offsetY);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = SystemClock.elapsedRealtime();
        if (demo) {
            prepare(DemoScene.WIDTH, DemoScene.HEIGHT);
            demoScene.draw(livePaper, now);
            archive(now);
            postInvalidateDelayed(33);
        }
        long age = -1;
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawColor(0xff1c2530);
        if (live != null) {
            canvas.save();
            canvas.concat(transform);
            canvas.drawBitmap(live, 0, 0, imagePaint);
            canvas.drawBitmap(edits, 0, 0, imagePaint);
            if (finger != -1 && !erasing) {
                int slot = currentSlot(now);
                if (slot >= 0) {
                    age = now - history.time(slot);
                    dab(canvas, lastX, lastY, slot);
                }
            }
            canvas.restore();
            if (finger != -1) {
                float x = lastX * scale + offsetX;
                float y = lastY * scale + offsetY;
                overlay.setColor(erasing ? Color.WHITE : PEACH);
                overlay.setStyle(Paint.Style.STROKE);
                overlay.setStrokeWidth(dp);
                canvas.drawCircle(x, y, radius() * scale, overlay);
                overlay.setStyle(Paint.Style.FILL);
                canvas.drawCircle(x, y, 2 * dp, overlay);
            }
        }
        canvas.restore();
        listener.timeChanged(history.available(now), age);
    }

    private float radius() {
        return (erasing ? 42 : 36) * dp / scale;
    }

    private int currentSlot(long now) {
        return history.find(History.heldTarget(settled, now, delayMs), now);
    }

    private void dab(Canvas canvas, float x, float y, int slot) {
        float radius = radius();
        Shader feather = new RadialGradient(x, y, radius, new int[]{Color.WHITE, Color.WHITE, Color.TRANSPARENT},
            new float[]{0, .68f, 1}, Shader.TileMode.CLAMP);
        if (erasing) {
            brush.setShader(feather);
            brush.setXfermode(eraseMode);
        } else {
            if (slot < 0) return;
            Shader image = new BitmapShader(frames[slot], Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            brush.setShader(new ComposeShader(image, feather, PorterDuff.Mode.DST_IN));
        }
        canvas.drawCircle(x, y, radius, brush);
        brush.setShader(null);
        brush.setXfermode(null);
    }

    private void commit(float x, float y, int slot) {
        if (erasing || slot >= 0) {
            dab(editPaper, x, y, slot);
            if (!erasing) setEdited(true);
        }
    }

    private void move(float x, float y, long now) {
        float dx = x - lastX;
        float dy = y - lastY;
        float distance = (float) Math.hypot(dx, dy);
        if (distance < 5 * dp / scale) return;
        int steps = Math.max(1, (int) Math.ceil(distance / (radius() * .25f)));
        int from = currentSlot(now);
        int to = history.find(now - delayMs, now);
        for (int step = 0; step <= steps; step++) {
            float t = (float) step / steps;
            commit(lastX + dx * t, lastY + dy * t, step == 0 ? from : to);
        }
        lastX = x;
        lastY = y;
        settled = now;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (live == null) return false;
        long now = SystemClock.elapsedRealtime();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                finger = event.getPointerId(0);
                lastX = (event.getX() - offsetX) / scale;
                lastY = (event.getY() - offsetY) / scale;
                settled = now;
                if (erasing) commit(lastX, lastY, -1);
                break;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(finger);
                if (index >= 0) move((event.getX(index) - offsetX) / scale, (event.getY(index) - offsetY) / scale, now);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) == finger) {
                    commit(lastX, lastY, currentSlot(now));
                    finger = -1;
                    releaseParent();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                finger = -1;
                releaseParent();
                break;
            default:
                return true;
        }
        invalidate();
        return true;
    }

    private void releaseParent() {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
    }
}

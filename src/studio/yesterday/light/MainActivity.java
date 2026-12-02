package studio.yesterday.light;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

public final class MainActivity extends Activity implements TimeCanvas.Listener, CameraFeed.Listener {
    private static final int BACKGROUND = 0xff15181d;
    private static final int CREAM = 0xfff7e7d2;
    private static final int MUTED = 0xffb9b9ba;
    private static final int PEACH = 0xffefbb97;
    private static final int PANEL = 0xff262a30;
    private static final int CAMERA_PERMISSION = 1;
    private TimeCanvas scene;
    private CameraFeed camera;
    private TextView source;
    private TextView ageLabel;
    private TextView empty;
    private Button switcher;
    private Button erase;
    private Button clear;
    private boolean foreground;
    private boolean cameraMode;
    private boolean erasing;
    private int delay = 2000;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarContrastEnforced(false);
        getWindow().setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        camera = new CameraFeed(this, this);
        makeScreen();
    }

    private void makeScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = column();
        scroll.addView(page);
        page.setOnApplyWindowInsetsListener((view, insets) -> {
            var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(dp(22) + safe.left, dp(12) + safe.top, dp(22) + safe.right, dp(10) + safe.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(scroll);

        LinearLayout top = row();
        TextView brand = text("◐  КАМЕРА ВРЕМЕНИ", 11, PEACH, Typeface.MONOSPACE);
        brand.setLetterSpacing(.08f);
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        switcher = button("Камера", BACKGROUND, PEACH);
        switcher.setOnClickListener(view -> changeSource());
        top.addView(switcher, new LinearLayout.LayoutParams(-2, dp(48)));
        page.addView(top);

        TextView title = text("Вчерашний свет", 43, CREAM, Typeface.create("serif", Typeface.NORMAL));
        title.setAutoSizeTextTypeUniformWithConfiguration(25, 43, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        title.setMaxLines(1);
        title.setLetterSpacing(-.047f);
        title.setAccessibilityHeading(true);
        page.addView(title, new LinearLayout.LayoutParams(-1, dp(57)));
        TextView instruction = text("Мазок возвращает прошлое. Удержание — ещё глубже.", 14, MUTED, Typeface.DEFAULT);
        add(page, instruction, -2, 1, 13);

        FrameLayout stage = new FrameLayout(this);
        scene = new TimeCanvas(this, this);
        stage.addView(scene, new FrameLayout.LayoutParams(-1, -1));
        source = text("◉  ДЕМО", 10, CREAM, Typeface.MONOSPACE);
        source.setLetterSpacing(.08f);
        source.setPadding(dp(10), dp(8), dp(10), dp(8));
        source.setBackground(surface(0xdd15181d, 0, 11));
        FrameLayout.LayoutParams badge = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        badge.setMargins(dp(13), dp(13), dp(13), 0);
        stage.addView(source, badge);
        empty = text("", 15, CREAM, Typeface.DEFAULT);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(25), 0, dp(25), 0);
        stage.addView(empty, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        empty.setVisibility(View.GONE);
        page.addView(stage, new LinearLayout.LayoutParams(-1, dp(230), 1));

        LinearLayout offset = row();
        TextView offsetTitle = text("Глубина мазка", 14, CREAM, Typeface.DEFAULT);
        offset.addView(offsetTitle, new LinearLayout.LayoutParams(0, -2, 1));
        ageLabel = text("", 13, PEACH, Typeface.MONOSPACE);
        offset.addView(ageLabel, new LinearLayout.LayoutParams(-2, -2));
        add(page, offset, -2, 15, 0);

        SeekBar depth = new SeekBar(this);
        depth.setMax(15);
        depth.setProgress(3);
        depth.setProgressTintList(ColorStateList.valueOf(PEACH));
        depth.setProgressBackgroundTintList(ColorStateList.valueOf(0xff56585b));
        depth.setThumbTintList(ColorStateList.valueOf(PEACH));
        depth.setContentDescription("Глубина мазка, полсекунды — восемь секунд");
        depth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                delay = 500 + 500 * value;
                scene.setDelay(delay);
                bar.setStateDescription(formatAge(delay));
                timeChanged(0, -1);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        depth.setStateDescription(formatAge(delay));
        add(page, depth, dp(36), 0, 5);

        LinearLayout actions = row();
        erase = button("Ластик", CREAM, PANEL);
        clear = button("Очистить", CREAM, PANEL);
        clear.setEnabled(false);
        erase.setOnClickListener(view -> setErasing(!erasing));
        clear.setOnClickListener(view -> {
            scene.clearEdits();
            setErasing(false);
        });
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, dp(48), 1);
        first.rightMargin = dp(10);
        actions.addView(erase, first);
        actions.addView(clear, new LinearLayout.LayoutParams(0, dp(48), 1));
        page.addView(actions);
    }

    private void changeSource() {
        if (cameraMode) {
            cameraMode = false;
            startSource();
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            cameraMode = true;
            startSource();
        } else if (getPreferences(MODE_PRIVATE).getBoolean("denied", false) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION);
        }
    }

    private void startSource() {
        camera.stop();
        setErasing(false);
        scene.reset(!cameraMode);
        switcher.setText(cameraMode ? "Демо" : "Камера");
        if (!cameraMode) {
            updateSource("◉  ДЕМО");
            empty.setVisibility(View.GONE);
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraMode = false;
            startSource();
            return;
        }
        updateSource("◉  КАМЕРА");
        empty.setText("Открываю камеру…");
        empty.setVisibility(View.VISIBLE);
        int degrees = switch (getDisplay().getRotation()) {
            case Surface.ROTATION_90 -> 90;
            case Surface.ROTATION_180 -> 180;
            case Surface.ROTATION_270 -> 270;
            default -> 0;
        };
        camera.start(degrees);
    }

    @Override public void frame(int[] pixels, int width, int height, long time) {
        if (!foreground || !cameraMode) return;
        if (empty.getVisibility() != View.GONE) empty.setVisibility(View.GONE);
        scene.accept(pixels, width, height, time);
    }

    @Override public void unavailable() {
        if (foreground && cameraMode) {
            scene.reset(false);
            empty.setText("Камера недоступна. Можно вернуться в демо.");
            empty.setVisibility(View.VISIBLE);
        }
    }

    @Override public void timeChanged(long available, long brushAge) {
        String age = formatAge(brushAge >= 0 ? brushAge : delay);
        put(ageLabel, age);
        if (available >= 7800) {
            updateSource(cameraMode ? "◉  КАМЕРА  ·  8 С" : "◉  ДЕМО  ·  8 С");
        } else if (available > 0) {
            updateSource((cameraMode ? "◉  КАМЕРА  ·  " : "◉  ДЕМО  ·  ") + available / 1000 + " / 8 С");
        }
    }

    @Override public void editingChanged(boolean edited) {
        clear.setEnabled(edited);
    }

    private void setErasing(boolean value) {
        erasing = value;
        scene.setErasing(value);
        erase.setSelected(value);
        erase.setStateDescription(value ? "Включён" : "Выключен");
        style(erase, value ? BACKGROUND : CREAM, value ? PEACH : PANEL);
    }

    private void updateSource(String value) {
        put(source, value);
    }

    private void put(TextView view, String value) {
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    private String formatAge(long milliseconds) {
        if (milliseconds % 1000 == 0) return "−" + milliseconds / 1000 + " с";
        return String.format(Locale.forLanguageTag("ru"), "−%.1f с", milliseconds / 1000f);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != CAMERA_PERMISSION || results.length == 0) return;
        cameraMode = results[0] == PackageManager.PERMISSION_GRANTED;
        if (!cameraMode) getPreferences(MODE_PRIVATE).edit().putBoolean("denied", true).apply();
        if (foreground) startSource();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        startSource();
    }

    @Override protected void onPause() {
        foreground = false;
        camera.stop();
        scene.reset(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        camera.dispose();
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private void add(LinearLayout parent, View view, int height, int top, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
        params.topMargin = dp(top);
        params.bottomMargin = dp(bottom);
        parent.addView(view, params);
    }

    private TextView text(String value, int size, int ink, Typeface font) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(ink);
        view.setTypeface(font);
        view.setIncludeFontPadding(false);
        return view;
    }

    private Button button(String label, int ink, int color) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(15), 0, dp(15), 0);
        button.setStateListAnimator(null);
        style(button, ink, color);
        return button;
    }

    private void style(Button button, int ink, int color) {
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
            new int[]{0xff818284, ink}));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40ffffff),
            surface(color, color == PANEL ? 0xff3d4248 : 0, 14), null));
    }

    private GradientDrawable surface(int fill, int stroke, int round) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(round));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }
}

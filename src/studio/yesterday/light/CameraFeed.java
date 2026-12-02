package studio.yesterday.light;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

final class CameraFeed {
    interface Listener {
        void frame(int[] pixels, int width, int height, long time);
        void unavailable();
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("yesterday-camera");
    private final Handler worker;
    private final CameraManager manager;
    private final Listener listener;
    private final AtomicBoolean pending = new AtomicBoolean();
    private volatile int generation;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private final byte[][] planes = new byte[3][];
    private int[] pixels;
    private long lastFrame;

    CameraFeed(Context context, Listener listener) {
        this.listener = listener;
        manager = context.getSystemService(CameraManager.class);
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    void start(int displayRotation) {
        int id = ++generation;
        worker.post(() -> open(id, displayRotation));
    }

    void stop() {
        generation++;
        worker.post(this::close);
    }

    void dispose() {
        stop();
        thread.quitSafely();
    }

    @SuppressLint("MissingPermission")
    private void open(int id, int displayRotation) {
        close();
        if (id != generation) return;
        try {
            String back = null;
            CameraCharacteristics info = null;
            for (String candidate : manager.getCameraIdList()) {
                CameraCharacteristics details = manager.getCameraCharacteristics(candidate);
                Integer facing = details.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    back = candidate;
                    info = details;
                    break;
                }
            }
            if (back == null) {
                failed(id);
                return;
            }
            StreamConfigurationMap map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            Size[] sizes = map == null ? null : map.getOutputSizes(ImageFormat.YUV_420_888);
            if (sizes == null || sizes.length == 0) {
                failed(id);
                return;
            }
            Size size = Arrays.stream(sizes)
                .min(Comparator.comparingInt(s -> Math.abs(s.getWidth() - 480) + Math.abs(s.getHeight() - 360)))
                .orElseThrow();
            Integer orientation = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
            int rotation = ((orientation == null ? 90 : orientation) - displayRotation + 360) % 360;
            int[] focus = info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
            boolean autofocus = focus != null && Arrays.stream(focus)
                .anyMatch(mode -> mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            reader.setOnImageAvailableListener(source -> read(source, id, rotation), worker);
            manager.openCamera(back, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) {
                    if (id != generation) {
                        device.close();
                        return;
                    }
                    camera = device;
                    configure(device, id, autofocus);
                }

                @Override public void onDisconnected(CameraDevice device) {
                    device.close();
                    failed(id);
                }

                @Override public void onError(CameraDevice device, int error) {
                    device.close();
                    failed(id);
                }
            }, worker);
        } catch (CameraAccessException | RuntimeException unavailable) {
            failed(id);
        }
    }

    private void configure(CameraDevice device, int id, boolean autofocus) {
        try {
            var surface = reader.getSurface();
            CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            if (autofocus) request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            device.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                List.of(new OutputConfiguration(surface)), worker::post, new CameraCaptureSession.StateCallback() {
                    @Override public void onConfigured(CameraCaptureSession configured) {
                        if (id != generation) {
                            configured.close();
                            return;
                        }
                        session = configured;
                        try {
                            configured.setRepeatingRequest(request.build(), null, worker);
                        } catch (CameraAccessException | RuntimeException unavailable) {
                            failed(id);
                        }
                    }

                    @Override public void onConfigureFailed(CameraCaptureSession configured) {
                        configured.close();
                        failed(id);
                    }
                }));
        } catch (CameraAccessException | RuntimeException unavailable) {
            failed(id);
        }
    }

    private void read(ImageReader source, int id, int rotation) {
        if (id != generation || source != reader) return;
        boolean ownsBuffer = false;
        try (Image image = source.acquireLatestImage()) {
            long now = SystemClock.elapsedRealtime();
            if (image == null || now - lastFrame < 38 || !pending.compareAndSet(false, true)) return;
            ownsBuffer = true;
            lastFrame = now;
            // Decimate very large camera streams before adding them to the in-memory history.
            int scale = Math.max(1, (Math.max(image.getWidth(), image.getHeight()) + 639) / 640);
            int width = image.getWidth() / scale;
            int height = image.getHeight() / scale;
            convert(image.getPlanes(), width, height, rotation, scale);
            int[] frame = pixels;
            boolean turned = rotation == 90 || rotation == 270;
            ui.post(() -> {
                try {
                    if (generation == id) listener.frame(frame, turned ? height : width, turned ? width : height, now);
                } finally {
                    pending.set(false);
                }
            });
            ownsBuffer = false;
        } catch (RuntimeException unavailable) {
            failed(id);
        } finally {
            if (ownsBuffer) pending.set(false);
        }
    }

    private void convert(Image.Plane[] source, int width, int height, int rotation, int scale) {
        if (pixels == null || pixels.length != width * height) pixels = new int[width * height];
        for (int i = 0; i < planes.length; i++) {
            ByteBuffer buffer = source[i].getBuffer();
            int bytes = buffer.remaining();
            if (planes[i] == null || planes[i].length < bytes) planes[i] = new byte[bytes];
            buffer.get(planes[i], 0, bytes);
        }
        int yStride = source[0].getRowStride();
        int uStride = source[1].getRowStride();
        int vStride = source[2].getRowStride();
        int uStep = source[1].getPixelStride();
        int vStep = source[2].getPixelStride();
        for (int y = 0; y < height; y++) {
            int ys = y * scale;
            int yBase = ys * yStride;
            int uBase = ys / 2 * uStride;
            int vBase = ys / 2 * vStride;
            for (int x = 0; x < width; x++) {
                int xs = x * scale;
                int luma = 298 * Math.max(0, (planes[0][yBase + xs] & 255) - 16);
                int u = (planes[1][uBase + xs / 2 * uStep] & 255) - 128;
                int v = (planes[2][vBase + xs / 2 * vStep] & 255) - 128;
                int r = channel(luma + 409 * v);
                int g = channel(luma - 100 * u - 208 * v);
                int b = channel(luma + 516 * u);
                int pixel = switch (rotation) {
                    case 90 -> x * height + height - 1 - y;
                    case 180 -> (height - 1 - y) * width + width - 1 - x;
                    case 270 -> (width - 1 - x) * height + y;
                    default -> y * width + x;
                };
                pixels[pixel] = 0xff000000 | r << 16 | g << 8 | b;
            }
        }
    }

    private static int channel(int value) {
        return Math.max(0, Math.min(255, (value + 128) >> 8));
    }

    private void failed(int id) {
        if (id != generation) return;
        close();
        ui.post(() -> {
            if (generation == id) listener.unavailable();
        });
    }

    private void close() {
        if (session != null) session.close();
        if (camera != null) camera.close();
        if (reader != null) reader.close();
        session = null;
        camera = null;
        reader = null;
        lastFrame = 0;
        Arrays.fill(planes, null);
        pixels = null;
    }
}

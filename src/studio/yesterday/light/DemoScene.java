package studio.yesterday.light;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

final class DemoScene {
    static final int WIDTH = 360;
    static final int HEIGHT = 480;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Shader sky = new LinearGradient(0, 0, 180, HEIGHT,
        new int[]{0xff182a40, 0xff27374b, 0xff111921}, null, Shader.TileMode.CLAMP);
    private final Shader sun = new LinearGradient(0, -58, 0, 58,
        0xffffd6a4, 0xffd78362, Shader.TileMode.CLAMP);

    void draw(Canvas canvas, long now) {
        double angle = (now % 7200) * Math.PI / 3600;
        paint.setShader(sky);
        canvas.drawRect(0, 0, WIDTH, HEIGHT, paint);
        paint.setShader(null);
        paint.setColor(0x65768ea9);
        paint.setStrokeWidth(.8f);
        for (int y = 24; y < HEIGHT; y += 16) {
            for (int x = 20; x < WIDTH; x += 16) canvas.drawCircle(x, y, .7f, paint);
        }
        paint.setColor(0x60768ea9);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawOval(57, 110, 303, 345, paint);
        canvas.drawOval(78, 128, 282, 328, paint);
        canvas.drawLine(180, 79, 180, 377, paint);
        canvas.drawLine(38, 227, 322, 227, paint);
        paint.setStyle(Paint.Style.FILL);

        float x = 180 + 103 * (float) Math.cos(angle);
        float y = 225 + 87 * (float) Math.sin(angle);
        canvas.save();
        canvas.translate(x, y);
        paint.setColor(0x49f4c79d);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawCircle(0, 0, 64, paint);
        canvas.drawCircle(0, 0, 68, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(sun);
        canvas.drawCircle(0, 0, 55, paint);
        paint.setShader(null);
        paint.setColor(0x40ffedcb);
        for (int i = -35; i < 52; i += 4) {
            float half = (float) Math.sqrt(55 * 55 - i * i);
            canvas.drawLine(-half, i, half, i, paint);
        }
        canvas.restore();

        float satelliteX = 180 + 128 * (float) Math.cos(angle * 2 + 1);
        float satelliteY = 226 + 111 * (float) Math.sin(angle * 2 + 1);
        paint.setColor(0xffa6d6d0);
        canvas.save();
        canvas.rotate((float) (angle * 110), satelliteX, satelliteY);
        canvas.drawRect(satelliteX - 8, satelliteY - 8, satelliteX + 8, satelliteY + 8, paint);
        canvas.restore();

        paint.setColor(0xff17232d);
        shape.reset();
        shape.moveTo(0, 402);
        shape.lineTo(67, 370);
        shape.lineTo(114, 384);
        shape.lineTo(167, 355);
        shape.lineTo(248, 389);
        shape.lineTo(302, 366);
        shape.lineTo(360, 393);
        shape.lineTo(360, 480);
        shape.lineTo(0, 480);
        shape.close();
        canvas.drawPath(shape, paint);
        paint.setColor(0x907f95a0);
        for (int yLine = 411; yLine < 470; yLine += 12) {
            canvas.drawLine(34, yLine, 326, yLine, paint);
        }
    }
}

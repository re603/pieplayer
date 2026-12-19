// Two-finger (and one-finger) touch gestures over adb, without root and without installing an app.
// It runs as the adb shell user and hands touch events to Android the same way screen-mirroring tools do.
//   Touch two  ax ay bx by  ax2 ay2 bx2 by2  moveMs holdMs
//       two fingers go down at (ax,ay) and (bx,by), slide to (ax2,ay2) and (bx2,by2) over moveMs,
//       stay there for holdMs (time to take a screenshot), then lift.   Pinch out = fingers move apart.
//   Touch one  x y  x2 y2  moveMs holdMs        one finger drag with a hold at the end
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.lang.reflect.Method;

public class Touch {
    static Object manager;
    static Method inject;

    static void send(long down, int action, int count, float[] xs, float[] ys) throws Exception {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = xs[i];
            coords[i].y = ys[i];
            coords[i].pressure = 1f;
            coords[i].size = 1f;
        }
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, props, coords,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        inject.invoke(manager, e, 0);
        e.recycle();
    }

    public static void main(String[] a) throws Exception {
        Class<?> c;
        try { c = Class.forName("android.hardware.input.InputManagerGlobal"); }
        catch (ClassNotFoundException x) { c = Class.forName("android.hardware.input.InputManager"); }
        manager = c.getDeclaredMethod("getInstance").invoke(null);
        inject = manager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);

        int n = a[0].equals("two") ? 2 : 1;
        float[] sx = new float[n], sy = new float[n], ex = new float[n], ey = new float[n];
        int k = 1;
        for (int i = 0; i < n; i++) { sx[i] = Float.parseFloat(a[k++]); sy[i] = Float.parseFloat(a[k++]); }
        for (int i = 0; i < n; i++) { ex[i] = Float.parseFloat(a[k++]); ey[i] = Float.parseFloat(a[k++]); }
        long moveMs = Long.parseLong(a[k++]), holdMs = Long.parseLong(a[k]);

        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN, 1, sx, sy);
        if (n == 2) send(down, MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, sx, sy);
        Thread.sleep(60);
        int steps = (int) Math.max(4, moveMs / 12);
        float[] x = new float[n], y = new float[n];
        for (int s = 1; s <= steps; s++) {
            float t = (float) s / steps;
            for (int i = 0; i < n; i++) { x[i] = sx[i] + (ex[i] - sx[i]) * t; y[i] = sy[i] + (ey[i] - sy[i]) * t; }
            send(down, MotionEvent.ACTION_MOVE, n, x, y);
            Thread.sleep(Math.max(1, moveMs / steps));
        }
        Thread.sleep(holdMs);
        if (n == 2) send(down, MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, ex, ey);
        send(down, MotionEvent.ACTION_UP, 1, ex, ey);
        System.out.println("done");
    }
}

package com.yamaremo.kiosk;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;


/**
 * Measures room light: the light sensor (lux) if the tablet has one, otherwise the average
 * brightness (0-255) of a small front-camera frame once a minute. Camera frames are only
 * averaged in memory, never stored.
 */
class AutoDim implements SensorEventListener {
    static final String SENSOR = "light sensor", CAMERA = "front camera";

    interface Listener { void onReading(String source, float value); }

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler();
    private SensorManager sm;
    private Sensor light;
    private HandlerThread camThread;
    private Handler cam;
    private boolean running;
    private Camera openCam;

    AutoDim(Context c, Listener l) {
        ctx = c;
        listener = l;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        light = sm != null ? sm.getDefaultSensor(Sensor.TYPE_LIGHT) : null;
    }

    boolean hasSensor() { return light != null; }

    boolean hasCamera() {
        try {
            return Camera.getNumberOfCameras() > 0
                    && ctx.getPackageManager().checkPermission(android.Manifest.permission.CAMERA, ctx.getPackageName())
                       == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) { return false; }
    }

    /** The source to use for a choice ("sensor" or "camera"), or null if the tablet doesn't have it. */
    String source(String choice) {
        if ("camera".equals(choice)) return hasCamera() ? CAMERA : null;
        return hasSensor() ? SENSOR : null;
    }

    private boolean live;
    private long lastLive;

    /**
     * Starts measuring. live = test mode: readings several times a second (the camera stays on,
     * with its exposure locked once it has settled, so a flashlight shows up as a clear jump).
     */
    void start(String choice, boolean live) {
        stop();
        String src = source(choice);
        if (src == null) return;
        running = true;
        this.live = live;
        if (SENSOR.equals(src)) {
            sm.registerListener(this, light, live ? SensorManager.SENSOR_DELAY_UI : SensorManager.SENSOR_DELAY_NORMAL);
        } else {
            camThread = new HandlerThread("yamaremo-light");
            camThread.start();
            cam = new Handler(camThread.getLooper());
            cam.postDelayed(live ? liveMeasure : measure, live ? 400 : 2000); // let a previous camera close first
        }
    }

    void stop() {
        running = false;
        if (sm != null) sm.unregisterListener(this);
        if (cam != null) {
            final Handler h = cam;
            final HandlerThread t = camThread;
            h.removeCallbacksAndMessages(null);
            // release the camera on its own thread, then end that thread (quitSafely needs Android 4.3)
            h.post(new Runnable() { public void run() { releaseCamera(); t.quit(); } });
            cam = null;
            camThread = null;
        }
    }

    public void onSensorChanged(SensorEvent e) {
        final float lux = e.values[0];
        main.post(new Runnable() { public void run() { listener.onReading(SENSOR, lux); } });
    }

    public void onAccuracyChanged(Sensor s, int a) { }

    /** Opens the front camera with its smallest preview size (camera thread). */
    private Camera openSmall() throws Exception {
        int id = 0;
        Camera.CameraInfo ci = new Camera.CameraInfo();
        for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
            Camera.getCameraInfo(i, ci);
            if (ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) { id = i; break; }
        }
        Camera c = Camera.open(id);
        openCam = c;
        Camera.Parameters p = c.getParameters();
        Camera.Size small = null;
        for (Camera.Size s : p.getSupportedPreviewSizes()) if (small == null || s.width * s.height < small.width * small.height) small = s;
        if (small != null) p.setPreviewSize(small.width, small.height);
        c.setParameters(p);
        return c;
    }

    private static float mean(byte[] data, Camera.Size size) {
        long sum = 0; int n = 0;
        int lumaBytes = Math.min(data.length, size.width * size.height);
        for (int i = 0; i < lumaBytes; i += 7) { sum += data[i] & 0xff; n++; }
        return n > 0 ? (float) sum / n : 0;
    }

    private int liveTries;

    /** Test mode: camera stays on, a reading every 0.3 s. */
    private final Runnable liveMeasure = new Runnable() {
        public void run() {
            if (!running) return;
            try {
                final Camera c = openSmall();
                final Camera.Size size = c.getParameters().getPreviewSize();
                final SurfaceTexture tex = new SurfaceTexture(10);
                c.setPreviewTexture(tex);
                c.setPreviewCallback(new Camera.PreviewCallback() {
                    int frames;
                    public void onPreviewFrame(byte[] data, Camera camera) {
                        frames++;
                        if (frames < 12) return; // let auto-exposure settle
                        if (frames == 12) {
                            try { // lock exposure: from now on more light = brighter frame
                                Camera.Parameters p = camera.getParameters();
                                if (p.isAutoExposureLockSupported()) p.setAutoExposureLock(true);
                                if (p.isAutoWhiteBalanceLockSupported()) p.setAutoWhiteBalanceLock(true);
                                camera.setParameters(p);
                            } catch (Exception ignored) { }
                        }
                        long now = System.currentTimeMillis();
                        if (now - lastLive < 300) return;
                        lastLive = now;
                        final float m = mean(data, size);
                        main.post(new Runnable() { public void run() { if (running) listener.onReading(CAMERA, m); } });
                    }
                });
                c.startPreview();
                liveTries = 0;
            } catch (Exception e) {
                releaseCamera(); // probably still closing from the last reading: try again shortly
                Handler h = cam;
                if (running && h != null && ++liveTries < 10) h.postDelayed(this, 500);
            }
        }
    };

    /** Runs on the camera thread: open, let auto-exposure settle a few frames, average Y, release. */
    private final Runnable measure = new Runnable() {
        public void run() {
            if (!running) return;
            try {
                final Camera c = openSmall();
                final Camera.Size size = c.getParameters().getPreviewSize();
                final SurfaceTexture tex = new SurfaceTexture(10);
                c.setPreviewTexture(tex);
                c.setPreviewCallback(new Camera.PreviewCallback() {
                    int frames;
                    public void onPreviewFrame(byte[] data, Camera camera) {
                        if (++frames < 15) return; // give auto-exposure ~1 s
                        final float mean = mean(data, size);
                        releaseCamera();
                        tex.release();
                        main.post(new Runnable() { public void run() { listener.onReading(CAMERA, mean); } });
                    }
                });
                c.startPreview();
                // safety net if no frames arrive
                Handler h = cam;
                if (h != null) h.postDelayed(new Runnable() { public void run() { releaseCamera(); } }, 6000);
            } catch (Exception e) {
                releaseCamera(); // camera busy or missing: try again next time
            }
            Handler h = cam;
            if (running && h != null) h.postDelayed(this, 60000);
        }
    };

    private void releaseCamera() {
        Camera c = openCam;
        openCam = null;
        if (c == null) return;
        try { c.setPreviewCallback(null); c.stopPreview(); } catch (Exception ignored) { }
        try { c.release(); } catch (Exception ignored) { }
    }
}

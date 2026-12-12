package com.hoshi.wallpaper;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.webkit.JavascriptInterface;

/** Exposes the device attitude as a unit quaternion "x,y,z,w" (Android world frame, Z up). */
public class GyroBridge implements SensorEventListener {
    private final SensorManager sm;
    private final Sensor sensor;
    private final float[] rot = new float[9];
    private final float[] q = new float[4];
    private final float[] prev = new float[]{0f, 0f, 0f, 1f};
    private boolean hasPrev = false;
    private volatile float[] quat = null;

    public GyroBridge(Context ctx) {
        sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = null;
        if (sm != null) {
            s = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (s == null) s = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (s == null) s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        sensor = s;
    }

    public void resume() {
        if (sensor != null && sm != null) {
            try { sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME); } catch (Throwable ignored) {}
        }
    }

    public void pause() {
        if (sm != null) {
            try { sm.unregisterListener(this); } catch (Throwable ignored) {}
        }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        try {
            int t = e.sensor.getType();
            if (t == Sensor.TYPE_ACCELEROMETER) {
                accelToQuat(e.values, q);
            } else if (t == Sensor.TYPE_GAME_ROTATION_VECTOR || t == Sensor.TYPE_ROTATION_VECTOR) {
                SensorManager.getRotationMatrixFromVector(rot, e.values);
                matrixToQuat(rot, q);
            } else {
                return;
            }
            smooth(q);
            quat = new float[]{q[0], q[1], q[2], q[3]};
        } catch (Throwable ignored) {}
    }

    @Override public void onAccuracyChanged(Sensor s, int accuracy) {}

    /** Light low-pass on the quaternion to take the edge off sensor jitter. */
    private void smooth(float[] dst) {
        if (!hasPrev) {
            System.arraycopy(dst, 0, prev, 0, 4);
            hasPrev = true;
            return;
        }
        float dot = prev[0] * dst[0] + prev[1] * dst[1] + prev[2] * dst[2] + prev[3] * dst[3];
        if (dot < 0f) {
            dst[0] = -dst[0]; dst[1] = -dst[1]; dst[2] = -dst[2]; dst[3] = -dst[3];
        }
        for (int i = 0; i < 4; i++) dst[i] = prev[i] * 0.5f + dst[i] * 0.5f;
        float n = (float) Math.sqrt(dst[0] * dst[0] + dst[1] * dst[1] + dst[2] * dst[2] + dst[3] * dst[3]);
        if (n > 1e-6f) {
            for (int i = 0; i < 4; i++) dst[i] /= n;
        }
        System.arraycopy(dst, 0, prev, 0, 4);
    }

    @JavascriptInterface
    public String getGyro() {
        float[] v = quat;
        if (v == null) return "";
        return v[0] + "," + v[1] + "," + v[2] + "," + v[3];
    }

    private static void matrixToQuat(float[] m, float[] out) {
        float m00 = m[0], m01 = m[1], m02 = m[2];
        float m10 = m[3], m11 = m[4], m12 = m[5];
        float m20 = m[6], m21 = m[7], m22 = m[8];
        float tr = m00 + m11 + m22;
        if (tr > 0f) {
            float s = (float) Math.sqrt(tr + 1.0) * 2f;
            out[3] = 0.25f * s;
            out[0] = (m21 - m12) / s;
            out[1] = (m02 - m20) / s;
            out[2] = (m10 - m01) / s;
        } else if (m00 > m11 && m00 > m22) {
            float s = (float) Math.sqrt(1.0 + m00 - m11 - m22) * 2f;
            out[3] = (m21 - m12) / s;
            out[0] = 0.25f * s;
            out[1] = (m01 + m10) / s;
            out[2] = (m02 + m20) / s;
        } else if (m11 > m22) {
            float s = (float) Math.sqrt(1.0 + m11 - m00 - m22) * 2f;
            out[3] = (m02 - m20) / s;
            out[0] = (m01 + m10) / s;
            out[1] = 0.25f * s;
            out[2] = (m12 + m21) / s;
        } else {
            float s = (float) Math.sqrt(1.0 + m22 - m00 - m11) * 2f;
            out[3] = (m10 - m01) / s;
            out[0] = (m02 + m20) / s;
            out[1] = (m12 + m21) / s;
            out[2] = 0.25f * s;
        }
    }

    /** Rough fallback: align device +Z with the measured up vector (gravity). No yaw component. */
    private static void accelToQuat(float[] a, float[] out) {
        float ax = a[0], ay = a[1], az = a[2];
        float len = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (len < 1e-3f) { out[0] = 0; out[1] = 0; out[2] = 0; out[3] = 1; return; }
        ax /= len; ay /= len; az /= len;
        float dot = az; // dot((0,0,1), up)
        float cx = -ay, cy = ax, cz = 0f; // cross((0,0,1), up)
        float w = 1f + dot;
        if (w < 1e-4f) { out[0] = 0; out[1] = 1; out[2] = 0; out[3] = 0; return; }
        float n = (float) Math.sqrt(w * w + cx * cx + cy * cy + cz * cz);
        out[3] = w / n;
        out[0] = cx / n;
        out[1] = cy / n;
        out[2] = cz / n;
    }
}

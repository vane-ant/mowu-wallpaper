package com.hoshi.wallpaper;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    public static final int DEFAULT_YAW_PCT = 35;
    public static final int DEFAULT_PITCH_PCT = 30;

    public static final String KEY_YAW_PCT = "yaw_pct";
    public static final String KEY_PITCH_PCT = "pitch_pct";
    public static final String KEY_INV_YAW = "inv_yaw";
    public static final String KEY_INV_PITCH = "inv_pitch";
    public static final String KEY_AUTO_RECENTER = "auto_recenter";

    public static final int DEFAULT_QUALITY_PCT = 85;
    public static final int DEFAULT_FPS_CAP = 60;
    public static final String KEY_QUALITY_PCT = "quality_pct";
    public static final String KEY_FPS_CAP = "fps_cap";
    public static final String KEY_AUTO_QUALITY = "auto_quality";
    public static final String KEY_SHOW_STATS = "show_stats";
    public static final String KEY_PAGE_NAME = "page_name";
    public static final String KEY_PAGE_VERSION = "page_version";
    public static final String KEY_CAM_PREFIX = "cam_pose_";

    public static SharedPreferences get(Context c) {
        return c.getSharedPreferences("hoshi", Context.MODE_PRIVATE);
    }

    public static int yawPct(Context c) {
        return get(c).getInt(KEY_YAW_PCT, DEFAULT_YAW_PCT);
    }

    public static int pitchPct(Context c) {
        return get(c).getInt(KEY_PITCH_PCT, DEFAULT_PITCH_PCT);
    }

    public static boolean invYaw(Context c) {
        return get(c).getBoolean(KEY_INV_YAW, false);
    }

    public static boolean invPitch(Context c) {
        return get(c).getBoolean(KEY_INV_PITCH, false);
    }

    public static boolean autoRecenter(Context c) {
        return get(c).getBoolean(KEY_AUTO_RECENTER, true);
    }

    public static int qualityPct(Context c) {
        return get(c).getInt(KEY_QUALITY_PCT, DEFAULT_QUALITY_PCT);
    }

    public static int fpsCap(Context c) {
        return get(c).getInt(KEY_FPS_CAP, DEFAULT_FPS_CAP);
    }

    public static boolean autoQuality(Context c) {
        return get(c).getBoolean(KEY_AUTO_QUALITY, true);
    }

    public static boolean showStats(Context c) {
        return get(c).getBoolean(KEY_SHOW_STATS, false);
    }

    public static int pageVersion(Context c) {
        return get(c).getInt(KEY_PAGE_VERSION, 0);
    }

    /** Stable key for the current page so camera poses are kept per page file. */
    public static String pageKey(Context c) {
        if (!PageStore.hasCustom(c)) return "builtin";
        String name = get(c).getString(KEY_PAGE_NAME, "");
        if (name == null) name = "";
        return "p" + Integer.toHexString(name.hashCode());
    }

    public static String camPose(Context c) {
        return get(c).getString(KEY_CAM_PREFIX + pageKey(c), null);
    }

    public static void setCamPose(Context c, String csv) {
        get(c).edit().putString(KEY_CAM_PREFIX + pageKey(c), csv).apply();
    }

    public static void clearCamPose(Context c) {
        get(c).edit().remove(KEY_CAM_PREFIX + pageKey(c)).apply();
    }
}

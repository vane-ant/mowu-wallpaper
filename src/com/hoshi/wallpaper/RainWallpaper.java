package com.hoshi.wallpaper;

import android.app.Presentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.SurfaceHolder;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.service.wallpaper.WallpaperService;

import java.util.Locale;

/**
 * Live wallpaper: WebView mounted on a Presentation that lives on a VirtualDisplay
 * whose output surface is the wallpaper surface.
 */
public class RainWallpaper extends WallpaperService {
    private static final String TAG = "HoshiWP";

    @Override public Engine onCreateEngine() {
        return new RainEngine();
    }

    class RainEngine extends Engine {
        private final Handler ui = new Handler(Looper.getMainLooper());
        private VirtualDisplay vd;
        private Presentation pres;
        private WebView web;
        private GyroBridge bridge;
        private int w = 0, h = 0;
        private boolean visible = true;
        private boolean built = false;

        private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
                new SharedPreferences.OnSharedPreferenceChangeListener() {
                    @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                        if (key != null && key.startsWith(Prefs.KEY_CAM_PREFIX)) {
                            applyAll();
                            return;
                        }
                        if (Prefs.KEY_PAGE_VERSION.equals(key)) {
                            reloadPage();
                            return;
                        }
                        if (Prefs.KEY_YAW_PCT.equals(key) || Prefs.KEY_PITCH_PCT.equals(key)
                                || Prefs.KEY_INV_YAW.equals(key) || Prefs.KEY_INV_PITCH.equals(key)
                                || Prefs.KEY_AUTO_RECENTER.equals(key)
                                || Prefs.KEY_QUALITY_PCT.equals(key) || Prefs.KEY_FPS_CAP.equals(key)
                                || Prefs.KEY_AUTO_QUALITY.equals(key) || Prefs.KEY_SHOW_STATS.equals(key)) {
                            applyAll();
                        }
                    }
                };

        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            holder.setFormat(android.graphics.PixelFormat.RGBA_8888);
            setOffsetNotificationsEnabled(false);
            try {
                Prefs.get(RainWallpaper.this).registerOnSharedPreferenceChangeListener(prefListener);
            } catch (Throwable ignored) {}
            Log.i(TAG, "engine created");
        }

        @Override public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            final SurfaceHolder sh = holder;
            runOnUi(new Runnable() {
                public void run() { maybeBuild(sh); }
            });
        }

        @Override public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            final SurfaceHolder sh = holder;
            runOnUi(new Runnable() {
                public void run() { maybeBuild(sh); }
            });
        }

        private void maybeBuild(SurfaceHolder holder) {
            try {
                android.graphics.Rect f = holder.getSurfaceFrame();
                if (f == null || f.width() <= 0 || f.height() <= 0) return;
                if (built && f.width() == w && f.height() == h) return;
                teardown();
                w = f.width(); h = f.height();
                build();
            } catch (Throwable t) {
                Log.e(TAG, "maybeBuild failed", t);
            }
        }

        @Override public void onVisibilityChanged(boolean vis) {
            final boolean v = vis;
            runOnUi(new Runnable() {
                public void run() {
                    visible = v;
                    setActive(v);
                }
            });
        }

        @Override public void onOffsetsChanged(float xOffset, float yOffset, float xOffsets, float yOffsets,
                                              int xPixels, int yPixels) {
            final float x = xOffset;
            runOnUi(new Runnable() {
                public void run() {
                    if (web != null) {
                        web.evaluateJavascript("window.__setOffset && window.__setOffset(" + x + ")", null);
                    }
                }
            });
        }

        @Override public void onSurfaceDestroyed(SurfaceHolder holder) {
            runOnUi(new Runnable() {
                public void run() { teardown(); }
            });
            super.onSurfaceDestroyed(holder);
        }

        @Override public void onDestroy() {
            try {
                Prefs.get(RainWallpaper.this).unregisterOnSharedPreferenceChangeListener(prefListener);
            } catch (Throwable ignored) {}
            runOnUi(new Runnable() {
                public void run() { teardown(); }
            });
            super.onDestroy();
        }

        private void runOnUi(Runnable r) {
            if (Looper.myLooper() == Looper.getMainLooper()) r.run();
            else ui.post(r);
        }

        private void build() {
            try {
                DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
                if (dm == null) { Log.e(TAG, "no DisplayManager"); return; }
                int dpi = getResources().getDisplayMetrics().densityDpi;
                int flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY;
                try {
                    vd = dm.createVirtualDisplay("hoshi-wall", w, h, dpi, getSurfaceHolder().getSurface(), flags);
                } catch (Throwable t) {
                    Log.w(TAG, "vd flags fallback", t);
                    vd = dm.createVirtualDisplay("hoshi-wall", w, h, dpi, getSurfaceHolder().getSurface(),
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
                }
                if (vd == null) { Log.e(TAG, "VirtualDisplay null"); return; }
                Display display = vd.getDisplay();
                Context dc = createDisplayContext(display);

                web = new WebView(dc);
                WebSettings s = web.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setAllowFileAccess(true);
                s.setAllowContentAccess(true);
                s.setMediaPlaybackRequiresUserGesture(false);
                s.setLoadWithOverviewMode(false);
                s.setUseWideViewPort(false);
                s.setSupportZoom(false);
                web.setBackgroundColor(0xFF03050A);
                web.setWebViewClient(new WebViewClient() {
                    @Override public void onPageFinished(WebView view, String url) {
                        Log.i(TAG, "page finished " + url);
                        view.evaluateJavascript("window.__setPaused && window.__setPaused(false)", null);
                        injectAdapter(view);
                        applyAll();
                    }
                });

                bridge = new GyroBridge(RainWallpaper.this);
                web.addJavascriptInterface(bridge, "Native");

                pres = new Presentation(RainWallpaper.this, display);
                pres.setContentView(web);
                pres.show();

                PageStore.migrateOnce(RainWallpaper.this);
                String url = buildUrl();
                web.loadUrl(url);

                built = true;
                setActive(visible);
                Log.i(TAG, "built " + w + "x" + h + " dpi=" + dpi + " url=" + url);
            } catch (Throwable t) {
                Log.e(TAG, "build failed", t);
                teardown();
            }
        }

        private void injectAdapter(WebView view) {
            try {
                view.evaluateJavascript(PageStore.adapterJs(RainWallpaper.this), null);
            } catch (Throwable ignored) {}
        }

        private String buildUrl() {
            String base = PageStore.urlFor(RainWallpaper.this);
            String sep = base.indexOf('?') >= 0 ? "&" : "?";
            return String.format(Locale.US, "%s%swall=1&pr=%.2f&fps=%d",
                    base, sep,
                    Prefs.qualityPct(RainWallpaper.this) / 100f * 2f,
                    Prefs.fpsCap(RainWallpaper.this));
        }

        private String poseJs() {
            String pose = Prefs.camPose(RainWallpaper.this);
            if (pose == null) return "window.__clearCameraPose&&window.__clearCameraPose();";
            return "window.__setCameraPose&&window.__setCameraPose(" + pose + ");";
        }

        private void reloadPage() {
            runOnUi(new Runnable() {
                public void run() {
                    if (web != null) web.loadUrl(buildUrl());
                }
            });
        }

        private void applyAll() {
            final String js = String.format(Locale.US,
                    "window.__setGyroCfg&&window.__setGyroCfg(%.3f,%.3f,%b,%b,%b);"
                            + "window.__setFpsCap&&window.__setFpsCap(%d);"
                            + "window.__setQuality&&window.__setQuality(%.2f);"
                            + "window.__setAutoQuality&&window.__setAutoQuality(%b);"
                            + "window.__setStats&&window.__setStats(%b);",
                    Prefs.yawPct(RainWallpaper.this) / 100f,
                    Prefs.pitchPct(RainWallpaper.this) / 100f,
                    Prefs.invYaw(RainWallpaper.this),
                    Prefs.invPitch(RainWallpaper.this),
                    Prefs.autoRecenter(RainWallpaper.this),
                    Prefs.fpsCap(RainWallpaper.this),
                    Prefs.qualityPct(RainWallpaper.this) / 100f * 2f,
                    Prefs.autoQuality(RainWallpaper.this),
                    Prefs.showStats(RainWallpaper.this)) + poseJs();
            runOnUi(new Runnable() {
                public void run() {
                    if (web != null) web.evaluateJavascript(js, null);
                }
            });
        }

        private void setActive(boolean active) {
            if (web != null) {
                if (active) {
                    web.onResume();
                    web.evaluateJavascript("window.__setPaused && window.__setPaused(false)", null);
                } else {
                    web.evaluateJavascript("window.__setPaused && window.__setPaused(true)", null);
                    web.onPause();
                }
            }
            if (bridge != null) {
                if (active) bridge.resume(); else bridge.pause();
            }
        }

        private void teardown() {
            built = false;
            if (bridge != null) { bridge.pause(); bridge = null; }
            if (web != null) {
                try { web.loadUrl("about:blank"); } catch (Throwable ignored) {}
                try { web.destroy(); } catch (Throwable ignored) {}
                web = null;
            }
            if (pres != null) {
                try { pres.dismiss(); } catch (Throwable ignored) {}
                pres = null;
            }
            if (vd != null) {
                try { vd.release(); } catch (Throwable ignored) {}
                vd = null;
            }
            Log.i(TAG, "teardown");
        }
    }
}

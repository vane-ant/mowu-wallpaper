package com.hoshi.wallpaper;

import android.app.Activity;
import android.app.Dialog;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ValueCallback;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 4711;

    private WebView web;
    private GyroBridge bridge;
    private final Handler ui = new Handler();
    private Dialog settingsDialog;

    private int yawPct, pitchPct, qualityPct, fpsCap;
    private boolean invYaw, invPitch, autoRecenter, autoQuality, showStats;

    private boolean adjusting = false;
    private TextView adjustBtn;
    private TextView cancelBtn;

    private interface IntSink { void set(int value); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        readPrefs();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(3, 5, 10));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setBackgroundColor(Color.rgb(3, 5, 10));
        bridge = new GyroBridge(this);
        web.addJavascriptInterface(bridge, "Native");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                injectAdapter(v);
                applyAll();
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final TextView hint = new TextView(this);
        hint.setText("倾斜手机 · 拖动旋转 · 右下角可调设置");
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(12), dp(7), dp(12), dp(7));
        hint.setBackground(bg(0x66000000, dp(16)));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        hp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        hp.topMargin = dp(46);
        root.addView(hint, hp);
        ui.postDelayed(new Runnable() {
            public void run() {
                hint.animate().alpha(0f).setDuration(700).withEndAction(new Runnable() {
                    public void run() { hint.setVisibility(View.GONE); }
                });
            }
        }, 4200);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.VERTICAL);
        btns.setGravity(Gravity.END);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM | Gravity.END;
        blp.rightMargin = dp(16);
        blp.bottomMargin = dp(16);
        root.addView(btns, blp);

        cancelBtn = button("取消机位调整", 0xEEFFFFFF, 0x66000000);
        cancelBtn.setVisibility(View.GONE);
        addStackButton(btns, cancelBtn);
        cancelBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cancelAdjust(); }
        });

        adjustBtn = button("调机位", 0xEEFFFFFF, 0x66000000);
        addStackButton(btns, adjustBtn);
        adjustBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleAdjust(); }
        });

        final TextView settingsBtn = button("设置", 0xEEFFFFFF, 0x66000000);
        addStackButton(btns, settingsBtn);
        settingsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });

        final TextView statsBtn = button("帧率", 0xEEFFFFFF, 0x66000000);
        addStackButton(btns, statsBtn);
        statsBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (web != null) web.evaluateJavascript(
                        "window.__toggleStats && window.__toggleStats()", null);
            }
        });

        final TextView setBtn = button("设为壁纸", 0xFF101418, 0xEEF2E9D8);
        addStackButton(btns, setBtn);
        setBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openPicker(); }
        });

        setContentView(root);
        PageStore.migrateOnce(this);
        web.loadUrl(previewUrl());
        hideBars();
    }

    private String previewUrl() {
        String base = PageStore.urlFor(this);
        String sep = base.indexOf('?') >= 0 ? "&" : "?";
        return base + sep + "pr=2";
    }

    private void readPrefs() {
        yawPct = Prefs.yawPct(this);
        pitchPct = Prefs.pitchPct(this);
        invYaw = Prefs.invYaw(this);
        invPitch = Prefs.invPitch(this);
        autoRecenter = Prefs.autoRecenter(this);
        qualityPct = Prefs.qualityPct(this);
        fpsCap = Prefs.fpsCap(this);
        autoQuality = Prefs.autoQuality(this);
        showStats = Prefs.showStats(this);
    }

    private void savePrefs() {
        Prefs.get(this).edit()
                .putInt(Prefs.KEY_YAW_PCT, yawPct)
                .putInt(Prefs.KEY_PITCH_PCT, pitchPct)
                .putBoolean(Prefs.KEY_INV_YAW, invYaw)
                .putBoolean(Prefs.KEY_INV_PITCH, invPitch)
                .putBoolean(Prefs.KEY_AUTO_RECENTER, autoRecenter)
                .putInt(Prefs.KEY_QUALITY_PCT, qualityPct)
                .putInt(Prefs.KEY_FPS_CAP, fpsCap)
                .putBoolean(Prefs.KEY_AUTO_QUALITY, autoQuality)
                .putBoolean(Prefs.KEY_SHOW_STATS, showStats)
                .apply();
    }

    private void applyAll() {
        if (web == null) return;
        String js = String.format(Locale.US,
                "window.__setGyroCfg&&window.__setGyroCfg(%.3f,%.3f,%b,%b,%b);"
                        + "window.__setQuality&&window.__setQuality(2);"
                        + "window.__setAutoQuality&&window.__setAutoQuality(false);"
                        + "window.__setFpsCap&&window.__setFpsCap(0);"
                        + "window.__setStats&&window.__setStats(%b);",
                yawPct / 100f, pitchPct / 100f, invYaw, invPitch, autoRecenter, showStats)
                + (adjusting ? "" : poseJs());
        web.evaluateJavascript(js, null);
    }

    private String poseJs() {
        String pose = Prefs.camPose(this);
        if (pose == null) return "window.__clearCameraPose&&window.__clearCameraPose();";
        return "window.__setCameraPose&&window.__setCameraPose(" + pose + ");";
    }

    private void addStackButton(LinearLayout stack, TextView v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        lp.gravity = Gravity.END;
        stack.addView(v, lp);
    }

    private void injectAdapter(WebView v) {
        try {
            v.evaluateJavascript(PageStore.adapterJs(this), null);
        } catch (Throwable ignored) {}
    }

    private void toggleAdjust() {
        if (web == null) return;
        if (adjusting) { savePose(); return; }
        web.evaluateJavascript(
                "(function(){try{return !!(window.__enterAdjust&&window.__enterAdjust());}catch(e){return false;}})()",
                new ValueCallback<String>() {
                    @Override public void onReceiveValue(String value) {
                        if (!"true".equals(value)) {
                            Toast.makeText(MainActivity.this,
                                    "这个页面暂时接管不了相机（没识别到 3D 渲染器或画布）",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        adjusting = true;
                        adjustBtn.setText("保存机位");
                        cancelBtn.setVisibility(View.VISIBLE);
                        Toast.makeText(MainActivity.this,
                                "单指转向 · 双指平移/缩放 · 点「保存机位」保存",
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void savePose() {
        if (web == null) return;
        web.evaluateJavascript(
                "(function(){try{var p=window.__getCameraPose&&window.__getCameraPose();return p?p:null;}catch(e){return null;}})()",
                new ValueCallback<String>() {
                    @Override public void onReceiveValue(String value) {
                        if (value == null || value.length() == 0 || "null".equals(value)) {
                            Toast.makeText(MainActivity.this, "还没有可保存的机位", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        try {
                            JSONArray a = new JSONArray(value);
                            if (a.length() < 6) throw new RuntimeException("bad pose");
                            String csv = String.format(Locale.US,
                                    "%.4f,%.4f,%.4f,%.4f,%.4f,%.4f",
                                    a.getDouble(0), a.getDouble(1), a.getDouble(2),
                                    a.getDouble(3), a.getDouble(4), a.getDouble(5));
                            Prefs.setCamPose(MainActivity.this, csv);
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "保存失败", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        adjusting = false;
                        adjustBtn.setText("调机位");
                        cancelBtn.setVisibility(View.GONE);
                        web.evaluateJavascript("window.__exitAdjust && window.__exitAdjust()", null);
                        applyAll();
                        Toast.makeText(MainActivity.this, "机位已保存，壁纸会用这个角度",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void cancelAdjust() {
        adjusting = false;
        if (adjustBtn != null) adjustBtn.setText("调机位");
        if (cancelBtn != null) cancelBtn.setVisibility(View.GONE);
        if (web != null) {
            web.evaluateJavascript("window.__cancelAdjust && window.__cancelAdjust()", null);
        }
        applyAll();
    }

    private void openSettings() {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        settingsDialog = d;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        box.setPadding(pad, dp(14), pad, dp(14));

        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextColor(0xFFF2F2F2);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        box.addView(title);

        sectionTitle(box, "陀螺仪");
        addSlider(box, "水平灵敏度", 0, 200, yawPct, "%", new IntSink() {
            public void set(int v) { yawPct = v; savePrefs(); applyAll(); }
        });
        addSlider(box, "俯仰灵敏度", 0, 200, pitchPct, "%", new IntSink() {
            public void set(int v) { pitchPct = v; savePrefs(); applyAll(); }
        });

        LinearLayout tg1 = togglesBox(box);
        final Toggle invYawTg = addToggleRow(tg1, "水平反转（左右方向）", invYaw, new Toggle.OnToggleListener() {
            public void onToggle(Toggle t, boolean c) { invYaw = c; savePrefs(); applyAll(); }
        });
        final Toggle invPitchTg = addToggleRow(tg1, "俯仰反转（上下方向）", invPitch, new Toggle.OnToggleListener() {
            public void onToggle(Toggle t, boolean c) { invPitch = c; savePrefs(); applyAll(); }
        });
        final Toggle autoRecTg = addToggleRow(tg1, "极端角度自动归位", autoRecenter, new Toggle.OnToggleListener() {
            public void onToggle(Toggle t, boolean c) { autoRecenter = c; savePrefs(); applyAll(); }
        });

        sectionTitle(box, "画质与帧率");
        addSlider(box, "壁纸渲染精度", 50, 100, qualityPct, "%", new IntSink() {
            public void set(int v) { qualityPct = v; savePrefs(); }
        });
        addSlider(box, "壁纸帧率上限", 30, 120, fpsCap, " 帧", new IntSink() {
            public void set(int v) { fpsCap = v; savePrefs(); }
        });
        LinearLayout tg2 = togglesBox(box);
        final Toggle autoQTg = addToggleRow(tg2, "自动降精度保 50 帧", autoQuality, new Toggle.OnToggleListener() {
            public void onToggle(Toggle t, boolean c) { autoQuality = c; savePrefs(); }
        });
        final Toggle statsTg = addToggleRow(tg2, "壁纸显示帧率", showStats, new Toggle.OnToggleListener() {
            public void onToggle(Toggle t, boolean c) { showStats = c; savePrefs(); applyAll(); }
        });

        sectionTitle(box, "网页");
        TextView pageLbl = new TextView(this);
        pageLbl.setText("当前：" + PageStore.displayName(this));
        pageLbl.setTextColor(0xFFB9C4CF);
        pageLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(4);
        box.addView(pageLbl, plp);

        LinearLayout pageRow = new LinearLayout(this);
        pageRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams prlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        prlp.topMargin = dp(10);
        box.addView(pageRow, prlp);

        TextView pick = button("选择网页文件", 0xFF101418, 0xEEF2E9D8);
        LinearLayout.LayoutParams pl1 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f);
        pl1.rightMargin = dp(6);
        pageRow.addView(pick, pl1);
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickPage(); }
        });

        TextView resetCam = button("恢复默认机位", 0xEEFFFFFF, 0x33FFFFFF);
        LinearLayout.LayoutParams rclp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rclp.topMargin = dp(8);
        box.addView(resetCam, rclp);
        resetCam.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.clearCamPose(MainActivity.this);
                if (web != null) web.evaluateJavascript(
                        "window.__clearCameraPose && window.__clearCameraPose()", null);
                Toast.makeText(MainActivity.this, "已恢复默认机位", Toast.LENGTH_SHORT).show();
            }
        });

        TextView resetPage = button("恢复默认网页", 0xEEFFFFFF, 0x33FFFFFF);
        LinearLayout.LayoutParams pl2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        pl2.leftMargin = dp(6);
        pageRow.addView(resetPage, pl2);
        resetPage.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { resetPage(); }
        });

        TextView hint = new TextView(this);
        hint.setText("• 支持任意自包含的 HTML（Three.js / WebGL 页面会自动接管陀螺仪）\n"
                + "• 页面里引用的相对路径素材不会一起导入，建议用单文件网页\n"
                + "• 未暴露渲染器的页面仍可作为静态壁纸播放");
        hint.setTextColor(0xFF8E9AA6);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(10);
        box.addView(hint, hlp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(16);
        box.addView(row, rlp);

        TextView recenter = button("重置视角", 0xEEFFFFFF, 0x33FFFFFF);
        LinearLayout.LayoutParams a0 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        a0.rightMargin = dp(5);
        row.addView(recenter, a0);
        recenter.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (web != null) web.evaluateJavascript(
                        "window.__resetGyroBase && window.__resetGyroBase()", null);
            }
        });

        final Dialog dialog = d;
        TextView resetAll = button("恢复默认", 0xEEFFFFFF, 0x33FFFFFF);
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        a1.leftMargin = dp(5); a1.rightMargin = dp(5);
        row.addView(resetAll, a1);
        resetAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                yawPct = Prefs.DEFAULT_YAW_PCT;
                pitchPct = Prefs.DEFAULT_PITCH_PCT;
                invYaw = false; invPitch = false; autoRecenter = true;
                qualityPct = Prefs.DEFAULT_QUALITY_PCT;
                fpsCap = Prefs.DEFAULT_FPS_CAP;
                autoQuality = true; showStats = true;
                savePrefs();
                applyAll();
                dialog.dismiss();
                Toast.makeText(MainActivity.this, "已恢复默认设置", Toast.LENGTH_SHORT).show();
            }
        });

        TextView done = button("完成", 0xFF101418, 0xEEF2E9D8);
        LinearLayout.LayoutParams a2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        a2.leftMargin = dp(5);
        row.addView(done, a2);
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { dialog.dismiss(); }
        });

        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setColor(0xF2151A21);
        boxBg.setCornerRadius(dp(20));
        box.setBackground(boxBg);
        int m = dp(12);
        box.setPadding(m, dp(16), m, dp(14));

        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        d.setContentView(sv);
        d.show();
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int h = (int) (getResources().getDisplayMetrics().heightPixels * 0.86f);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, h);
            w.setDimAmount(0.55f);
        }
    }

    private void sectionTitle(LinearLayout box, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFF8FD6C8);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        box.addView(t, lp);
    }

    private LinearLayout togglesBox(LinearLayout box) {
        LinearLayout tgBox = new LinearLayout(this);
        tgBox.setOrientation(LinearLayout.VERTICAL);
        tgBox.setPadding(dp(12), dp(2), dp(12), dp(2));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1AFFFFFF);
        bg.setCornerRadius(dp(12));
        tgBox.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        box.addView(tgBox, lp);
        return tgBox;
    }

    private void addSlider(LinearLayout box, String labelText, int min, int max, int value,
                           String suffix, final IntSink sink) {
        final TextView label = new TextView(this);
        label.setTextColor(0xFFE8E8E8);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setText(labelText + "   " + value + suffix);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        box.addView(label, lp);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(Math.max(0, Math.min(max - min, value - min)));
        try {
            sb.setProgressTintList(ColorStateList.valueOf(0xFF8FD6C8));
            sb.setThumbTintList(ColorStateList.valueOf(0xFFB9E6DC));
        } catch (Throwable ignored) {}
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int p, boolean fromUser) {
                int v = p + min;
                label.setText(labelText + "   " + v + suffix);
                sink.set(v);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        box.addView(sb, slp);
    }

    private Toggle addToggleRow(LinearLayout parent, String text, boolean checked,
                                Toggle.OnToggleListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));
        row.setClickable(true);

        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(0xFFE8E8E8);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(label, llp);

        final Toggle tg = new Toggle(this);
        tg.setChecked(checked);
        tg.setContentDescription(text);
        tg.setOnToggleListener(listener);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.leftMargin = dp(12);
        row.addView(tg, glp);

        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { tg.performClick(); }
        });
        parent.addView(row);
        return tg;
    }

    private void pickPage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "text/html", "application/xhtml+xml", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (Exception e) {
            Toast.makeText(this, "系统没有文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PICK || res != RESULT_OK || data == null) return;
        final Uri uri = data.getData();
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable ignored) {}
        final Dialog dlg = settingsDialog;
        new Thread(new Runnable() {
            public void run() {
                try {
                    final String name = PageStore.importUri(MainActivity.this, uri);
                    Prefs.get(MainActivity.this).edit()
                            .putString(Prefs.KEY_PAGE_NAME, name)
                            .putInt(Prefs.KEY_PAGE_VERSION, Prefs.pageVersion(MainActivity.this) + 1)
                            .apply();
                    ui.post(new Runnable() {
                        public void run() {
                            if (dlg != null && dlg.isShowing()) dlg.dismiss();
                            if (web != null) web.loadUrl(previewUrl());
                            Toast.makeText(MainActivity.this, "已导入：" + name, Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            Toast.makeText(MainActivity.this,
                                    "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void resetPage() {
        PageStore.reset(this);
        Prefs.get(this).edit()
                .remove(Prefs.KEY_PAGE_NAME)
                .putInt(Prefs.KEY_PAGE_VERSION, Prefs.pageVersion(this) + 1)
                .apply();
        if (settingsDialog != null && settingsDialog.isShowing()) settingsDialog.dismiss();
        if (web != null) web.loadUrl(previewUrl());
        Toast.makeText(this, "已恢复内置网页", Toast.LENGTH_SHORT).show();
    }

    private void openPicker() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                new ComponentName(this, RainWallpaper.class));
        try {
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (Exception e2) {
                Toast.makeText(this, "系统没有动态壁纸选择器", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    @Override protected void onResume() {
        super.onResume();
        readPrefs();
        if (web != null) {
            web.onResume();
            web.evaluateJavascript("window.__setPaused && window.__setPaused(false)", null);
            injectAdapter(web);
            applyAll();
        }
        if (bridge != null) bridge.resume();
    }

    @Override protected void onPause() {
        super.onPause();
        if (web != null) {
            web.evaluateJavascript("window.__setPaused && window.__setPaused(true)", null);
            web.onPause();
        }
        if (bridge != null) bridge.pause();
    }

    @Override protected void onDestroy() {
        if (web != null) web.evaluateJavascript(
                "window.__exitAdjust && window.__exitAdjust()", null);
        if (settingsDialog != null && settingsDialog.isShowing()) {
            try { settingsDialog.dismiss(); } catch (Throwable ignored) {}
        }
        if (bridge != null) bridge.pause();
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private GradientDrawable bg(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private TextView button(String text, int textColor, int bgColor) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(textColor);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        v.setPadding(dp(10), dp(8), dp(10), dp(8));
        v.setGravity(Gravity.CENTER);
        v.setBackground(bg(bgColor, dp(20)));
        return v;
    }
}

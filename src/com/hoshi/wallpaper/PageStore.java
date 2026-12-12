package com.hoshi.wallpaper;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.Locale;

/** Holds the active web page (bundled default or a user-picked HTML file with the adapter injected). */
public class PageStore {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset LATIN1 = Charset.forName("ISO-8859-1");
    private static final String ADAPTER_TAG = "<script src=\"adapter.js\"></script>";
    private static final int MAX_BYTES = 32 * 1024 * 1024;

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), "web");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File current(Context c) {
        return new File(dir(c), "current.html");
    }

    public static boolean hasCustom(Context c) {
        return current(c).isFile();
    }

    public static String urlFor(Context c) {
        File f = current(c);
        return f.isFile() ? "file://" + f.getAbsolutePath() : "file:///android_asset/hoshi.html";
    }

    public static String displayName(Context c) {
        String name = Prefs.get(c).getString(Prefs.KEY_PAGE_NAME, "");
        if (!hasCustom(c) || name == null || name.length() == 0) return "内置 HOSHI MART";
        return name;
    }

    private static String adapterCache = null;

    /** Adapter JS is injected into the live page by the app itself (works even if the page blocks inline scripts). */
    public static synchronized String adapterJs(Context c) throws IOException {
        if (adapterCache == null) adapterCache = adapterSource(c);
        return adapterCache;
    }

    private static boolean migrated = false;

    /** Removes the adapter block that old versions wrote into imported pages, so the runtime injection takes over. */
    public static synchronized void migrateOnce(Context c) {
        if (migrated) return;
        migrated = true;
        File f = current(c);
        if (!f.isFile()) return;
        try {
            byte[] raw = readFile(f);
            String html = new String(raw, UTF8);
            if (!html.contains("__WALLPAPER_ADAPTER__")) return;
            String out = stripInjected(html);
            if (!out.equals(html)) {
                FileOutputStream fo = new FileOutputStream(f);
                try { fo.write(out.getBytes(UTF8)); } finally { try { fo.close(); } catch (IOException ignored) {} }
            }
        } catch (Throwable ignored) {}
        ensureAdapter(c);
    }

    /** Writes adapter.js next to the page and makes sure it is loaded at document start (hooks WebGL early). */
    public static void ensureAdapter(Context c) {
        if (!hasCustom(c)) return;
        try {
            byte[] js = readBytes(c.getAssets().open("adapter.js"));
            FileOutputStream fo = new FileOutputStream(new File(dir(c), "adapter.js"));
            try { fo.write(js); } finally { try { fo.close(); } catch (IOException ignored) {} }
        } catch (Throwable ignored) {}
        File f = current(c);
        try {
            byte[] raw = readFile(f);
            String txt = new String(raw, LATIN1);
            String low = txt.toLowerCase(Locale.US);
            if (low.contains("adapter.js")) return;
            int insert = -1;
            int head = low.indexOf("<head");
            if (head >= 0) {
                int gt = txt.indexOf('>', head);
                if (gt > 0) insert = gt + 1;
            }
            if (insert < 0) {
                int html = low.indexOf("<html");
                if (html >= 0) {
                    int gt = txt.indexOf('>', html);
                    if (gt > 0) insert = gt + 1;
                }
            }
            if (insert < 0) insert = 0;
            String out = txt.substring(0, insert) + ADAPTER_TAG + txt.substring(insert);
            FileOutputStream fo = new FileOutputStream(f);
            try { fo.write(out.getBytes(LATIN1)); } finally { try { fo.close(); } catch (IOException ignored) {} }
        } catch (Throwable ignored) {}
    }

    private static String stripInjected(String html) {
        int body = html.toLowerCase(Locale.US).lastIndexOf("</body>");
        int end = body >= 0 ? body : html.length();
        int open = html.lastIndexOf("<script", end);
        if (open < 0) return html;
        int close = html.indexOf("</script>", open);
        if (close < 0) return html;
        if (!html.substring(open, close).contains("__WALLPAPER_ADAPTER__")) return html;
        return html.substring(0, open) + html.substring(close + 9);
    }

    private static byte[] readFile(File f) throws IOException {
        InputStream in = new java.io.FileInputStream(f);
        try { return readBytes(in); } finally { try { in.close(); } catch (IOException ignored) {} }
    }

    static String adapterSource(Context c) throws IOException {
        InputStream in = c.getAssets().open("adapter.js");
        try {
            return decode(readBytes(in));
        } finally {
            try { in.close(); } catch (IOException ignored) {}
        }
    }

    static String inject(String html, String js) {
        String tag = "\n<script>\n" + js + "\n</script>\n";
        int i = html.toLowerCase().lastIndexOf("</body>");
        if (i >= 0) return html.substring(0, i) + tag + html.substring(i);
        return html + tag;
    }

    /** Imports the picked HTML into app storage, injected with the gyro adapter. Returns display name. */
    public static String importUri(Context c, Uri uri) throws IOException {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("无法读取该文件");
        byte[] bytes;
        try {
            bytes = readBytes(in);
        } finally {
            try { in.close(); } catch (IOException ignored) {}
        }
        String html = decode(bytes);
        String low = html.toLowerCase(Locale.US);
        if (!low.contains("<html") && !low.contains("<script") && !low.contains("<!doctype")) {
            throw new IOException("这个文件看起来不是网页（HTML）");
        }
        // store the page verbatim; the adapter is injected at runtime by the app
        File f = current(c);
        FileOutputStream fo = new FileOutputStream(f);
        try {
            fo.write(bytes);
            fo.flush();
        } finally {
            try { fo.close(); } catch (IOException ignored) {}
        }
        String name = "";
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) name = cur.getString(0);
        } catch (Throwable ignored) {
        } finally {
            if (cur != null) try { cur.close(); } catch (Throwable ignored) {}
        }
        if (name == null) name = "";
        ensureAdapter(c);
        return name.length() == 0 ? "自定义网页" : name;
    }

    public static void reset(Context c) {
        File f = current(c);
        if (f.isFile()) f.delete();
    }

    private static byte[] readBytes(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[64 * 1024];
        int n;
        int total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > MAX_BYTES) throw new IOException("文件太大（超过 32MB）");
            bo.write(buf, 0, n);
        }
        return bo.toByteArray();
    }

    /** Decodes UTF-8 by default, but honours a declared gb18030/gbk charset (common for Chinese pages). */
    private static String decode(byte[] bytes) {
        Charset cs = UTF8;
        try {
            int headLen = Math.min(bytes.length, 4096);
            String head = new String(bytes, 0, headLen, Charset.forName("ISO-8859-1")).toLowerCase(Locale.US);
            int i = head.indexOf("charset=");
            if (i >= 0) {
                int p = i + 8;
                int end = p;
                while (end < head.length() && end - p < 16) {
                    char ch = head.charAt(end);
                    if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '-') end++;
                    else break;
                }
                String name = head.substring(p, end);
                if (name.startsWith("gb")) cs = Charset.forName("GB18030");
            }
        } catch (Throwable ignored) {}
        return new String(bytes, cs);
    }
}

package com.us.drivepanel;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {

    public static final String PREFS_NAME = "us_drive_panel_prefs";
    public static final String APP_NAME = "US Drive Panel";
    public static final String APP_VERSION = "1.0";

    private static final int REQ_READ_STORAGE = 3102;

    private SharedPreferences prefs;
    private Handler mainHandler;
    private FrameLayout rootContainer;
    private DrivePanel drivePanel;
    private long lastBackPressTime = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) {
            getActionBar().hide();
        }

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        mainHandler = new Handler(Looper.getMainLooper());
        installCrashLogger();
        cleanAppCache(false);

        rootContainer = new FrameLayout(this);
        rootContainer.setBackgroundColor(Color.parseColor("#0F172A"));
        rootContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applySafeInsets(rootContainer);

        drivePanel = new DrivePanel(this);
        rootContainer.addView(drivePanel.getView());
        setContentView(rootContainer);

        drivePanel.onPanelOpened();
        focusViewAndAnnounce(drivePanel.getTopFocusView(), null);
    }

    @Override
    protected void onDestroy() {
        cleanAppCache(false);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (drivePanel != null && drivePanel.handleBack()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackPressTime < 2000) {
            cleanAppCache(false);
            super.onBackPressed();
        } else {
            lastBackPressTime = now;
            toast("Press Back again to exit");
        }
    }

    private void applySafeInsets(View target) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            target.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    v.setPadding(
                            insets.getSystemWindowInsetLeft(),
                            insets.getSystemWindowInsetTop(),
                            insets.getSystemWindowInsetRight(),
                            insets.getSystemWindowInsetBottom()
                    );
                    return insets;
                }
            });
        }
    }

    // ==================== AUTOMATIC CACHE CLEANER ====================

    public long cleanAppCache(boolean keepTempDir) {
        long freed = 0L;
        try {
            File cache = getCacheDir();
            if (cache != null && cache.exists()) {
                freed += deleteDirContents(cache, keepTempDir ? "apk_install" : null);
            }
        } catch (final Exception ignored) {}
        try {
            File extCache = getExternalCacheDir();
            if (extCache != null && extCache.exists()) {
                freed += deleteDirContents(extCache, null);
            }
        } catch (final Exception ignored) {}
        return freed;
    }

    private long deleteDirContents(File dir, String skipFolderName) {
        long bytes = 0L;
        if (dir == null || !dir.exists()) return 0L;
        File[] children = dir.listFiles();
        if (children == null) return 0L;
        for (File child : children) {
            if (skipFolderName != null && child.isDirectory() && skipFolderName.equals(child.getName())) {
                continue;
            }
            bytes += deleteRecursive(child);
        }
        return bytes;
    }

    private long deleteRecursive(File f) {
        if (f == null || !f.exists()) return 0L;
        long bytes = 0L;
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list != null) {
                for (File c : list) bytes += deleteRecursive(c);
            }
            f.delete();
        } else {
            bytes = f.length();
            f.delete();
        }
        return bytes;
    }

    // ==================== ACCESSIBILITY FOCUS & SINGLE-READ TOASTS ====================

    public void announce(final String msg, final boolean longToast) {
        if (msg == null || msg.trim().isEmpty()) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (isFinishing()) return;
                Toast.makeText(MainActivity.this, msg,
                        longToast ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
            }
        });
    }

    public void toast(final String msg) {
        announce(msg, false);
    }

    public void toastLong(final String msg) {
        announce(msg, true);
    }

    public void focusViewAndAnnounce(final View focusTarget, final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (isFinishing()) return;
                if (focusTarget != null) {
                    focusTarget.setFocusable(true);
                    focusTarget.setFocusableInTouchMode(true);
                    focusTarget.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            try {
                                focusTarget.requestFocus();
                                focusTarget.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED);
                                if (Build.VERSION.SDK_INT >= 21) {
                                    focusTarget.performAccessibilityAction(
                                            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
                                }
                            } catch (final Exception ignored) {}
                        }
                    }, 100);
                }
                if (msg != null && !msg.trim().isEmpty()) {
                    mainHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (!isFinishing()) {
                                announce(msg, false);
                            }
                        }
                    }, 380);
                }
            }
        });
    }

    // ==================== PHONE STORAGE ACCESS ====================

    public boolean hasPhoneStorageAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                if (Environment.isExternalStorageManager()) {
                    File root = Environment.getExternalStorageDirectory();
                    return root != null && root.exists() && root.listFiles() != null;
                }
                return false;
            } catch (final Exception ignored) {
                return false;
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public void promptPhoneStoragePermission() {
        if (Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("Phone Storage Access")
                    .setMessage("Allow All Files Access so US Drive Panel can browse your phone storage folders directly.")
                    .setPositiveButton("Allow Access", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            try {
                                Intent intent = new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION");
                                intent.setData(Uri.parse("package:" + getPackageName()));
                                startActivity(intent);
                                toastLong("Turn on Allow access to manage all files, then press Back");
                            } catch (final Exception e) {
                                try {
                                    startActivity(new Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"));
                                } catch (final Exception ex) {
                                    toast("Open Settings > Apps > US Drive Panel > Permissions to enable storage");
                                }
                            }
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            }, REQ_READ_STORAGE);
        }
    }

    // ==================== ERROR LOGGER ====================

    private void installCrashLogger() {
        final Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                logAppError("Crash(" + t.getName() + ")", e);
                if (defaultHandler != null) defaultHandler.uncaughtException(t, e);
            }
        });
    }

    public void logAppError(String source, Throwable t) {
        StringWriter sw = new StringWriter();
        if (t != null) t.printStackTrace(new PrintWriter(sw));
        logAppError(source, sw.toString());
    }

    public void logAppError(String source, String detail) {
        try {
            String dateStr = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).format(new Date());
            String entry = "--- " + dateStr + " [" + source + "] ---\n" + detail + "\n\n";
            String old = prefs.getString("app_error_logs", "");
            String combined = entry + old;
            if (combined.length() > 15000) combined = combined.substring(0, 15000);
            prefs.edit().putString("app_error_logs", combined).apply();
        } catch (final Exception ignored) {}
    }

    public String getAppErrorLogs() {
        return prefs.getString("app_error_logs", "");
    }

    public void clearAppErrorLogs() {
        prefs.edit().remove("app_error_logs").apply();
    }

    public String getAppVersionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                return pi.versionName.trim();
            }
        } catch (final Exception ignored) {}
        return APP_VERSION;
    }

    // ==================== SHARED UI & STORAGE UTILITIES (COMPATIBLE WITH US MASTER PANEL) ====================

    public SharedPreferences getPrefs() {
        return prefs;
    }

    public Handler getMainHandler() {
        return mainHandler;
    }

    public void openInBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (final Exception e) {
            logAppError("OpenBrowser", e);
            toast("Could not open browser: " + e.getMessage());
        }
    }

    public void copyToClipboard(String label, String text, String toastMsg) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
                if (toastMsg != null && !toastMsg.isEmpty()) toast(toastMsg);
            }
        } catch (final Exception e) {
            logAppError("Clipboard", e);
            toast("Copy failed: " + e.getMessage());
        }
    }

    public void showCopyLinkDialog(String title, final String url) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(12), dp(16), dp(8));

        final EditText etLink = new EditText(this);
        etLink.setText(url);
        etLink.setTextIsSelectable(true);
        etLink.setKeyListener(null);
        etLink.setTextSize(13);
        box.addView(etLink);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Copy Link", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        copyToClipboard(title, url, "Link copied successfully");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    public EditText makeStyledInput(String hint, boolean isPassword) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setTextColor(Color.WHITE);
        et.setSingleLine(true);
        if (isPassword) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        et.setBackground(bg);
        return et;
    }

    public LinearLayout makeHeaderBar(String title, String subtitle) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setBackgroundColor(Color.parseColor("#1E293B"));
        header.setPadding(dp(16), dp(14), dp(16), dp(12));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(Color.parseColor("#38BDF8"));
        tvTitle.setTextSize(19);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setFocusable(true);
        tvTitle.setFocusableInTouchMode(true);
        header.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(this);
            tvSub.setText(subtitle);
            tvSub.setTextColor(Color.parseColor("#CBD5E1"));
            tvSub.setTextSize(13);
            tvSub.setGravity(Gravity.CENTER);
            tvSub.setPadding(0, dp(4), 0, 0);
            header.addView(tvSub);
        }
        return header;
    }

    public View getHeaderFocusView(LinearLayout header) {
        if (header != null && header.getChildCount() > 0) {
            return header.getChildAt(0);
        }
        return header;
    }

    public Button makeBottomButton(String text, String hexColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(4), dp(12), dp(4), dp(12));
        styleButtonBg(b, hexColor);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        b.setLayoutParams(lp);
        return b;
    }

    public Button makeMenuButton(String text, String hexColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        styleButtonBg(b, hexColor);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, dp(5));
        b.setLayoutParams(lp);
        return b;
    }

    public void styleButtonBg(Button b, String hexColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(hexColor));
        gd.setCornerRadius(dp(10));
        b.setBackground(gd);
    }

    public void saveBytesToDownloads(String fileName, byte[] data, String mimeType) throws Exception {
        File tmp = new File(getCacheDir(), "tmp_dl_" + System.currentTimeMillis());
        FileOutputStream fos = new FileOutputStream(tmp);
        fos.write(data);
        fos.flush();
        fos.close();
        try {
            saveTempFileToDownloads(tmp, fileName, mimeType, false);
        } finally {
            tmp.delete();
        }
    }

    public File saveTempFileToDownloads(File tempFile, String fileName, String mimeType, boolean keepTemp) throws Exception {
        if (tempFile == null || !tempFile.exists()) {
            throw new Exception("Temporary file missing");
        }
        String safeMime = (mimeType == null || mimeType.isEmpty()) ? "application/octet-stream" : mimeType;

        try {
            File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null) {
                if (!dir.exists()) dir.mkdirs();
                File out = new File(dir, fileName);
                copyFileStream(tempFile, new FileOutputStream(out));
                if (!keepTemp) tempFile.delete();
                return out;
            }
        } catch (final Exception directErr) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                if (!keepTemp) tempFile.delete();
                throw directErr;
            }
        }

        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            values.put(MediaStore.Downloads.MIME_TYPE, safeMime);
            values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("MediaStore insert failed");
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) throw new Exception("OutputStream unavailable");
            copyFileStream(tempFile, os);
            if (!keepTemp) tempFile.delete();
            return null;
        } catch (final Exception msErr) {
            if (!keepTemp) tempFile.delete();
            throw msErr;
        }
    }

    public void copyFileStream(File src, OutputStream dst) throws Exception {
        FileInputStream fis = new FileInputStream(src);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                dst.write(buf, 0, n);
            }
            dst.flush();
        } finally {
            try { fis.close(); } catch (final Exception ignored) {}
            try { dst.close(); } catch (final Exception ignored) {}
        }
    }

    public byte[] readAllBytes(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    public String formatSize(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
        }
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    public int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

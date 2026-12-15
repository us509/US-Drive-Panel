package com.us.drivepanel;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Environment;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.ProtocolException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class DrivePanel {

    private static final String DRIVE_API_BASE = "https://www.googleapis.com/drive/v3";
    private static final String DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3";
    private static final String OAUTH_TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String CLOUD_CONSOLE_URL = "https://console.cloud.google.com/apis/credentials";
    private static final String OAUTH_PLAYGROUND_URL = "https://developers.google.com/oauthplayground/";
    private static final String APPS_SCRIPT_URL = "https://script.google.com";
    private static final String FOLDER_MIME = "application/vnd.google-apps.folder";
    private static final String[] MONTHS = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    private final MainActivity activity;
    private final SharedPreferences prefs;

    private FrameLayout rootContainer;
    private final List<View> backStackViews = new ArrayList<View>();
    private final List<String> backStackTitles = new ArrayList<String>();
    private final List<View> backStackFocus = new ArrayList<View>();

    private TextView tvTitle;
    private TextView tvStatus;
    private TextView tvUserName;

    // Temporary mode selected on Login screen ("api" or "script")
    private String selectedLoginMode = "api";

    public DrivePanel(MainActivity activity) {
        this.activity = activity;
        this.prefs = activity.getPrefs();
        this.selectedLoginMode = prefs.getString("gd_mode", "api");
        if (!"script".equals(this.selectedLoginMode)) this.selectedLoginMode = "api";

        rootContainer = new FrameLayout(activity);
        rootContainer.setBackgroundColor(Color.parseColor("#0F172A"));
        rootContainer.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        renderRootScreen(null);
    }

    public boolean isLoggedIn() {
        String mode = getActiveMode();
        if ("script".equals(mode)) {
            return !prefs.getString("gd_script_url", "").trim().isEmpty()
                    && !prefs.getString("gd_script_secret", "").trim().isEmpty();
        }
        return !prefs.getString("gd_client_id", "").trim().isEmpty()
                && !prefs.getString("gd_client_secret", "").trim().isEmpty()
                && !prefs.getString("gd_refresh_token", "").trim().isEmpty();
    }

    public void onPanelOpened() {
        if (!isLoggedIn()) {
            renderRootScreen(null);
        }
    }

    public View getView() {
        return rootContainer;
    }

    public View getTopFocusView() {
        if (!backStackFocus.isEmpty()) {
            return backStackFocus.get(backStackFocus.size() - 1);
        }
        return tvTitle;
    }

    // ==================== STEP-BY-STEP BACK STACK (PHONE BACK BUTTON) ====================

    public boolean handleBack() {
        if (backStackViews.size() > 1) {
            backStackViews.remove(backStackViews.size() - 1);
            backStackTitles.remove(backStackTitles.size() - 1);
            backStackFocus.remove(backStackFocus.size() - 1);
            int idx = backStackViews.size() - 1;
            rootContainer.removeAllViews();
            rootContainer.addView(backStackViews.get(idx));
            activity.focusViewAndAnnounce(backStackFocus.get(idx), null);
            return true;
        }
        return false;
    }

    private void popSilent(int count) {
        for (int i = 0; i < count; i++) {
            if (backStackViews.size() > 1) {
                backStackViews.remove(backStackViews.size() - 1);
                backStackTitles.remove(backStackTitles.size() - 1);
                backStackFocus.remove(backStackFocus.size() - 1);
            }
        }
    }

    private void setRootView(View v, View focusTarget, String title, String announceMsg) {
        backStackViews.clear();
        backStackTitles.clear();
        backStackFocus.clear();
        backStackViews.add(v);
        backStackTitles.add(title);
        backStackFocus.add(focusTarget);
        rootContainer.removeAllViews();
        rootContainer.addView(v);
        activity.focusViewAndAnnounce(focusTarget, announceMsg);
    }

    private void pushSubView(View v, View focusTarget, String title, String announceMsg) {
        backStackViews.add(v);
        backStackTitles.add(title);
        backStackFocus.add(focusTarget);
        rootContainer.removeAllViews();
        rootContainer.addView(v);
        activity.focusViewAndAnnounce(focusTarget, announceMsg);
    }

    private void replaceTopSubView(View v, View focusTarget, String title, String announceMsg) {
        if (backStackViews.size() > 1) {
            int idx = backStackViews.size() - 1;
            backStackViews.set(idx, v);
            backStackTitles.set(idx, title);
            backStackFocus.set(idx, focusTarget);
            rootContainer.removeAllViews();
            rootContainer.addView(v);
            activity.focusViewAndAnnounce(focusTarget, announceMsg);
        } else {
            pushSubView(v, focusTarget, title, announceMsg);
        }
    }

    private void popToRoot(String announceMsg) {
        while (backStackViews.size() > 1) {
            backStackViews.remove(backStackViews.size() - 1);
            backStackTitles.remove(backStackTitles.size() - 1);
            backStackFocus.remove(backStackFocus.size() - 1);
        }
        if (!backStackViews.isEmpty()) {
            rootContainer.removeAllViews();
            rootContainer.addView(backStackViews.get(0));
            activity.focusViewAndAnnounce(backStackFocus.get(0), announceMsg);
        }
    }

    private void renderRootScreen(String announceMsg) {
        if (!isLoggedIn()) {
            View v = buildLoginView();
            setRootView(v, tvTitle, "Google Drive Login", announceMsg);
        } else {
            View v = buildLoggedInView();
            setRootView(v, tvTitle, "Google Drive Admin Panel", announceMsg);
            refreshAccountInfoInBackground(false);
        }
    }

    // ==================== 1. DUAL-MODE LOGIN SCREEN (DRIVE API + APPS SCRIPT) ====================

    private View buildLoginView() {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        page.addView(makePanelHeader("Not Connected", "#FACC15", "Not Logged In"));

        ScrollView sv = new ScrollView(activity);
        sv.setFillViewport(true);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(activity.dp(18), activity.dp(16), activity.dp(18), activity.dp(16));

        boolean isScript = "script".equals(selectedLoginMode);

        Button btnToggleMode = activity.makeMenuButton(
                isScript ? "Mode: Apps Script Bridge (Tap to switch)"
                        : "Mode: Official Drive API (Tap to switch)",
                "#0F766E");
        btnToggleMode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedLoginMode = "script".equals(selectedLoginMode) ? "api" : "script";
                View refreshed = buildLoginView();
                String modeLabel = "script".equals(selectedLoginMode)
                        ? "Apps Script Bridge mode selected"
                        : "Official Drive API mode selected";
                setRootView(refreshed, tvTitle, "Google Drive Login", modeLabel);
            }
        });
        body.addView(btnToggleMode);

        if (!isScript) {
            // Official Google Drive API OAuth2 Form
            final EditText etClientId = addLabeledInput(body, "Client ID",
                    "Paste Google Cloud Client ID", prefs.getString("gd_client_id", ""), false);
            final EditText etClientSecret = addLabeledInput(body, "Client Secret",
                    "Paste Google Cloud Client Secret", prefs.getString("gd_client_secret", ""), false);
            final EditText etRefresh = addLabeledInput(body, "Refresh Token",
                    "Paste OAuth2 Refresh Token", prefs.getString("gd_refresh_token", ""), false);

            Button btnLogin = activity.makeMenuButton("Save & Login (Drive API)", "#059669");
            btnLogin.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String cid = etClientId.getText().toString().trim();
                    String csec = etClientSecret.getText().toString().trim();
                    String rtok = etRefresh.getText().toString().trim();
                    if (cid.isEmpty() || csec.isEmpty() || rtok.isEmpty()) {
                        activity.toast("Please fill Client ID, Client Secret, and Refresh Token");
                        return;
                    }
                    verifyAndLoginApi(cid, csec, rtok);
                }
            });
            body.addView(btnLogin);

            Button btnCloud = activity.makeMenuButton("Open Google Cloud Console", "#0284C7");
            btnCloud.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { activity.openInBrowser(CLOUD_CONSOLE_URL); }
            });
            body.addView(btnCloud);

            Button btnPlay = activity.makeMenuButton("Get Refresh Token (OAuth Playground)", "#7C3AED");
            btnPlay.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { activity.openInBrowser(OAUTH_PLAYGROUND_URL); }
            });
            body.addView(btnPlay);
        } else {
            // Google Apps Script Bridge Form
            final EditText etUrl = addLabeledInput(body, "Apps Script Web App URL",
                    "https://script.google.com/macros/s/.../exec", prefs.getString("gd_script_url", ""), false);
            final EditText etSecret = addLabeledInput(body, "Secret Password",
                    "Your bridge secret password", prefs.getString("gd_script_secret", ""), true);

            Button btnLogin = activity.makeMenuButton("Save & Login (Apps Script)", "#059669");
            btnLogin.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String url = etUrl.getText().toString().trim();
                    String sec = etSecret.getText().toString().trim();
                    if (url.isEmpty() || sec.isEmpty()) {
                        activity.toast("Please enter Web App URL and Secret Password");
                        return;
                    }
                    verifyAndLoginScript(url, sec);
                }
            });
            body.addView(btnLogin);

            Button btnOpenScript = activity.makeMenuButton("Open Google Apps Script", "#0284C7");
            btnOpenScript.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { activity.openInBrowser(APPS_SCRIPT_URL); }
            });
            body.addView(btnOpenScript);

            Button btnCopyScript = activity.makeMenuButton("Copy Bridge Script Code", "#7C3AED");
            btnCopyScript.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activity.copyToClipboard("USDriveBridge.gs", getBridgeScriptCode(),
                            "Bridge script copied successfully");
                }
            });
            body.addView(btnCopyScript);

            Button btnDlScript = activity.makeMenuButton("Download USDriveBridge.gs", "#334155");
            btnDlScript.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        activity.saveBytesToDownloads("USDriveBridge.gs",
                                getBridgeScriptCode().getBytes(StandardCharsets.UTF_8),
                                "text/plain");
                        activity.toastLong("USDriveBridge.gs downloaded successfully");
                    } catch (final Exception e) {
                        activity.logAppError("SaveBridgeScript", e);
                        activity.toast("Save failed: " + e.getMessage());
                    }
                }
            });
            body.addView(btnDlScript);
        }

        sv.addView(body);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
        return page;
    }

    private void verifyAndLoginApi(final String clientId, final String clientSecret, final String refreshToken) {
        setStatusUI("Verifying Drive API...", "#FACC15");
        activity.toast("Verifying Google Drive API credentials, please wait");

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String accessToken = exchangeRefreshToken(clientId, clientSecret, refreshToken);
                    ApiRes res = httpRequest("GET",
                            DRIVE_API_BASE + "/about?fields=user(displayName,emailAddress),storageQuota(limit,usage,usageInDrive,usageInDriveTrash)",
                            null, accessToken, null);
                    if (res.code < 200 || res.code >= 300) {
                        throw new Exception("Drive API HTTP " + res.code + ": " + res.body);
                    }
                    JSONObject json = new JSONObject(res.body);
                    JSONObject user = json.optJSONObject("user");
                    JSONObject quota = json.optJSONObject("storageQuota");
                    final String email = user != null ? user.optString("emailAddress", "Google User") : "Google User";
                    long used = quota != null ? safeLong(quota.optString("usage", "0")) : 0L;
                    long limit = quota != null ? safeLong(quota.optString("limit", "0")) : 0L;

                    prefs.edit()
                            .putString("gd_mode", "api")
                            .putString("gd_client_id", clientId)
                            .putString("gd_client_secret", clientSecret)
                            .putString("gd_refresh_token", refreshToken)
                            .putString("gd_user_email", email)
                            .putLong("gd_storage_used", used)
                            .putLong("gd_storage_limit", limit)
                            .apply();

                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            renderRootScreen("Login saved successfully as " + email);
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("DriveApiLogin", e);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setStatusUI("Login Failed", "#F87171");
                            activity.toastLong("Drive API login failed: " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void verifyAndLoginScript(final String scriptUrl, final String secret) {
        setStatusUI("Verifying Apps Script...", "#FACC15");
        activity.toast("Verifying Apps Script Bridge, please wait");

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONObject req = new JSONObject();
                    req.put("secret", secret);
                    req.put("action", "info");
                    JSONObject resp = callAppsScriptRaw(scriptUrl, req);
                    if (!resp.optBoolean("ok", false)) {
                        throw new Exception(resp.optString("error", "Verification failed"));
                    }
                    final String email = resp.optString("email", resp.optString("name", "Drive User"));
                    long used = resp.optLong("used", 0L);
                    long limit = resp.optLong("limit", 0L);

                    prefs.edit()
                            .putString("gd_mode", "script")
                            .putString("gd_script_url", scriptUrl)
                            .putString("gd_script_secret", secret)
                            .putString("gd_user_email", email)
                            .putLong("gd_storage_used", used)
                            .putLong("gd_storage_limit", limit)
                            .apply();

                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            renderRootScreen("Login saved successfully as " + email);
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("AppsScriptLogin", e);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setStatusUI("Login Failed", "#F87171");
                            activity.toastLong("Apps Script login failed: " + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    // ==================== 2. CLEAN LOGGED-IN MAIN SCREEN ====================

    private LinearLayout makePanelHeader(String status, String statusColor, String userLine) {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setBackgroundColor(Color.parseColor("#1E293B"));
        header.setPadding(activity.dp(16), activity.dp(14), activity.dp(16), activity.dp(12));

        tvTitle = new TextView(activity);
        tvTitle.setText("Google Drive Admin Panel");
        tvTitle.setTextColor(Color.parseColor("#38BDF8"));
        tvTitle.setTextSize(20);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setFocusable(true);
        tvTitle.setFocusableInTouchMode(true);
        header.addView(tvTitle);

        tvStatus = new TextView(activity);
        tvStatus.setText("Status: " + status);
        tvStatus.setTextColor(Color.parseColor(statusColor));
        tvStatus.setTextSize(14);
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(0, activity.dp(4), 0, activity.dp(2));
        tvStatus.setFocusable(true);
        tvStatus.setFocusableInTouchMode(true);
        header.addView(tvStatus);

        tvUserName = new TextView(activity);
        tvUserName.setText(userLine);
        tvUserName.setTextColor(Color.parseColor("#CBD5E1"));
        tvUserName.setTextSize(13);
        tvUserName.setGravity(Gravity.CENTER);
        header.addView(tvUserName);

        return header;
    }

    private View buildLoggedInView() {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        String modeTag = "script".equals(getActiveMode()) ? "Apps Script" : "Drive API";
        String email = prefs.getString("gd_user_email", "Google Drive User");
        long used = prefs.getLong("gd_storage_used", 0L);
        long limit = prefs.getLong("gd_storage_limit", 0L);
        String userLine = "User: " + email
                + (limit > 0 ? ("\nStorage: " + activity.formatSize(used) + " / " + activity.formatSize(limit)) : "");

        page.addView(makePanelHeader("Connected (" + modeTag + ")", "#4ADE80", userLine));

        View spacer = new View(activity);
        page.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        View divider = new View(activity);
        divider.setBackgroundColor(Color.parseColor("#334155"));
        page.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(1)));

        // Bottom 1 Row, 4 Buttons: Create Folder | My Files | Upload | Account
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.parseColor("#0B1120"));
        bar.setPadding(activity.dp(4), activity.dp(10), activity.dp(4), activity.dp(10));

        Button btnCreate = activity.makeBottomButton("Create Folder", "#0284C7");
        Button btnFiles = activity.makeBottomButton("My Files", "#059669");
        Button btnUpload = activity.makeBottomButton("Upload", "#7C3AED");
        Button btnAccount = activity.makeBottomButton("Account", "#334155");

        btnCreate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showCreateFolderDialog("root", "My Drive", false); }
        });

        btnFiles.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openDriveFolder("root", "My Drive", null, false, null);
            }
        });

        btnUpload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startPhoneStorageUpload("root", "My Drive");
            }
        });

        btnAccount.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { openAccountSubScreen(); }
        });

        bar.addView(btnCreate);
        bar.addView(btnFiles);
        bar.addView(btnUpload);
        bar.addView(btnAccount);

        page.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return page;
    }

    // ==================== 3. CREATE FOLDER ====================

    private void showCreateFolderDialog(final String parentId, final String parentName, final boolean refreshListAfter) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(10));

        final EditText etName = new EditText(activity);
        etName.setHint("Folder Name");
        etName.setSingleLine(true);
        box.addView(etName);

        new AlertDialog.Builder(activity)
                .setTitle("Create Folder in " + parentName)
                .setView(box)
                .setPositiveButton("Create", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String name = etName.getText().toString().trim();
                        if (name.isEmpty()) {
                            activity.toast("Please enter a folder name");
                            return;
                        }
                        createFolderInDrive(parentId, parentName, name, refreshListAfter);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void createFolderInDrive(
            final String parentId, final String parentName, final String folderName, final boolean refreshListAfter) {

        setStatusUI("Creating " + folderName + "...", "#FACC15");
        activity.toast("Creating folder " + folderName + ", please wait");

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", "create_folder");
                        req.put("parentId", parentId);
                        req.put("name", folderName);
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) {
                            throw new Exception(resp.optString("error", "Create failed"));
                        }
                    } else {
                        String token = getValidAccessToken();
                        JSONObject body = new JSONObject();
                        body.put("name", folderName);
                        body.put("mimeType", FOLDER_MIME);
                        JSONArray parents = new JSONArray();
                        parents.put(parentId);
                        body.put("parents", parents);
                        ApiRes res = httpRequest("POST", DRIVE_API_BASE + "/files", body.toString(), token, null);
                        if (res.code < 200 || res.code >= 300) {
                            throw new Exception("HTTP " + res.code);
                        }
                    }

                    setStatusUI("Created: " + folderName, "#4ADE80");
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (refreshListAfter) {
                                openDriveFolder(parentId, parentName, null, true,
                                        "Folder " + folderName + " created successfully");
                            } else {
                                activity.toast("Folder " + folderName + " created successfully");
                            }
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("CreateFolder", e);
                    setStatusUI("Create Folder Failed", "#F87171");
                    activity.toast("Create folder error: " + e.getMessage());
                }
            }
        }).start();
    }

    // ==================== 4. MY FILES BROWSER ====================

    private void openDriveFolder(
            final String folderId, final String folderName, final JSONObject folderMeta,
            final boolean replaceTop, final String doneMsg) {

        if (!replaceTop) activity.toast("Loading " + folderName + ", please wait");

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<JSONObject> items = fetchDriveFolderItems(folderId);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            showDriveFolderSubScreen(folderId, folderName, folderMeta, items, replaceTop, doneMsg);
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("ListDriveFiles", e);
                    activity.toastLong("Could not load files: " + e.getMessage());
                }
            }
        }).start();
    }

    private List<JSONObject> fetchDriveFolderItems(String folderId) throws Exception {
        List<JSONObject> out = new ArrayList<JSONObject>();
        if ("script".equals(getActiveMode())) {
            JSONObject req = new JSONObject();
            req.put("action", "list");
            req.put("folderId", folderId);
            JSONObject resp = callAppsScript(req);
            if (!resp.optBoolean("ok", false)) {
                throw new Exception(resp.optString("error", "List failed"));
            }
            JSONArray arr = resp.optJSONArray("files");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) out.add(o);
                }
            }
        } else {
            String token = getValidAccessToken();
            String q = "'" + folderId.replace("'", "\\'") + "' in parents and trashed = false";
            String fields = "files(id,name,mimeType,size,modifiedTime,shared,permissions(id,type))";
            String url = DRIVE_API_BASE + "/files?q=" + URLEncoder.encode(q, "UTF-8")
                    + "&fields=" + URLEncoder.encode(fields, "UTF-8")
                    + "&orderBy=" + URLEncoder.encode("folder,name", "UTF-8")
                    + "&pageSize=100";
            ApiRes res = httpRequest("GET", url, null, token, null);
            if (res.code < 200 || res.code >= 300) {
                throw new Exception("HTTP " + res.code + " " + res.body);
            }
            JSONArray arr = new JSONObject(res.body).optJSONArray("files");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject raw = arr.optJSONObject(i);
                    if (raw == null) continue;
                    JSONObject norm = new JSONObject();
                    String mime = raw.optString("mimeType", "application/octet-stream");
                    boolean isFolder = FOLDER_MIME.equals(mime);
                    boolean isPub = false;
                    JSONArray perms = raw.optJSONArray("permissions");
                    if (perms != null) {
                        for (int p = 0; p < perms.length(); p++) {
                            JSONObject pm = perms.optJSONObject(p);
                            if (pm != null && "anyone".equalsIgnoreCase(pm.optString("type", ""))) {
                                isPub = true;
                                break;
                            }
                        }
                    } else {
                        isPub = raw.optBoolean("shared", false);
                    }
                    norm.put("id", raw.optString("id", ""));
                    norm.put("name", raw.optString("name", ""));
                    norm.put("mimeType", mime);
                    norm.put("size", safeLong(raw.optString("size", "0")));
                    norm.put("modifiedTime", raw.optString("modifiedTime", ""));
                    norm.put("isFolder", isFolder);
                    norm.put("isPublic", isPub);
                    out.add(norm);
                }
            }
        }
        return out;
    }

    private void showDriveFolderSubScreen(
            final String folderId, final String folderName, final JSONObject folderMeta,
            final List<JSONObject> items, boolean replaceTop, String doneMsg) {

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout hdr = activity.makeHeaderBar(folderName, "Total Items: " + items.size());
        page.addView(hdr);

        if (items.isEmpty()) {
            TextView tvEmpty = new TextView(activity);
            tvEmpty.setText("This folder is empty.");
            tvEmpty.setTextColor(Color.parseColor("#CBD5E1"));
            tvEmpty.setTextSize(15);
            tvEmpty.setGravity(Gravity.CENTER);
            tvEmpty.setPadding(activity.dp(16), activity.dp(32), activity.dp(16), activity.dp(16));
            page.addView(tvEmpty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
        } else {
            final List<String> labels = new ArrayList<String>();
            for (JSONObject it : items) {
                boolean isDir = it.optBoolean("isFolder", false);
                String name = it.optString("name", "");
                String vis = it.optBoolean("isPublic", false) ? "Public" : "Private";
                String dt = formatIsoDate(it.optString("modifiedTime", ""));
                if (isDir) {
                    labels.add("[Folder] " + name + ", " + vis + ", " + dt);
                } else {
                    String sz = activity.formatSize(it.optLong("size", 0L));
                    labels.add(name + ", " + sz + ", " + vis + ", " + dt);
                }
            }

            ListView lv = new ListView(activity);
            lv.setBackgroundColor(Color.parseColor("#020617"));
            ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                    activity, android.R.layout.simple_list_item_1, labels) {
                @Override
                public View getView(int position, View convertView, ViewGroup parent) {
                    View v = super.getView(position, convertView, parent);
                    TextView tv = (TextView) v.findViewById(android.R.id.text1);
                    if (tv != null) {
                        tv.setTextColor(Color.parseColor("#E2E8F0"));
                        tv.setTextSize(14);
                        tv.setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12));
                    }
                    return v;
                }
            };
            lv.setAdapter(adapter);
            lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                    JSONObject item = items.get(pos);
                    if (item.optBoolean("isFolder", false)) {
                        openDriveFolder(item.optString("id", ""), item.optString("name", ""), item, false, null);
                    } else {
                        pushItemOptionsSubScreen(folderId, folderName, item, false);
                    }
                }
            });
            page.addView(lv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
        }

        View divider = new View(activity);
        divider.setBackgroundColor(Color.parseColor("#334155"));
        page.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(1)));

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.parseColor("#0B1120"));
        bar.setPadding(activity.dp(4), activity.dp(10), activity.dp(4), activity.dp(10));

        Button bNewFolder = activity.makeBottomButton("Create Folder", "#0284C7");
        bNewFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showCreateFolderDialog(folderId, folderName, true); }
        });
        bar.addView(bNewFolder);

        Button bUploadHere = activity.makeBottomButton("Upload Here", "#7C3AED");
        bUploadHere.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { startPhoneStorageUpload(folderId, folderName); }
        });
        bar.addView(bUploadHere);

        if (!"root".equals(folderId) && folderMeta != null) {
            Button bFolderOpt = activity.makeBottomButton("Folder Options", "#334155");
            bFolderOpt.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pushItemOptionsSubScreen("root", "My Drive", folderMeta, true);
                }
            });
            bar.addView(bFolderOpt);
        }

        page.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String announce = (doneMsg != null && !doneMsg.isEmpty()) ? doneMsg : null;
        if (replaceTop) {
            replaceTopSubView(page, activity.getHeaderFocusView(hdr), folderName, announce);
        } else {
            pushSubView(page, activity.getHeaderFocusView(hdr), folderName, announce);
        }
    }

    // ==================== 5. FILE & FOLDER OPTIONS SUB-SCREEN ====================

    private void pushItemOptionsSubScreen(
            final String parentFolderId, final String parentFolderName,
            final JSONObject item, final boolean openedFromInsideFolder) {

        final String itemId = item.optString("id", "");
        final String name = item.optString("name", "");
        final String mime = item.optString("mimeType", "application/octet-stream");
        final boolean isFolder = item.optBoolean("isFolder", false);
        final boolean isPublic = item.optBoolean("isPublic", false);
        final long size = item.optLong("size", 0L);

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        String sub = (isFolder ? "Folder" : activity.formatSize(size)) + "  |  " + (isPublic ? "Public" : "Private");
        LinearLayout hdr = activity.makeHeaderBar(name, sub);
        page.addView(hdr);

        ScrollView sv = new ScrollView(activity);
        sv.setFillViewport(true);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(16), activity.dp(16), activity.dp(16), activity.dp(16));

        if (!isFolder) {
            Button bDl = activity.makeMenuButton("Download File", "#059669");
            bDl.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { downloadDriveFile(itemId, name, mime, isPublic, size); }
            });
            box.addView(bDl);
        }

        Button bRename = activity.makeMenuButton(isFolder ? "Rename Folder" : "Rename File", "#0D9488");
        bRename.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRenameItemDialog(parentFolderId, parentFolderName, itemId, name, isFolder, openedFromInsideFolder);
            }
        });
        box.addView(bRename);

        Button bVis = activity.makeMenuButton(isPublic ? "Make Private" : "Make Public", "#D97706");
        bVis.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleItemVisibility(parentFolderId, parentFolderName, itemId, name, isFolder, !isPublic, openedFromInsideFolder);
            }
        });
        box.addView(bVis);

        Button bCopy = activity.makeMenuButton(isFolder ? "Copy Folder Link" : "Copy Direct Download Link", "#0284C7");
        bCopy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String link = isFolder
                        ? ("https://drive.google.com/drive/folders/" + itemId)
                        : ("https://drive.google.com/uc?export=download&id=" + itemId);
                activity.showCopyLinkDialog(isFolder ? "Folder Link" : "Direct Download Link (" + name + ")", link);
            }
        });
        box.addView(bCopy);

        Button bTrash = activity.makeMenuButton("Move to Trash", "#B45309");
        bTrash.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDeleteItem(parentFolderId, parentFolderName, itemId, name, isFolder, false, openedFromInsideFolder);
            }
        });
        box.addView(bTrash);

        Button bDelPerm = activity.makeMenuButton("Delete Permanently", "#DC2626");
        bDelPerm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmDeleteItem(parentFolderId, parentFolderName, itemId, name, isFolder, true, openedFromInsideFolder);
            }
        });
        box.addView(bDelPerm);

        sv.addView(box);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        pushSubView(page, activity.getHeaderFocusView(hdr), name, null);
    }

    private void downloadDriveFile(
            final String fileId, final String fileName, final String mimeType,
            final boolean isPublic, final long knownSize) {

        setStatusUI("Downloading " + fileName + "...", "#38BDF8");
        activity.toast("Downloading " + fileName + " in background, please wait");

        new Thread(new Runnable() {
            @Override
            public void run() {
                File tmp = new File(activity.getCacheDir(), "gd_dl_" + System.currentTimeMillis());
                try {
                    String outFileName = fileName;
                    String outMime = (mimeType == null || mimeType.isEmpty()) ? "application/octet-stream" : mimeType;

                    if ("script".equals(getActiveMode())) {
                        if (knownSize > 25L * 1024L * 1024L && isPublic) {
                            streamDirectPublicDriveFile(fileId, tmp, fileName);
                        } else {
                            JSONObject req = new JSONObject();
                            req.put("action", "download");
                            req.put("fileId", fileId);
                            JSONObject resp = callAppsScript(req);
                            if (!resp.optBoolean("ok", false)) {
                                if (resp.optBoolean("tooLarge", false) && isPublic) {
                                    streamDirectPublicDriveFile(fileId, tmp, fileName);
                                } else {
                                    throw new Exception(resp.optString("error", "Download failed"));
                                }
                            } else {
                                byte[] bytes = Base64.decode(resp.optString("contentBase64", ""), Base64.DEFAULT);
                                FileOutputStream fos = new FileOutputStream(tmp);
                                fos.write(bytes);
                                fos.flush();
                                fos.close();
                            }
                        }
                    } else {
                        String token = getValidAccessToken();
                        String dlUrl;
                        if (outMime.startsWith("application/vnd.google-apps.")) {
                            dlUrl = DRIVE_API_BASE + "/files/" + fileId + "/export?mimeType=application%2Fpdf";
                            if (!outFileName.toLowerCase(Locale.US).endsWith(".pdf")) {
                                outFileName = outFileName + ".pdf";
                            }
                            outMime = "application/pdf";
                        } else {
                            dlUrl = DRIVE_API_BASE + "/files/" + fileId + "?alt=media";
                        }

                        HttpURLConnection conn = (HttpURLConnection) new URL(dlUrl).openConnection();
                        conn.setRequestMethod("GET");
                        conn.setInstanceFollowRedirects(true);
                        conn.setConnectTimeout(25000);
                        conn.setReadTimeout(120000);
                        conn.setRequestProperty("Authorization", "Bearer " + token);
                        int code = conn.getResponseCode();
                        if (code < 200 || code >= 300) {
                            conn.disconnect();
                            throw new Exception("HTTP " + code);
                        }
                        long total = conn.getContentLength();
                        if (total <= 0) total = knownSize;
                        InputStream is = conn.getInputStream();
                        FileOutputStream fos = new FileOutputStream(tmp);
                        byte[] buf = new byte[16384];
                        long dl = 0L;
                        int lastPct = 0;
                        int n;
                        while ((n = is.read(buf)) != -1) {
                            fos.write(buf, 0, n);
                            dl += n;
                            if (total > 0) {
                                int pct = (int) ((dl * 100L) / total);
                                if (pct >= lastPct + 10) {
                                    lastPct = pct;
                                    setStatusUI("Downloading " + outFileName + " (" + pct + "%)...", "#38BDF8");
                                }
                            }
                        }
                        fos.flush();
                        fos.close();
                        is.close();
                        conn.disconnect();
                    }

                    String savedSize = activity.formatSize(tmp.length());
                    activity.saveTempFileToDownloads(tmp, outFileName, outMime, false);
                    setStatusUI("Downloaded: " + outFileName + " (" + savedSize + ")", "#4ADE80");
                    activity.toastLong(outFileName + " downloaded successfully");
                } catch (final Exception e) {
                    if (tmp.exists()) tmp.delete();
                    activity.logAppError("DownloadDriveFile", e);
                    setStatusUI("Download Failed", "#F87171");
                    activity.toastLong("Download failed: " + e.getMessage());
                }
            }
        }).start();
    }

    private void streamDirectPublicDriveFile(String fileId, File outFile, String label) throws Exception {
        String urlStr = "https://drive.google.com/uc?export=download&id=" + fileId;
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setInstanceFollowRedirects(true);
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(120000);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            throw new Exception("Direct HTTP " + code);
        }
        InputStream is = conn.getInputStream();
        FileOutputStream fos = new FileOutputStream(outFile);
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) != -1) {
            fos.write(buf, 0, n);
        }
        fos.flush();
        fos.close();
        is.close();
        conn.disconnect();
    }

    private void showRenameItemDialog(
            final String parentFolderId, final String parentFolderName,
            final String itemId, final String oldName, final boolean isFolder,
            final boolean openedFromInsideFolder) {

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(16), activity.dp(10), activity.dp(16), activity.dp(10));

        final EditText etNew = new EditText(activity);
        etNew.setText(oldName);
        etNew.setSingleLine(true);
        box.addView(etNew);

        new AlertDialog.Builder(activity)
                .setTitle(isFolder ? "Rename Folder" : "Rename File")
                .setView(box)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String newName = etNew.getText().toString().trim();
                        if (newName.isEmpty() || newName.equals(oldName)) return;
                        renameDriveItem(parentFolderId, parentFolderName, itemId, newName, isFolder, openedFromInsideFolder);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void renameDriveItem(
            final String parentFolderId, final String parentFolderName,
            final String itemId, final String newName, final boolean isFolder,
            final boolean openedFromInsideFolder) {

        activity.toast("Renaming to " + newName + ", please wait");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", "rename");
                        req.put("fileId", itemId);
                        req.put("newName", newName);
                        req.put("isFolder", isFolder);
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) {
                            throw new Exception(resp.optString("error", "Rename failed"));
                        }
                    } else {
                        String token = getValidAccessToken();
                        JSONObject body = new JSONObject();
                        body.put("name", newName);
                        ApiRes res = httpRequest("PATCH", DRIVE_API_BASE + "/files/" + itemId,
                                body.toString(), token, null);
                        if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                    }

                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            popSilent(openedFromInsideFolder ? 2 : 1);
                            openDriveFolder(parentFolderId, parentFolderName, null, true,
                                    "Renamed to " + newName + " successfully");
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("RenameDriveItem", e);
                    activity.toast("Rename error: " + e.getMessage());
                }
            }
        }).start();
    }

    private void toggleItemVisibility(
            final String parentFolderId, final String parentFolderName,
            final String itemId, final String name, final boolean isFolder,
            final boolean makePublic, final boolean openedFromInsideFolder) {

        activity.toast("Updating sharing permissions, please wait");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", "set_public");
                        req.put("fileId", itemId);
                        req.put("isFolder", isFolder);
                        req.put("isPublic", makePublic);
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) {
                            throw new Exception(resp.optString("error", "Permission change failed"));
                        }
                    } else {
                        String token = getValidAccessToken();
                        if (makePublic) {
                            JSONObject body = new JSONObject();
                            body.put("role", "reader");
                            body.put("type", "anyone");
                            ApiRes res = httpRequest("POST",
                                    DRIVE_API_BASE + "/files/" + itemId + "/permissions",
                                    body.toString(), token, null);
                            if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                        } else {
                            ApiRes listRes = httpRequest("GET",
                                    DRIVE_API_BASE + "/files/" + itemId + "/permissions?fields=permissions(id,type)",
                                    null, token, null);
                            if (listRes.code >= 200 && listRes.code < 300) {
                                JSONArray perms = new JSONObject(listRes.body).optJSONArray("permissions");
                                if (perms != null) {
                                    for (int i = 0; i < perms.length(); i++) {
                                        JSONObject p = perms.optJSONObject(i);
                                        if (p != null && "anyone".equalsIgnoreCase(p.optString("type", ""))) {
                                            httpRequest("DELETE",
                                                    DRIVE_API_BASE + "/files/" + itemId + "/permissions/" + p.optString("id", ""),
                                                    null, token, null);
                                        }
                                    }
                                }
                            }
                        }
                    }

                    final String stateStr = makePublic ? "Public" : "Private";
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            popSilent(openedFromInsideFolder ? 2 : 1);
                            openDriveFolder(parentFolderId, parentFolderName, null, true,
                                    name + " changed to " + stateStr + " successfully");
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("ToggleDriveVis", e);
                    activity.toast("Permission error: " + e.getMessage());
                }
            }
        }).start();
    }

    private void confirmDeleteItem(
            final String parentFolderId, final String parentFolderName,
            final String itemId, final String name, final boolean isFolder,
            final boolean permanent, final boolean openedFromInsideFolder) {

        String title = permanent ? "Delete Permanently" : "Move to Trash";
        String msg = permanent
                ? ("Permanently delete \"" + name + "\" from Google Drive? This cannot be undone.")
                : ("Move \"" + name + "\" to Google Drive Trash?");

        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(msg)
                .setPositiveButton("Confirm", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        deleteDriveItemNow(parentFolderId, parentFolderName, itemId, name, isFolder,
                                permanent, openedFromInsideFolder);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteDriveItemNow(
            final String parentFolderId, final String parentFolderName,
            final String itemId, final String name, final boolean isFolder,
            final boolean permanent, final boolean openedFromInsideFolder) {

        activity.toast((permanent ? "Deleting " : "Moving to trash ") + name + ", please wait");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String okMsg;
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", permanent ? "delete_permanent" : "trash");
                        req.put("fileId", itemId);
                        req.put("isFolder", isFolder);
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) {
                            throw new Exception(resp.optString("error", "Delete failed"));
                        }
                        if (permanent && !resp.optBoolean("permanent", false)) {
                            okMsg = name + " moved to Trash (Enable Drive API Service in Apps Script for permanent delete)";
                        } else {
                            okMsg = name + (permanent ? " deleted permanently" : " moved to Trash");
                        }
                    } else {
                        String token = getValidAccessToken();
                        if (permanent) {
                            ApiRes res = httpRequest("DELETE", DRIVE_API_BASE + "/files/" + itemId, null, token, null);
                            if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                            okMsg = name + " deleted permanently";
                        } else {
                            ApiRes res = httpRequest("PATCH", DRIVE_API_BASE + "/files/" + itemId,
                                    "{\"trashed\":true}", token, null);
                            if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                            okMsg = name + " moved to Trash";
                        }
                    }

                    refreshAccountInfoInBackground(false);
                    final String msgFinal = okMsg;
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            popSilent(openedFromInsideFolder ? 2 : 1);
                            openDriveFolder(parentFolderId, parentFolderName, null, true, msgFinal);
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("DeleteDriveItem", e);
                    activity.toast("Delete error: " + e.getMessage());
                }
            }
        }).start();
    }

    // ==================== 6. PURE PHONE STORAGE MULTI-FILE BACKGROUND UPLOAD ====================

    private void startPhoneStorageUpload(String targetFolderId, String targetFolderName) {
        if (!activity.hasPhoneStorageAccess()) {
            activity.promptPhoneStoragePermission();
            return;
        }
        File root = Environment.getExternalStorageDirectory();
        if (root == null || !root.exists() || root.listFiles() == null) {
            activity.promptPhoneStoragePermission();
            return;
        }
        pushPhoneStorageFolderView(targetFolderId, targetFolderName, root, new LinkedHashSet<File>());
    }

    private void pushPhoneStorageFolderView(
            final String targetFolderId, final String targetFolderName,
            final File currentDir, final Set<File> selectedFiles) {

        final File[] rawFiles = currentDir.listFiles();
        if (rawFiles == null) {
            activity.toast("Cannot read folder");
            return;
        }

        Arrays.sort(rawFiles, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                if (a.isDirectory() && !b.isDirectory()) return -1;
                if (!a.isDirectory() && b.isDirectory()) return 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        final List<File> entries = new ArrayList<File>();
        final List<String> labels = new ArrayList<String>();
        for (File f : rawFiles) {
            if (f.getName().startsWith(".")) continue;
            entries.add(f);
            if (f.isDirectory()) {
                labels.add("[Folder] " + f.getName());
            } else {
                labels.add((selectedFiles.contains(f) ? "[Checked] " : "") + f.getName()
                        + " (" + activity.formatSize(f.length()) + ")");
            }
        }

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        String dirTitle = currentDir.equals(Environment.getExternalStorageDirectory())
                ? "Phone Storage"
                : currentDir.getName();

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setBackgroundColor(Color.parseColor("#1E293B"));
        header.setPadding(activity.dp(16), activity.dp(14), activity.dp(16), activity.dp(12));

        TextView tvDirTitle = new TextView(activity);
        tvDirTitle.setText(dirTitle);
        tvDirTitle.setTextColor(Color.parseColor("#38BDF8"));
        tvDirTitle.setTextSize(19);
        tvDirTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvDirTitle.setGravity(Gravity.CENTER);
        tvDirTitle.setFocusable(true);
        tvDirTitle.setFocusableInTouchMode(true);
        header.addView(tvDirTitle);

        final TextView tvCount = new TextView(activity);
        tvCount.setText("Selected: " + selectedFiles.size() + " file(s)  |  To: " + targetFolderName);
        tvCount.setTextColor(Color.parseColor("#CBD5E1"));
        tvCount.setTextSize(13);
        tvCount.setGravity(Gravity.CENTER);
        tvCount.setPadding(0, activity.dp(4), 0, 0);
        header.addView(tvCount);
        page.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ListView lv = new ListView(activity);
        lv.setBackgroundColor(Color.parseColor("#020617"));
        final ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                activity, android.R.layout.simple_list_item_1, labels) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                TextView tv = (TextView) v.findViewById(android.R.id.text1);
                if (tv != null) {
                    tv.setTextColor(Color.parseColor("#E2E8F0"));
                    tv.setTextSize(14);
                    tv.setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12));
                }
                return v;
            }
        };
        lv.setAdapter(adapter);
        page.addView(lv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        View divider = new View(activity);
        divider.setBackgroundColor(Color.parseColor("#334155"));
        page.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(1)));

        LinearLayout bottomBar = new LinearLayout(activity);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setBackgroundColor(Color.parseColor("#0B1120"));
        bottomBar.setPadding(activity.dp(6), activity.dp(10), activity.dp(6), activity.dp(10));

        final Button bDone = activity.makeBottomButton("Done (" + selectedFiles.size() + ")", "#059669");
        Button bCancel = activity.makeBottomButton("Cancel", "#475569");
        bottomBar.addView(bDone);
        bottomBar.addView(bCancel);
        page.addView(bottomBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                File clicked = entries.get(pos);
                if (clicked.isDirectory()) {
                    pushPhoneStorageFolderView(targetFolderId, targetFolderName, clicked, selectedFiles);
                } else {
                    if (selectedFiles.contains(clicked)) {
                        selectedFiles.remove(clicked);
                        labels.set(pos, clicked.getName() + " (" + activity.formatSize(clicked.length()) + ")");
                        activity.toast("Unchecked " + clicked.getName() + ". " + selectedFiles.size() + " selected.");
                    } else {
                        selectedFiles.add(clicked);
                        labels.set(pos, "[Checked] " + clicked.getName() + " (" + activity.formatSize(clicked.length()) + ")");
                        activity.toast("Checked " + clicked.getName() + ". " + selectedFiles.size() + " selected.");
                    }
                    adapter.notifyDataSetChanged();
                    tvCount.setText("Selected: " + selectedFiles.size() + " file(s)  |  To: " + targetFolderName);
                    bDone.setText("Done (" + selectedFiles.size() + ")");
                }
            }
        });

        bDone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedFiles.isEmpty()) {
                    activity.toast("Please select at least one file");
                    return;
                }
                confirmUploadFiles(targetFolderId, targetFolderName, new ArrayList<File>(selectedFiles));
            }
        });

        bCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { popToRoot("Upload canceled"); }
        });

        pushSubView(page, tvDirTitle, dirTitle, null);
    }

    private void confirmUploadFiles(final String targetFolderId, final String targetFolderName, final List<File> files) {
        StringBuilder preview = new StringBuilder();
        preview.append("Upload ").append(files.size()).append(" file(s) to \"")
                .append(targetFolderName).append("\"?\n\n");
        for (int i = 0; i < Math.min(files.size(), 10); i++) {
            File f = files.get(i);
            preview.append("- ").append(f.getName())
                    .append(" (").append(activity.formatSize(f.length())).append(")\n");
        }
        if (files.size() > 10) preview.append("...and ").append(files.size() - 10).append(" more");

        new AlertDialog.Builder(activity)
                .setTitle("Confirm Upload")
                .setMessage(preview.toString())
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        popToRoot(null);
                        uploadFilesInBackground(targetFolderId, targetFolderName, files);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void uploadFilesInBackground(final String targetFolderId, final String targetFolderName, final List<File> files) {
        final int total = files.size();
        setStatusUI("Uploading 0/" + total + " to " + targetFolderName + "...", "#FACC15");
        activity.toast("Uploading " + total + " files to " + targetFolderName + " in background");

        new Thread(new Runnable() {
            @Override
            public void run() {
                int success = 0;
                String lastErr = "";
                for (int i = 0; i < total; i++) {
                    File f = files.get(i);
                    String fName = f.getName();
                    try {
                        setStatusUI("Uploading " + (i + 1) + "/" + total + ": " + fName, "#38BDF8");
                        if ("script".equals(getActiveMode())) {
                            if (f.length() > 35L * 1024L * 1024L) {
                                throw new Exception(fName + " is over 35 MB. Switch to Official Drive API mode for large files.");
                            }
                            FileInputStream fis = new FileInputStream(f);
                            byte[] data = activity.readAllBytes(fis);
                            fis.close();
                            JSONObject req = new JSONObject();
                            req.put("action", "upload");
                            req.put("parentId", targetFolderId);
                            req.put("name", fName);
                            req.put("mimeType", guessMimeType(fName));
                            req.put("contentBase64", Base64.encodeToString(data, Base64.NO_WRAP));
                            JSONObject resp = callAppsScript(req);
                            if (!resp.optBoolean("ok", false)) {
                                throw new Exception(resp.optString("error", "Upload failed"));
                            }
                        } else {
                            uploadLargeFileResumableApi(f, targetFolderId, i + 1, total);
                        }
                        success++;
                    } catch (final Exception e) {
                        lastErr = e.getMessage();
                        activity.logAppError("DriveUpload(" + fName + ")", e);
                    }
                }

                refreshAccountInfoInBackground(false);
                final int ok = success;
                final String errTxt = lastErr;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ok == total) {
                            setStatusUI("Uploaded " + ok + " file(s) to " + targetFolderName, "#4ADE80");
                            activity.toastLong("Upload completed successfully. " + ok + " files uploaded.");
                        } else {
                            setStatusUI("Uploaded " + ok + "/" + total + " file(s)", "#FACC15");
                            activity.toastLong("Uploaded " + ok + " of " + total + " files. " + errTxt);
                        }
                    }
                });
            }
        }).start();
    }

    // Resumable Streaming Upload via Official Google Drive API (Supports GBs without RAM spikes!)
    private void uploadLargeFileResumableApi(File file, String parentId, int index, int totalCount) throws Exception {
        String token = getValidAccessToken();
        String mime = guessMimeType(file.getName());
        long fileLen = file.length();

        JSONObject meta = new JSONObject();
        meta.put("name", file.getName());
        JSONArray parents = new JSONArray();
        parents.put(parentId);
        meta.put("parents", parents);
        byte[] metaBytes = meta.toString().getBytes(StandardCharsets.UTF_8);

        // Step 1: Start resumable session
        URL initUrl = new URL(DRIVE_UPLOAD_BASE + "/files?uploadType=resumable");
        HttpURLConnection initConn = (HttpURLConnection) initUrl.openConnection();
        initConn.setRequestMethod("POST");
        initConn.setConnectTimeout(25000);
        initConn.setReadTimeout(30000);
        initConn.setDoOutput(true);
        initConn.setRequestProperty("Authorization", "Bearer " + token);
        initConn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        initConn.setRequestProperty("X-Upload-Content-Type", mime);
        initConn.setRequestProperty("X-Upload-Content-Length", String.valueOf(fileLen));
        OutputStream ios = initConn.getOutputStream();
        ios.write(metaBytes);
        ios.flush();
        ios.close();

        int initCode = initConn.getResponseCode();
        String uploadUrl = initConn.getHeaderField("Location");
        initConn.disconnect();
        if (initCode < 200 || initCode >= 300 || uploadUrl == null || uploadUrl.isEmpty()) {
            throw new Exception("Upload session start failed (HTTP " + initCode + ")");
        }

        // Step 2: Stream file directly to uploadUrl
        HttpURLConnection putConn = (HttpURLConnection) new URL(uploadUrl).openConnection();
        putConn.setRequestMethod("PUT");
        putConn.setConnectTimeout(30000);
        putConn.setReadTimeout(300000);
        putConn.setDoOutput(true);
        putConn.setRequestProperty("Content-Type", mime);
        putConn.setFixedLengthStreamingMode(fileLen);

        FileInputStream fis = new FileInputStream(file);
        OutputStream pos = putConn.getOutputStream();
        byte[] buf = new byte[16384];
        long sent = 0L;
        int lastPct = 0;
        int n;
        while ((n = fis.read(buf)) != -1) {
            pos.write(buf, 0, n);
            sent += n;
            if (fileLen > 0) {
                int pct = (int) ((sent * 100L) / fileLen);
                if (pct >= lastPct + 10) {
                    lastPct = pct;
                    setStatusUI("Uploading " + index + "/" + totalCount + ": " + file.getName() + " (" + pct + "%)", "#38BDF8");
                }
            }
        }
        pos.flush();
        pos.close();
        fis.close();

        int putCode = putConn.getResponseCode();
        putConn.disconnect();
        if (putCode < 200 || putCode >= 300) {
            throw new Exception("Upload stream failed (HTTP " + putCode + ")");
        }
    }

    // ==================== 7. ACCOUNT, STORAGE INFO & TRASH ====================

    private void openAccountSubScreen() {
        String modeName = "script".equals(getActiveMode()) ? "Apps Script Bridge" : "Official Drive API";
        String email = prefs.getString("gd_user_email", "Google Drive User");

        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout hdr = activity.makeHeaderBar("Drive Account", email + " (" + modeName + ")");
        page.addView(hdr);

        ScrollView sv = new ScrollView(activity);
        sv.setFillViewport(true);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(16), activity.dp(16), activity.dp(16), activity.dp(16));

        Button bStorage = activity.makeMenuButton("Storage Meter (15 GB)", "#059669");
        bStorage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { fetchAndOpenStorageScreen(); }
        });

        Button bTrash = activity.makeMenuButton("Trash / Recycle Bin", "#D97706");
        bTrash.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { fetchAndOpenTrashScreen(false, null); }
        });

        Button bTest = activity.makeMenuButton("Test Connection", "#0284C7");
        bTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                popToRoot(null);
                refreshAccountInfoInBackground(true);
            }
        });

        Button bSwitch = activity.makeMenuButton("Switch Login Mode (API / Apps Script)", "#7C3AED");
        bSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedLoginMode = "script".equals(getActiveMode()) ? "api" : "script";
                View loginView = buildLoginView();
                setRootView(loginView, tvTitle, "Google Drive Login", null);
            }
        });

        Button bCache = activity.makeMenuButton("Clear App Cache", "#0F766E");
        bCache.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long freed = activity.cleanAppCache(false);
                activity.toast("Cache cleared successfully. Freed " + activity.formatSize(freed));
            }
        });

        Button bErrLog = activity.makeMenuButton("App Error Log", "#475569");
        bErrLog.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { openErrorLogSubScreen(); }
        });

        Button bLogout = activity.makeMenuButton("Logout", "#DC2626");
        bLogout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { confirmLogout(); }
        });

        box.addView(bStorage);
        box.addView(bTrash);
        box.addView(bTest);
        box.addView(bSwitch);
        box.addView(bCache);
        box.addView(bErrLog);
        box.addView(bLogout);

        sv.addView(box);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        pushSubView(page, activity.getHeaderFocusView(hdr), "Drive Account", null);
    }

    private void fetchAndOpenStorageScreen() {
        activity.toast("Loading storage info, please wait");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String email;
                    long total = 0L;
                    long used = 0L;
                    long inDrive = 0L;
                    long inTrash = 0L;

                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", "info");
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) throw new Exception(resp.optString("error", "Error"));
                        email = resp.optString("email", "Google Drive User");
                        used = resp.optLong("used", 0L);
                        total = resp.optLong("limit", 0L);
                        inDrive = used;
                    } else {
                        String token = getValidAccessToken();
                        ApiRes res = httpRequest("GET",
                                DRIVE_API_BASE + "/about?fields=user(displayName,emailAddress),storageQuota(limit,usage,usageInDrive,usageInDriveTrash)",
                                null, token, null);
                        if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                        JSONObject json = new JSONObject(res.body);
                        JSONObject user = json.optJSONObject("user");
                        JSONObject quota = json.optJSONObject("storageQuota");
                        email = user != null ? user.optString("emailAddress", "Google User") : "Google User";
                        if (quota != null) {
                            total = safeLong(quota.optString("limit", "0"));
                            used = safeLong(quota.optString("usage", "0"));
                            inDrive = safeLong(quota.optString("usageInDrive", "0"));
                            inTrash = safeLong(quota.optString("usageInDriveTrash", "0"));
                        }
                    }

                    long free = Math.max(0L, total - used);
                    int pct = (total > 0) ? (int) ((used * 100L) / total) : 0;
                    String modeLabel = "script".equals(getActiveMode()) ? "Apps Script Bridge" : "Official Drive API";

                    final String report = "Account: " + email
                            + "\nConnection Mode: " + modeLabel
                            + "\n\nTotal Storage: " + activity.formatSize(total)
                            + "\nTotal Used: " + activity.formatSize(used) + " (" + pct + "%)"
                            + "\nFree Space Left: " + activity.formatSize(free)
                            + ("\nUsed in Drive: " + activity.formatSize(inDrive))
                            + ("api".equals(getActiveMode()) ? ("\nUsed in Trash: " + activity.formatSize(inTrash)) : "");

                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            LinearLayout page = new LinearLayout(activity);
                            page.setOrientation(LinearLayout.VERTICAL);
                            page.setBackgroundColor(Color.parseColor("#0F172A"));
                            page.setLayoutParams(new ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                            LinearLayout hdr = activity.makeHeaderBar("Google Drive Storage", null);
                            page.addView(hdr);

                            ScrollView sv = new ScrollView(activity);
                            sv.setFillViewport(true);
                            TextView tv = new TextView(activity);
                            tv.setText(report);
                            tv.setTextColor(Color.parseColor("#E2E8F0"));
                            tv.setTextSize(15);
                            tv.setPadding(activity.dp(18), activity.dp(18), activity.dp(18), activity.dp(18));
                            sv.addView(tv);
                            page.addView(sv, new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

                            pushSubView(page, activity.getHeaderFocusView(hdr), "Google Drive Storage", null);
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("StorageInfo", e);
                    activity.toast("Storage error: " + e.getMessage());
                }
            }
        }).start();
    }

    private void fetchAndOpenTrashScreen(final boolean replaceTop, final String doneMsg) {
        if (!replaceTop) activity.toast("Loading Trash, please wait");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<JSONObject> items = new ArrayList<JSONObject>();
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", "list_trash");
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) throw new Exception(resp.optString("error", "Error"));
                        JSONArray arr = resp.optJSONArray("files");
                        if (arr != null) {
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject o = arr.optJSONObject(i);
                                if (o != null) items.add(o);
                            }
                        }
                    } else {
                        String token = getValidAccessToken();
                        String url = DRIVE_API_BASE + "/files?q=" + URLEncoder.encode("trashed = true", "UTF-8")
                                + "&fields=" + URLEncoder.encode("files(id,name,mimeType,size,modifiedTime)", "UTF-8")
                                + "&pageSize=100";
                        ApiRes res = httpRequest("GET", url, null, token, null);
                        if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                        JSONArray arr = new JSONObject(res.body).optJSONArray("files");
                        if (arr != null) {
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject raw = arr.optJSONObject(i);
                                if (raw == null) continue;
                                JSONObject norm = new JSONObject();
                                norm.put("id", raw.optString("id", ""));
                                norm.put("name", raw.optString("name", ""));
                                norm.put("mimeType", raw.optString("mimeType", ""));
                                norm.put("size", safeLong(raw.optString("size", "0")));
                                norm.put("modifiedTime", raw.optString("modifiedTime", ""));
                                norm.put("isFolder", FOLDER_MIME.equals(raw.optString("mimeType", "")));
                                items.add(norm);
                            }
                        }
                    }

                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            showTrashSubScreen(items, replaceTop, doneMsg);
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("LoadTrash", e);
                    activity.toast("Could not load Trash: " + e.getMessage());
                }
            }
        }).start();
    }

    private void showTrashSubScreen(final List<JSONObject> items, boolean replaceTop, String doneMsg) {
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout hdr = activity.makeHeaderBar("Google Drive Trash", "Trashed Items: " + items.size());
        page.addView(hdr);

        if (items.isEmpty()) {
            TextView tvEmpty = new TextView(activity);
            tvEmpty.setText("Trash is empty.");
            tvEmpty.setTextColor(Color.parseColor("#CBD5E1"));
            tvEmpty.setTextSize(15);
            tvEmpty.setGravity(Gravity.CENTER);
            tvEmpty.setPadding(activity.dp(16), activity.dp(32), activity.dp(16), activity.dp(16));
            page.addView(tvEmpty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
        } else {
            final List<String> labels = new ArrayList<String>();
            for (JSONObject it : items) {
                boolean isDir = it.optBoolean("isFolder", false);
                String name = it.optString("name", "");
                labels.add(isDir ? "[Folder] " + name : (name + ", " + activity.formatSize(it.optLong("size", 0L))));
            }
            ListView lv = new ListView(activity);
            lv.setBackgroundColor(Color.parseColor("#020617"));
            ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                    activity, android.R.layout.simple_list_item_1, labels) {
                @Override
                public View getView(int position, View convertView, ViewGroup parent) {
                    View v = super.getView(position, convertView, parent);
                    TextView tv = (TextView) v.findViewById(android.R.id.text1);
                    if (tv != null) {
                        tv.setTextColor(Color.parseColor("#E2E8F0"));
                        tv.setTextSize(14);
                        tv.setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12));
                    }
                    return v;
                }
            };
            lv.setAdapter(adapter);
            lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override
                public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                    final JSONObject it = items.get(pos);
                    final String itemId = it.optString("id", "");
                    final String name = it.optString("name", "");
                    final boolean isFolder = it.optBoolean("isFolder", false);
                    new AlertDialog.Builder(activity)
                            .setTitle(name)
                            .setMessage("Choose an action for this trashed item:")
                            .setPositiveButton("Restore", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    restoreOrDeleteTrashItem(itemId, name, isFolder, true);
                                }
                            })
                            .setNegativeButton("Delete Permanently", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    restoreOrDeleteTrashItem(itemId, name, isFolder, false);
                                }
                            })
                            .setNeutralButton("Cancel", null)
                            .show();
                }
            });
            page.addView(lv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

            View divider = new View(activity);
            divider.setBackgroundColor(Color.parseColor("#334155"));
            page.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(1)));

            LinearLayout bar = new LinearLayout(activity);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setBackgroundColor(Color.parseColor("#0B1120"));
            bar.setPadding(activity.dp(6), activity.dp(10), activity.dp(6), activity.dp(10));

            Button bEmpty = activity.makeBottomButton("Empty Trash Permanently", "#DC2626");
            bEmpty.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { confirmEmptyTrash(); }
            });
            bar.addView(bEmpty);
            page.addView(bar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        String announce = (doneMsg != null && !doneMsg.isEmpty()) ? doneMsg : null;
        if (replaceTop) {
            replaceTopSubView(page, activity.getHeaderFocusView(hdr), "Google Drive Trash", announce);
        } else {
            pushSubView(page, activity.getHeaderFocusView(hdr), "Google Drive Trash", announce);
        }
    }

    private void restoreOrDeleteTrashItem(final String itemId, final String name, final boolean isFolder, final boolean restore) {
        activity.toast((restore ? "Restoring " : "Deleting ") + name + ", please wait");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", restore ? "restore" : "delete_permanent");
                        req.put("fileId", itemId);
                        req.put("isFolder", isFolder);
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) throw new Exception(resp.optString("error", "Error"));
                    } else {
                        String token = getValidAccessToken();
                        if (restore) {
                            ApiRes res = httpRequest("PATCH", DRIVE_API_BASE + "/files/" + itemId,
                                    "{\"trashed\":false}", token, null);
                            if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                        } else {
                            ApiRes res = httpRequest("DELETE", DRIVE_API_BASE + "/files/" + itemId, null, token, null);
                            if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                        }
                    }
                    refreshAccountInfoInBackground(false);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            fetchAndOpenTrashScreen(true,
                                    name + (restore ? " restored successfully" : " deleted permanently"));
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("TrashAction", e);
                    activity.toast("Error: " + e.getMessage());
                }
            }
        }).start();
    }

    private void confirmEmptyTrash() {
        new AlertDialog.Builder(activity)
                .setTitle("Empty Trash")
                .setMessage("Permanently delete ALL items in Google Drive Trash to free up storage?")
                .setPositiveButton("Confirm", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        activity.toast("Emptying Trash, please wait");
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    if ("script".equals(getActiveMode())) {
                                        JSONObject req = new JSONObject();
                                        req.put("action", "empty_trash");
                                        JSONObject resp = callAppsScript(req);
                                        if (!resp.optBoolean("ok", false)) {
                                            throw new Exception(resp.optString("error", "Empty trash failed"));
                                        }
                                    } else {
                                        String token = getValidAccessToken();
                                        ApiRes res = httpRequest("DELETE", DRIVE_API_BASE + "/files/trash", null, token, null);
                                        if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                                    }
                                    refreshAccountInfoInBackground(false);
                                    activity.runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            fetchAndOpenTrashScreen(true, "Trash emptied permanently");
                                        }
                                    });
                                } catch (final Exception e) {
                                    activity.logAppError("EmptyTrash", e);
                                    activity.toastLong("Empty Trash error: " + e.getMessage());
                                }
                            }
                        }).start();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openErrorLogSubScreen() {
        final String logs = activity.getAppErrorLogs();
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.parseColor("#0F172A"));
        page.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout hdr = activity.makeHeaderBar("App Error Log", null);
        page.addView(hdr);

        ScrollView sv = new ScrollView(activity);
        sv.setFillViewport(true);
        TextView tv = new TextView(activity);
        tv.setText(logs.isEmpty() ? "No app errors recorded." : logs);
        tv.setTextColor(Color.parseColor("#E2E8F0"));
        tv.setTextSize(12);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setPadding(activity.dp(14), activity.dp(14), activity.dp(14), activity.dp(14));
        tv.setTextIsSelectable(true);
        sv.addView(tv);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        if (!logs.isEmpty()) {
            LinearLayout bar = new LinearLayout(activity);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setBackgroundColor(Color.parseColor("#0B1120"));
            bar.setPadding(activity.dp(6), activity.dp(10), activity.dp(6), activity.dp(10));

            Button bCopy = activity.makeBottomButton("Copy Error", "#0284C7");
            bCopy.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activity.copyToClipboard("US Drive Panel Error Log", logs, "Error log copied successfully");
                }
            });
            Button bClear = activity.makeBottomButton("Clear Log", "#DC2626");
            bClear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    activity.clearAppErrorLogs();
                    activity.toast("Error log cleared successfully");
                    handleBack();
                }
            });
            bar.addView(bCopy);
            bar.addView(bClear);
            page.addView(bar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        pushSubView(page, activity.getHeaderFocusView(hdr), "App Error Log", null);
    }

    private void confirmLogout() {
        new AlertDialog.Builder(activity)
                .setTitle("Logout")
                .setMessage("Log out from Google Drive Admin Panel?")
                .setPositiveButton("Confirm", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        prefs.edit()
                                .remove("gd_client_id")
                                .remove("gd_client_secret")
                                .remove("gd_refresh_token")
                                .remove("gd_access_token")
                                .remove("gd_token_expiry")
                                .remove("gd_script_url")
                                .remove("gd_script_secret")
                                .remove("gd_user_email")
                                .remove("gd_storage_used")
                                .remove("gd_storage_limit")
                                .apply();
                        activity.cleanAppCache(false);
                        renderRootScreen("Logged out from Google Drive successfully");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void refreshAccountInfoInBackground(final boolean announceResult) {
        if (announceResult) setStatusUI("Testing Connection...", "#FACC15");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String email;
                    long used;
                    long limit;
                    if ("script".equals(getActiveMode())) {
                        JSONObject req = new JSONObject();
                        req.put("action", "info");
                        JSONObject resp = callAppsScript(req);
                        if (!resp.optBoolean("ok", false)) throw new Exception(resp.optString("error", "Error"));
                        email = resp.optString("email", "Google Drive User");
                        used = resp.optLong("used", 0L);
                        limit = resp.optLong("limit", 0L);
                    } else {
                        String token = getValidAccessToken();
                        ApiRes res = httpRequest("GET",
                                DRIVE_API_BASE + "/about?fields=user(emailAddress),storageQuota(limit,usage)",
                                null, token, null);
                        if (res.code < 200 || res.code >= 300) throw new Exception("HTTP " + res.code);
                        JSONObject json = new JSONObject(res.body);
                        JSONObject user = json.optJSONObject("user");
                        JSONObject quota = json.optJSONObject("storageQuota");
                        email = user != null ? user.optString("emailAddress", "Google User") : "Google User";
                        used = quota != null ? safeLong(quota.optString("usage", "0")) : 0L;
                        limit = quota != null ? safeLong(quota.optString("limit", "0")) : 0L;
                    }

                    prefs.edit()
                            .putString("gd_user_email", email)
                            .putLong("gd_storage_used", used)
                            .putLong("gd_storage_limit", limit)
                            .apply();

                    final String modeTag = "script".equals(getActiveMode()) ? "Apps Script" : "Drive API";
                    final String userLine = "User: " + email
                            + (limit > 0 ? ("\nStorage: " + activity.formatSize(used) + " / " + activity.formatSize(limit)) : "");
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setStatusUI("Connected (" + modeTag + ")", "#4ADE80");
                            if (tvUserName != null) tvUserName.setText(userLine);
                            if (announceResult) activity.toast("Google Drive connection confirmed");
                        }
                    });
                } catch (final Exception e) {
                    activity.logAppError("RefreshDriveInfo", e);
                    if (announceResult) {
                        setStatusUI("Connection Error", "#F87171");
                        activity.toast("Connection failed: " + e.getMessage());
                    }
                }
            }
        }).start();
    }

    // ==================== 8. OAUTH2, APPS SCRIPT & HTTP HELPERS ====================

    private static class ApiRes {
        int code;
        String body;
        ApiRes(int c, String b) { code = c; body = b; }
    }

    private String getActiveMode() {
        String m = prefs.getString("gd_mode", "api");
        return "script".equals(m) ? "script" : "api";
    }

    private synchronized String getValidAccessToken() throws Exception {
        String cached = prefs.getString("gd_access_token", "");
        long exp = prefs.getLong("gd_token_expiry", 0L);
        if (!cached.isEmpty() && System.currentTimeMillis() < exp) {
            return cached;
        }
        return exchangeRefreshToken(
                prefs.getString("gd_client_id", "").trim(),
                prefs.getString("gd_client_secret", "").trim(),
                prefs.getString("gd_refresh_token", "").trim()
        );
    }

    private String exchangeRefreshToken(String clientId, String clientSecret, String refreshToken) throws Exception {
        String form = "client_id=" + URLEncoder.encode(clientId, "UTF-8")
                + "&client_secret=" + URLEncoder.encode(clientSecret, "UTF-8")
                + "&refresh_token=" + URLEncoder.encode(refreshToken, "UTF-8")
                + "&grant_type=refresh_token";
        ApiRes res = httpRequest("POST", OAUTH_TOKEN_URL, form, null, "application/x-www-form-urlencoded");
        if (res.code < 200 || res.code >= 300) {
            throw new Exception("OAuth HTTP " + res.code + ": " + res.body);
        }
        JSONObject json = new JSONObject(res.body);
        String accessToken = json.optString("access_token", "");
        long expiresIn = json.optLong("expires_in", 3600L);
        if (accessToken.isEmpty()) throw new Exception("Empty access_token");
        long expiryMs = System.currentTimeMillis() + Math.max(60L, expiresIn - 120L) * 1000L;
        prefs.edit()
                .putString("gd_access_token", accessToken)
                .putLong("gd_token_expiry", expiryMs)
                .apply();
        return accessToken;
    }

    private JSONObject callAppsScript(JSONObject payload) throws Exception {
        String url = prefs.getString("gd_script_url", "").trim();
        String secret = prefs.getString("gd_script_secret", "").trim();
        payload.put("secret", secret);
        return callAppsScriptRaw(url, payload);
    }

    // Properly handles Google Apps Script 302 POST -> GET redirect chain on Android
    private JSONObject callAppsScriptRaw(String scriptUrl, JSONObject payload) throws Exception {
        byte[] postData = payload.toString().getBytes(StandardCharsets.UTF_8);

        HttpURLConnection conn = (HttpURLConnection) new URL(scriptUrl).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(90000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        OutputStream os = conn.getOutputStream();
        os.write(postData);
        os.flush();
        os.close();

        int code = conn.getResponseCode();
        String curUrl = scriptUrl;
        int hops = 0;
        while ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) && hops < 6) {
            String loc = conn.getHeaderField("Location");
            conn.disconnect();
            if (loc == null || loc.isEmpty()) throw new Exception("Empty redirect");
            curUrl = loc;
            conn = (HttpURLConnection) new URL(curUrl).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(25000);
            conn.setReadTimeout(90000);
            code = conn.getResponseCode();
            hops++;
        }

        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
        }
        conn.disconnect();

        String raw = sb.toString().trim();
        if (code < 200 || code >= 300) {
            throw new Exception("Apps Script HTTP " + code);
        }
        if (!raw.startsWith("{")) {
            throw new Exception("Invalid Apps Script response. Make sure Web App access is set to Anyone.");
        }
        return new JSONObject(raw);
    }

    private ApiRes httpRequest(String method, String urlStr, String bodyStr, String bearerToken, String customContentType) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod(method);
        } catch (ProtocolException pe) {
            if ("PATCH".equals(method)) {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            } else {
                throw pe;
            }
        }
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(45000);
        if (bearerToken != null && !bearerToken.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + bearerToken);
        }
        conn.setRequestProperty("Content-Type",
                (customContentType != null && !customContentType.isEmpty())
                        ? customContentType : "application/json; charset=UTF-8");

        if (bodyStr != null && ("POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method))) {
            conn.setDoOutput(true);
            byte[] bytes = bodyStr.getBytes(StandardCharsets.UTF_8);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
        }
        conn.disconnect();
        if (code == 401 && bearerToken != null && !bearerToken.isEmpty() && "api".equals(getActiveMode())) {
            prefs.edit().remove("gd_access_token").remove("gd_token_expiry").apply();
            String freshToken = getValidAccessToken();
            return httpRequestNoRetry(method, urlStr, bodyStr, freshToken, customContentType);
        }
        return new ApiRes(code, sb.toString());
    }

    private ApiRes httpRequestNoRetry(String method, String urlStr, String bodyStr, String bearerToken, String customContentType) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod(method);
        } catch (ProtocolException pe) {
            if ("PATCH".equals(method)) {
                conn.setRequestMethod("POST");
                conn.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            } else {
                throw pe;
            }
        }
        conn.setConnectTimeout(25000);
        conn.setReadTimeout(45000);
        if (bearerToken != null && !bearerToken.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + bearerToken);
        }
        conn.setRequestProperty("Content-Type",
                (customContentType != null && !customContentType.isEmpty())
                        ? customContentType : "application/json; charset=UTF-8");

        if (bodyStr != null && ("POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method))) {
            conn.setDoOutput(true);
            byte[] bytes = bodyStr.getBytes(StandardCharsets.UTF_8);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();
        }

        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
        }
        conn.disconnect();
        return new ApiRes(code, sb.toString());
    }

    private EditText addLabeledInput(LinearLayout parent, String label, String hint, String defVal, boolean isPass) {
        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextColor(Color.parseColor("#CBD5E1"));
        tv.setTextSize(12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, activity.dp(8), 0, activity.dp(4));
        parent.addView(tv);

        EditText et = activity.makeStyledInput(hint, isPass);
        et.setText(defVal);
        parent.addView(et);
        return et;
    }

    private String guessMimeType(String fileName) {
        String low = fileName.toLowerCase(Locale.US);
        if (low.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (low.endsWith(".zip")) return "application/zip";
        if (low.endsWith(".pdf")) return "application/pdf";
        if (low.endsWith(".png")) return "image/png";
        if (low.endsWith(".jpg") || low.endsWith(".jpeg")) return "image/jpeg";
        if (low.endsWith(".mp3")) return "audio/mpeg";
        if (low.endsWith(".mp4")) return "video/mp4";
        if (low.endsWith(".json") || low.endsWith(".uskey")) return "application/json";
        if (low.endsWith(".txt") || low.endsWith(".java") || low.endsWith(".yaml")) return "text/plain";
        return "application/octet-stream";
    }

    private long safeLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (final Exception e) { return 0L; }
    }

    private String formatIsoDate(String iso) {
        if (iso == null || iso.length() < 10) return "Unknown date";
        try {
            String y = iso.substring(0, 4);
            int m = Integer.parseInt(iso.substring(5, 7));
            int d = Integer.parseInt(iso.substring(8, 10));
            String mName = (m >= 1 && m <= 12) ? MONTHS[m - 1] : String.valueOf(m);
            return d + " " + mName + " " + y;
        } catch (final Exception e) {
            return iso.substring(0, 10);
        }
    }

    private void setStatusUI(final String statusText, final String hexColor) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (tvStatus != null) {
                    tvStatus.setText("Status: " + statusText);
                    tvStatus.setTextColor(Color.parseColor(hexColor));
                }
            }
        });
    }

    private String getBridgeScriptCode() {
        return "// US Drive Panel - Apps Script Bridge\n" +
                "var SECRET_KEY = \"CHANGE_THIS_PASSWORD\";\n" +
                "function doGet(e){return jsonOut({ok:true,message:\"US Drive Panel Bridge active\"});}\n" +
                "function doPost(e){\n" +
                "  try{\n" +
                "    var req=JSON.parse((e&&e.postData&&e.postData.contents)?e.postData.contents:\"{}\");\n" +
                "    if(!req||req.secret!==SECRET_KEY)return jsonOut({ok:false,error:\"Invalid Secret Password\"});\n" +
                "    var a=req.action||\"\";\n" +
                "    if(a===\"info\"){\n" +
                "      var em=\"\";try{em=Session.getEffectiveUser().getEmail()||\"\";}catch(x){}\n" +
                "      var u=0,l=0;try{u=DriveApp.getStorageUsed();}catch(x){}try{l=DriveApp.getStorageLimit();}catch(x){}\n" +
                "      return jsonOut({ok:true,email:em,name:em?em.split(\"@\")[0]:\"Drive User\",used:u,limit:l});\n" +
                "    }\n" +
                "    if(a===\"list\"){\n" +
                "      var fid=req.folderId||\"root\";\n" +
                "      var fld=(fid===\"root\")?DriveApp.getRootFolder():DriveApp.getFolderById(fid);\n" +
                "      var items=[],sf=fld.getFolders();\n" +
                "      while(sf.hasNext()){var f=sf.next();if(f.isTrashed())continue;var p=false;try{var ac=f.getSharingAccess();p=(ac===DriveApp.Access.ANYONE||ac===DriveApp.Access.ANYONE_WITH_LINK);}catch(x){}items.push({id:f.getId(),name:f.getName(),mimeType:\"application/vnd.google-apps.folder\",size:0,modifiedTime:f.getLastUpdated().toISOString(),isFolder:true,isPublic:p});}\n" +
                "      var fls=fld.getFiles();\n" +
                "      while(fls.hasNext()){var fl=fls.next();if(fl.isTrashed())continue;var p2=false;try{var ac2=fl.getSharingAccess();p2=(ac2===DriveApp.Access.ANYONE||ac2===DriveApp.Access.ANYONE_WITH_LINK);}catch(x){}items.push({id:fl.getId(),name:fl.getName(),mimeType:fl.getMimeType()||\"application/octet-stream\",size:fl.getSize(),modifiedTime:fl.getLastUpdated().toISOString(),isFolder:false,isPublic:p2});}\n" +
                "      return jsonOut({ok:true,files:items});\n" +
                "    }\n" +
                "    if(a===\"list_trash\"){\n" +
                "      var tr=[],tf=DriveApp.getTrashedFolders();\n" +
                "      while(tf.hasNext()){var f=tf.next();tr.push({id:f.getId(),name:f.getName(),mimeType:\"application/vnd.google-apps.folder\",size:0,modifiedTime:f.getLastUpdated().toISOString(),isFolder:true,isPublic:false});}\n" +
                "      var tfl=DriveApp.getTrashedFiles();\n" +
                "      while(tfl.hasNext()){var fl=tfl.next();tr.push({id:fl.getId(),name:fl.getName(),mimeType:fl.getMimeType()||\"application/octet-stream\",size:fl.getSize(),modifiedTime:fl.getLastUpdated().toISOString(),isFolder:false,isPublic:false});}\n" +
                "      return jsonOut({ok:true,files:tr});\n" +
                "    }\n" +
                "    if(a===\"create_folder\"){\n" +
                "      var p=(req.parentId&&req.parentId!==\"root\")?DriveApp.getFolderById(req.parentId):DriveApp.getRootFolder();\n" +
                "      var c=p.createFolder(req.name.trim());\n" +
                "      return jsonOut({ok:true,id:c.getId(),name:c.getName()});\n" +
                "    }\n" +
                "    if(a===\"upload\"){\n" +
                "      var p=(req.parentId&&req.parentId!==\"root\")?DriveApp.getFolderById(req.parentId):DriveApp.getRootFolder();\n" +
                "      var bl=Utilities.newBlob(Utilities.base64Decode(req.contentBase64||\"\"),req.mimeType||\"application/octet-stream\",req.name||\"file.bin\");\n" +
                "      var nf=p.createFile(bl);\n" +
                "      return jsonOut({ok:true,id:nf.getId(),name:nf.getName(),size:nf.getSize()});\n" +
                "    }\n" +
                "    if(a===\"download\"){\n" +
                "      var df=DriveApp.getFileById(req.fileId);\n" +
                "      if(df.getSize()>25*1024*1024)return jsonOut({ok:false,tooLarge:true,error:\"File > 25 MB for Apps Script. Make Public or use Drive API.\"});\n" +
                "      var b=df.getBlob();\n" +
                "      return jsonOut({ok:true,name:df.getName(),mimeType:b.getContentType(),contentBase64:Utilities.base64Encode(b.getBytes())});\n" +
                "    }\n" +
                "    if(a===\"rename\"){\n" +
                "      (req.isFolder?DriveApp.getFolderById(req.fileId):DriveApp.getFileById(req.fileId)).setName(req.newName.trim());\n" +
                "      return jsonOut({ok:true});\n" +
                "    }\n" +
                "    if(a===\"set_public\"){\n" +
                "      var t=req.isFolder?DriveApp.getFolderById(req.fileId):DriveApp.getFileById(req.fileId);\n" +
                "      if(req.isPublic)t.setSharing(DriveApp.Access.ANYONE_WITH_LINK,DriveApp.Permission.VIEW);\n" +
                "      else t.setSharing(DriveApp.Access.PRIVATE,DriveApp.Permission.NONE);\n" +
                "      return jsonOut({ok:true});\n" +
                "    }\n" +
                "    if(a===\"trash\"){(req.isFolder?DriveApp.getFolderById(req.fileId):DriveApp.getFileById(req.fileId)).setTrashed(true);return jsonOut({ok:true});}\n" +
                "    if(a===\"restore\"){(req.isFolder?DriveApp.getFolderById(req.fileId):DriveApp.getFileById(req.fileId)).setTrashed(false);return jsonOut({ok:true});}\n" +
                "    if(a===\"delete_permanent\"){\n" +
                "      try{if(typeof Drive!==\"undefined\"&&Drive.Files&&Drive.Files.remove){Drive.Files.remove(req.fileId);return jsonOut({ok:true,permanent:true});}}catch(x){}\n" +
                "      (req.isFolder?DriveApp.getFolderById(req.fileId):DriveApp.getFileById(req.fileId)).setTrashed(true);\n" +
                "      return jsonOut({ok:true,permanent:false});\n" +
                "    }\n" +
                "    if(a===\"empty_trash\"){\n" +
                "      try{if(typeof Drive!==\"undefined\"&&Drive.Files&&Drive.Files.emptyTrash){Drive.Files.emptyTrash();return jsonOut({ok:true});}}catch(x){}\n" +
                "      return jsonOut({ok:false,error:\"Enable Drive API Service in Apps Script (+ Services -> Drive API) or use Official Drive API.\"});\n" +
                "    }\n" +
                "    return jsonOut({ok:false,error:\"Unknown action\"});\n" +
                "  }catch(ex){return jsonOut({ok:false,error:ex.toString()});}\n" +
                "}\n" +
                "function jsonOut(o){return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);}\n";
    }
}

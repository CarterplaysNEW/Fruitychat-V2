package com.carterplays.fruitychat;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * FruityChat for Android: a full-screen window onto the FruityChat website,
 * so the app always has the newest version. Adds notifications, microphone
 * (voice chat) and file uploads, which a plain browser tab can't do as well.
 */
public class MainActivity extends Activity {
    static final String SITE = "https://carterplaysnew.github.io/Fruitychat-V2/";
    static final String SITE_HOST = "carterplaysnew.github.io";
    static final String CHANNEL = "messages";
    static final int REQ_FILE = 1, REQ_MIC = 2, REQ_NOTIFY = 3;

    WebView web;
    ValueCallback<Uri[]> fileCallback;
    PermissionRequest pendingPermission;
    int notifyId = 1;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Window w = getWindow();
        w.setStatusBarColor(Color.parseColor("#ff6b6b"));
        w.setNavigationBarColor(Color.parseColor("#1f1829"));

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setUserAgentString(s.getUserAgentString() + " FruityChatAndroid/" + BuildInfo.VERSION);
        web.addJavascriptInterface(new Bridge(), "fcAndroid");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (SITE_HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                return true;
            }
            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) {
                    view.loadDataWithBaseURL(null,
                        "<html><body style='font-family:sans-serif;text-align:center;padding:40px;background:#ffadad'>"
                        + "<h2>🍓 FruityChat</h2><p>Can't connect right now.<br>Check your internet and try again.</p>"
                        + "<button style='font-size:18px;padding:10px 20px;border-radius:10px;border:none;background:#ff5d73;color:#fff' "
                        + "onclick=\"location.href='" + SITE + "'\">Try again</button></body></html>",
                        "text/html", "utf-8", null);
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(request.getResources());
                    } else {
                        pendingPermission = request;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    }
                });
            }
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), REQ_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        createChannel();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
        }

        if (saved != null) web.restoreState(saved);
        else web.loadUrl(SITE);
        handleOpenTag(getIntent());
    }

    void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Messages", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("DMs and pings from FruityChat");
            ch.enableVibration(true);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    /** Things the website can ask the app to do. */
    class Bridge {
        @JavascriptInterface
        public void notify(String title, String body, String tag) {
            Intent open = new Intent(MainActivity.this, MainActivity.class);
            open.putExtra("tag", tag == null ? "" : tag);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(MainActivity.this, notifyId, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(MainActivity.this, CHANNEL)
                : new Notification.Builder(MainActivity.this);
            b.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi);
            if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
            try { getSystemService(NotificationManager.class).notify(notifyId++, b.build()); } catch (Exception e) { }
        }
        @JavascriptInterface
        public String version() { return BuildInfo.VERSION; }
        @JavascriptInterface
        public boolean canNotify() {
            return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        @JavascriptInterface
        public void askNotifyPermission() {
            if (Build.VERSION.SDK_INT >= 33) runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY));
        }
    }

    void handleOpenTag(Intent i) {
        if (i == null) return;
        final String tag = i.getStringExtra("tag");
        if (tag == null || tag.isEmpty()) return;
        final String safe = tag.replace("\\", "").replace("'", "");
        web.postDelayed(() -> web.evaluateJavascript("window.fcOpenTag && window.fcOpenTag('" + safe + "')", null), 800);
    }

    void setHidden(boolean hidden) {
        if (web != null) web.evaluateJavascript("window.__fcAppHidden=" + hidden + ";window.fcOnVisibility&&window.fcOnVisibility()", null);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handleOpenTag(i); }
    // Note: we deliberately don't pause the WebView, so messages (and notifications) keep coming while the app is in the background.
    @Override protected void onPause() { super.onPause(); setHidden(true); }
    @Override protected void onResume() { super.onResume(); setHidden(false); }
    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); web.saveState(out); }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("(window.fcBack && window.fcBack()) ? 'handled' : 'no'", v -> {
            if (v != null && v.contains("handled")) return;
            if (web.canGoBack()) web.goBack(); else moveTaskToBack(true);
        });
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        if (req == REQ_FILE && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            fileCallback = null;
            return;
        }
        super.onActivityResult(req, result, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_MIC && pendingPermission != null) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) pendingPermission.grant(pendingPermission.getResources());
            else pendingPermission.deny();
            pendingPermission = null;
        }
    }
}

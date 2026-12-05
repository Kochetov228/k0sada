package ai.k0sada.chat;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

public class MainActivity extends Activity {
    private WebView web;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0B0B0F"));
        web.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setSupportZoom(false);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "K0");

        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web == null) {
            finish();
            return;
        }
        web.evaluateJavascript("(window.__back ? window.__back() : false)", value -> {
            if (!"true".equals(value)) finish();
        });
    }

    private void js(final String code) {
        runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript(code, null);
        });
    }

    public class Bridge {
        @JavascriptInterface
        public String platform() {
            return "android";
        }

        @JavascriptInterface
        public void http(String url, String headersJson, String body, String cb) {
            new Thread(() -> doHttp(url, headersJson, body, cb)).start();
        }

        @JavascriptInterface
        public void stream(String url, String headersJson, String body, String cb) {
            new Thread(() -> doStream(url, headersJson, body, cb)).start();
        }
    }

    private HttpURLConnection open(String url, String headersJson, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(180000);
        c.setRequestProperty("Accept-Charset", "UTF-8");
        c.setRequestProperty("User-Agent", "K0SADA/1.0 (Android)");
        if (headersJson != null && headersJson.length() > 1) {
            JSONObject h = new JSONObject(headersJson);
            Iterator<String> it = h.keys();
            while (it.hasNext()) {
                String k = it.next();
                c.setRequestProperty(k, h.optString(k));
            }
        }
        if (body != null && body.length() > 0) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            byte[] data = body.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(data);
            }
        }
        return c;
    }

    private void doHttp(String url, String headersJson, String body, String cb) {
        HttpURLConnection c = null;
        try {
            c = open(url, headersJson, body);
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = readAll(is);
            js("window.__res(" + JSONObject.quote(cb) + "," + code + "," + JSONObject.quote(text) + ")");
        } catch (Exception e) {
            js("window.__fail(" + JSONObject.quote(cb) + "," + JSONObject.quote(String.valueOf(e.getMessage())) + ")");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void doStream(String url, String headersJson, String body, String cb) {
        HttpURLConnection c = null;
        try {
            c = open(url, headersJson, body);
            int code = c.getResponseCode();
            if (code >= 400) {
                String text = readAll(c.getErrorStream());
                js("window.__done(" + JSONObject.quote(cb) + "," + JSONObject.quote("HTTP " + code + ": " + trim(text, 500)) + ")");
                return;
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                js("window.__chunk(" + JSONObject.quote(cb) + "," + JSONObject.quote(line) + ")");
            }
            js("window.__done(" + JSONObject.quote(cb) + ",null)");
        } catch (Exception e) {
            js("window.__done(" + JSONObject.quote(cb) + "," + JSONObject.quote(String.valueOf(e.getMessage())) + ")");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String trim(String s, int n) {
        if (s == null) return "";
        return s.length() > n ? s.substring(0, n) : s;
    }
}

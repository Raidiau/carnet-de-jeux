package fr.carnetdejeux;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.AtomicFile;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Coquille Android : affiche assets/index.html et lui donne acces au reseau Steam et au stockage. */
public class MainActivity extends Activity {
    private static final int EXPORT = 1;
    private static final int IMPORT = 2;

    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private WebView web;
    private AtomicFile store;
    private String pendingExport;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new AtomicFile(new File(getFilesDir(), "carnet.json"));
        web = new WebView(this);
        web.setBackgroundColor(0xFF17212B);
        web.getSettings().setJavaScriptEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true; // la page locale ne navigue jamais ailleurs
            }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        web.destroy();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        js("window.__resume && __resume()");
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("!!(window.__back && __back())", r -> {
            if (!"true".equals(r)) finish();
        });
    }

    private void js(String code) {
        runOnUiThread(() -> {
            if (!isDestroyed()) web.evaluateJavascript(code, null);
        });
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (request == EXPORT && pendingExport != null) {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(pendingExport.getBytes(StandardCharsets.UTF_8));
                }
                pendingExport = null;
                js("__toast('Sauvegarde enregistr\\u00e9e')");
            } else if (request == IMPORT) {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    String text = new String(readAll(in), StandardCharsets.UTF_8);
                    js("__import(" + JSONObject.quote(text) + ")");
                }
            }
        } catch (IOException | RuntimeException e) {
            js("__toast('Le fichier n\\u2019a pas pu \\u00eatre lu ou \\u00e9crit')");
        }
    }

    /** Methodes appelees par la page. */
    private class Bridge {
        @JavascriptInterface
        public String load() {
            try {
                return new String(store.readFully(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                return "";
            }
        }

        @JavascriptInterface
        public synchronized boolean save(String json) {
            FileOutputStream out = null;
            try {
                out = store.startWrite();
                out.write(json.getBytes(StandardCharsets.UTF_8));
                store.finishWrite(out);
                return true;
            } catch (IOException e) {
                if (out != null) store.failWrite(out);
                return false;
            }
        }

        @JavascriptInterface
        public void get(int id, String address) {
            pool.execute(() -> {
                int status = 0;
                String body = "";
                HttpURLConnection c = null;
                try {
                    URL url = new URL(address);
                    String host = url.getHost();
                    if (!"https".equals(url.getProtocol())
                            || !(host.equals("api.steampowered.com") || host.equals("store.steampowered.com"))) {
                        throw new IOException("adresse refusee");
                    }
                    c = (HttpURLConnection) url.openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    status = c.getResponseCode();
                    InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
                    if (in != null) {
                        try (InputStream s = in) {
                            body = new String(readAll(s), StandardCharsets.UTF_8);
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    status = 0;
                    body = "";
                } finally {
                    if (c != null) c.disconnect();
                }
                js("__reply(" + id + "," + status + "," + JSONObject.quote(body) + ")");
            });
        }

        @JavascriptInterface
        public void open(String address) {
            if (!address.startsWith("https://")) return;
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address)));
                } catch (RuntimeException e) {
                    js("__toast('Aucun navigateur disponible')");
                }
            });
        }

        @JavascriptInterface
        public void share(String text) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(i, "Partager"));
            });
        }

        @JavascriptInterface
        public void exportFile(String name, String json) {
            runOnUiThread(() -> {
                pendingExport = json;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_TITLE, name);
                startActivityForResult(i, EXPORT);
            });
        }

        @JavascriptInterface
        public void importFile() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*");
                startActivityForResult(i, IMPORT);
            });
        }
    }
}

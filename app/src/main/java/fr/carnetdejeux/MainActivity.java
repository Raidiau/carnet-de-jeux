package fr.carnetdejeux;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.AtomicFile;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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
    private byte[] pendingExport;
    private volatile String onglet = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new AtomicFile(new File(getFilesDir(), "carnet.json"));
        lireIntention(getIntent());
        Veille.programmer(this);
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

    private void lireIntention(Intent i) {
        String o = i == null ? null : i.getStringExtra("onglet");
        if (o != null) {
            onglet = o;
            i.removeExtra("onglet");
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        lireIntention(i);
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

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (request == EXPORT && pendingExport != null) {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    out.write(pendingExport);
                }
                pendingExport = null;
                js("__toast('Sauvegarde enregistr\\u00e9e')");
            } else if (request == IMPORT) {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    String text = new String(Net.readAll(in), StandardCharsets.UTF_8);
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
                Net.Reponse r = Net.get(address);
                js("__reply(" + id + "," + r.code + "," + JSONObject.quote(r.corps) + ")");
            });
        }

        /** Onglet demande par une notification, ou vide. */
        @JavascriptInterface
        public String onglet() {
            String o = onglet;
            onglet = "";
            return o;
        }

        @JavascriptInterface
        public String releves() {
            return Veille.releves(MainActivity.this);
        }

        @JavascriptInterface
        public void vider(double t) {
            Veille.vider(MainActivity.this, (long) t);
        }

        @JavascriptInterface
        public String version() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (PackageManager.NameNotFoundException e) {
                return "";
            }
        }

        @JavascriptInterface
        public boolean notifs() {
            return getSystemService(NotificationManager.class).areNotificationsEnabled();
        }

        /** Demande l'autorisation. Si Android ne la propose plus, ouvre les reglages de l'application. */
        @JavascriptInterface
        public void demanderNotifs(boolean deja) {
            runOnUiThread(() -> {
                String p = "android.permission.POST_NOTIFICATIONS";
                if (Build.VERSION.SDK_INT >= 33 && (!deja || shouldShowRequestPermissionRationale(p))) {
                    requestPermissions(new String[]{p}, 3);
                } else {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                }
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

        /** Range l'image dans la galerie puis ouvre le partage. Avant Android 10 : simple enregistrement. */
        @JavascriptInterface
        public void shareImage(String name, String base64) {
            byte[] png = Base64.decode(base64, Base64.DEFAULT);
            runOnUiThread(() -> {
                try {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        pendingExport = png;
                        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("image/png")
                                .putExtra(Intent.EXTRA_TITLE, name), EXPORT);
                        return;
                    }
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Carnet de jeux");
                    Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    if (uri == null) throw new IOException("galerie indisponible");
                    try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                        out.write(png);
                    }
                    Intent i = new Intent(Intent.ACTION_SEND).setType("image/png")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, "Partager"));
                } catch (IOException | RuntimeException e) {
                    js("__toast('L\\u2019image n\\u2019a pas pu \\u00eatre partag\\u00e9e')");
                }
            });
        }

        @JavascriptInterface
        public void exportFile(String name, String json) {
            runOnUiThread(() -> {
                pendingExport = json.getBytes(StandardCharsets.UTF_8);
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

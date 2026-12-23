package fr.carnetdejeux;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Tache de fond : lit Steam plusieurs fois par jour, meme application fermee. */
public class Veille extends JobService {
    private static final int TACHE = 1;
    private static final String CANAL = "succes";
    private static final Object VERROU = new Object();
    private volatile boolean stop;

    static void programmer(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(TACHE) != null) return;
        js.schedule(new JobInfo.Builder(TACHE, new ComponentName(c, Veille.class))
                .setPeriodic(4 * 3600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build());
    }

    private static AtomicFile fichier(Context c, String nom) {
        return new AtomicFile(new File(c.getFilesDir(), nom));
    }

    private static JSONObject lire(Context c, String nom) {
        try {
            return new JSONObject(new String(fichier(c, nom).readFully(), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new JSONObject();
        }
    }

    private static void ecrire(Context c, JSONObject j) {
        AtomicFile f = fichier(c, "releves.json");
        FileOutputStream out = null;
        try {
            out = f.startWrite();
            out.write(j.toString().getBytes(StandardCharsets.UTF_8));
            f.finishWrite(out);
        } catch (IOException e) {
            if (out != null) f.failWrite(out);
        }
    }

    static String releves(Context c) {
        synchronized (VERROU) {
            return lire(c, "releves.json").toString();
        }
    }

    /** La page a integre tous les releves jusqu'a l'instant t. */
    static void vider(Context c, long t) {
        synchronized (VERROU) {
            JSONObject j = lire(c, "releves.json");
            JSONArray q = j.optJSONArray("q");
            if (q == null) return;
            JSONArray reste = new JSONArray();
            for (int i = 0; i < q.length(); i++) {
                JSONObject r = q.optJSONObject(i);
                if (r != null && r.optLong("t") > t) reste.put(r);
            }
            try {
                j.put("q", reste);
            } catch (JSONException e) {
                return;
            }
            ecrire(c, j);
        }
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        stop = false;
        new Thread(() -> {
            try {
                travailler();
            } catch (JSONException | RuntimeException e) {
                /* reponse illisible : la prochaine lecture reprendra */
            }
            jobFinished(p, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        stop = true;
        return true;
    }

    private void travailler() throws JSONException {
        /* jamais de reseau sous le verrou : la page peut attendre ce fichier */
        String corps = Lecteur.demander(lire(this, "carnet.json"), Net::get);
        synchronized (VERROU) {
            JSONObject j = lire(this, "releves.json");
            Lecteur.relever(corps, j, System.currentTimeMillis());
            ecrire(this, j);
        }
        /* le controle des succes est long : il travaille sur une copie, hors verrou */
        JSONObject copie = lire(this, "releves.json");
        List<Lecteur.Perdu> perdus = Lecteur.controler(lire(this, "carnet.json"), copie,
                System.currentTimeMillis(), Net::get, () -> stop);
        synchronized (VERROU) {
            JSONObject j = lire(this, "releves.json");
            if (copie.has("alertes")) j.put("alertes", copie.get("alertes"));
            if (copie.has("controle")) j.put("controle", copie.get("controle"));
            ecrire(this, j);
        }
        for (Lecteur.Perdu x : perdus) prevenir(x);
    }

    private void prevenir(Lecteur.Perdu x) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CANAL, "100 % perdus", NotificationManager.IMPORTANCE_DEFAULT));
        Intent i = new Intent(this, MainActivity.class).putExtra("onglet", "succes")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String texte = x.nouveaux == 0 ? "Ce jeu n\u2019est plus \u00e0 100 %."
                : x.nouveaux == 1 ? "1 nouveau succ\u00e8s \u00e0 d\u00e9bloquer."
                : x.nouveaux + " nouveaux succ\u00e8s \u00e0 d\u00e9bloquer.";
        nm.notify(x.app, new Notification.Builder(this, CANAL)
                .setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("100 % perdu : " + x.nom)
                .setContentText(texte)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, i,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .build());
    }
}

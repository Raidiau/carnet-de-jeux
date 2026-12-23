package fr.carnetdejeux;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Lecture de Steam sans l'interface. Ne modifie jamais le carnet : ajoute des releves
 * dans un journal separe, que la page integre a l'ouverture suivante.
 */
final class Lecteur {
    private static final long JOUR = 20 * 3600_000L;
    private static final String API = "https://api.steampowered.com/";

    static final class Perdu {
        final int app;
        final String nom;
        final int nouveaux;

        Perdu(int app, String nom, int nouveaux) {
            this.app = app;
            this.nom = nom;
            this.nouveaux = nouveaux;
        }
    }

    private Lecteur() { }

    private static JSONObject objet(JSONObject o, String cle) throws JSONException {
        JSONObject r = o.optJSONObject(cle);
        if (r == null) {
            r = new JSONObject();
            o.put(cle, r);
        }
        return r;
    }

    /** Demande la liste des jeux. Null si Steam n'est pas connecte ou ne repond pas. */
    static String demander(JSONObject carnet, Function<String, Net.Reponse> net) {
        JSONObject cfg = carnet.optJSONObject("cfg");
        if (cfg == null || cfg.optString("key").isEmpty() || cfg.optString("sid").isEmpty()) return null;
        String qui = "?key=" + cfg.optString("key") + "&steamid=" + cfg.optString("sid") + "&format=json";
        Net.Reponse r = net.apply(API + "IPlayerService/GetOwnedGames/v1/" + qui
                + "&include_appinfo=1&include_played_free_games=1&skip_unvetted_apps=0");
        return r.code == 200 ? r.corps : null;
    }

    /** Ajoute a j les jeux dont le compteur a bouge. */
    static void relever(String corps, JSONObject j, long now) throws JSONException {
        if (corps == null) return;
        JSONObject rep = new JSONObject(corps).optJSONObject("response");
        JSONArray jeux = rep == null ? null : rep.optJSONArray("games");
        if (jeux == null) return;
        JSONObject vu = objet(j, "vu");
        JSONArray change = new JSONArray();
        for (int i = 0; i < jeux.length(); i++) {
            JSONObject g = jeux.getJSONObject(i);
            int min = g.optInt("playtime_forever");
            String app = String.valueOf(g.getInt("appid"));
            if (min <= 0 || vu.optInt(app) == min) continue;
            vu.put(app, min);
            change.put(new JSONArray().put(g.getInt("appid")).put(min)
                    .put(g.optLong("rtime_last_played")).put(g.optString("name")));
        }
        /* un releve vide compte aussi : il dit que rien n'a ete joue jusqu'ici */
        JSONArray q = j.optJSONArray("q");
        if (q == null) {
            q = new JSONArray();
            j.put("q", q);
        }
        JSONObject dernier = q.length() > 0 ? q.getJSONObject(q.length() - 1) : null;
        if (change.length() == 0 && dernier != null && dernier.getJSONArray("g").length() == 0) dernier.put("t", now);
        else q.put(new JSONObject().put("t", now).put("g", change));
        j.put("lu", now);
    }

    /** Une fois par jour : cherche les jeux a 100 % qui ont recu de nouveaux succes. */
    static List<Perdu> controler(JSONObject carnet, JSONObject j, long now, Function<String, Net.Reponse> net,
                                 BooleanSupplier stop) throws JSONException {
        List<Perdu> perdus = new ArrayList<>();
        JSONObject cfg = carnet.optJSONObject("cfg"), games = carnet.optJSONObject("games");
        if (cfg == null || games == null || cfg.optString("key").isEmpty()) return perdus;
        if (now - j.optLong("controle") < JOUR) return perdus;
        JSONObject alertes = objet(j, "alertes");
        String qui = "?key=" + cfg.optString("key") + "&steamid=" + cfg.optString("sid") + "&format=json&appid=";
        boolean complet = true;
        for (Iterator<String> it = games.keys(); it.hasNext(); ) {
            if (stop.getAsBoolean()) return perdus;
            JSONObject g = games.getJSONObject(it.next());
            JSONObject a = g.optJSONObject("ach");
            int app = g.optInt("app");
            if (app == 0 || a == null || g.optBoolean("hide") || a.optInt("t") == 0 || a.optInt("n") < a.optInt("t")) continue;
            Net.Reponse r = net.apply(API + "ISteamUserStats/GetPlayerAchievements/v1/" + qui + app);
            if (r.code == 0 || r.code == 429 || r.code >= 500) {
                complet = false;
                if (r.code == 429) break;
                continue;
            }
            if (r.code != 200) continue;
            JSONObject ps = new JSONObject(r.corps).optJSONObject("playerstats");
            JSONArray l = ps == null ? null : ps.optJSONArray("achievements");
            if (l == null || l.length() == 0) continue;
            int faits = 0;
            for (int i = 0; i < l.length(); i++) faits += l.getJSONObject(i).optInt("achieved");
            String cle = String.valueOf(app);
            if (faits < l.length()) {
                if (alertes.optInt(cle) != l.length()) {
                    alertes.put(cle, l.length());
                    perdus.add(new Perdu(app, g.optString("name"), Math.max(0, l.length() - a.optInt("t"))));
                }
            } else {
                alertes.remove(cle);
            }
        }
        if (complet) j.put("controle", now);
        return perdus;
    }
}

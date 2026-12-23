package fr.carnetdejeux;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Lecture HTTPS, limitee a Steam et a la page des versions sur GitHub. */
final class Net {
    private static final Set<String> HOTES = new HashSet<>(Arrays.asList(
            "api.steampowered.com", "store.steampowered.com", "api.github.com"));

    static final class Reponse {
        final int code;
        final String corps;

        Reponse(int code, String corps) {
            this.code = code;
            this.corps = corps;
        }
    }

    private Net() { }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    /** Code 0 si le reseau ne repond pas. */
    static Reponse get(String address) {
        HttpURLConnection c = null;
        try {
            URL url = new URL(address);
            if (!"https".equals(url.getProtocol()) || !HOTES.contains(url.getHost())) return new Reponse(0, "");
            c = (HttpURLConnection) url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "CarnetDeJeux");
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String corps = "";
            if (in != null) {
                try (InputStream s = in) {
                    corps = new String(readAll(s), StandardCharsets.UTF_8);
                }
            }
            return new Reponse(code, corps);
        } catch (IOException | RuntimeException e) {
            return new Reponse(0, "");
        } finally {
            if (c != null) c.disconnect();
        }
    }
}

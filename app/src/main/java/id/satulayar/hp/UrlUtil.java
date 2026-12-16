package id.satulayar.hp;

import java.net.URI;

/** Normalisasi URL layanan. Murni Java agar bisa diuji di JVM biasa. */
public final class UrlUtil {

    private UrlUtil() {
    }

    /**
     * Mengembalikan URL http/https yang valid, atau null bila tidak valid.
     * Tanpa skema: ditambah https://, kecuali host lokal/privat yang memakai
     * http:// (mis. server SIM di jaringan pesantren).
     */
    public static String normalize(String input) {
        if (input == null) {
            return null;
        }
        String s = input.trim();
        if (s.isEmpty() || s.contains(" ") || s.contains("\t") || s.contains("\n")) {
            return null;
        }
        String lower = s.toLowerCase();
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            if (lower.contains("://")) {
                return null; // skema lain tidak diterima sebagai layanan
            }
            String hostPart = s;
            int slash = hostPart.indexOf('/');
            if (slash >= 0) {
                hostPart = hostPart.substring(0, slash);
            }
            int colon = hostPart.indexOf(':');
            if (colon >= 0) {
                hostPart = hostPart.substring(0, colon);
            }
            s = (isLocalHost(hostPart) ? "http://" : "https://") + s;
        }
        try {
            URI uri = new URI(s);
            String scheme = uri.getScheme();
            if (!"http".equals(scheme) && !"https".equals(scheme)) {
                return null;
            }
            String host = uri.getHost();
            if (host == null || host.isEmpty()) {
                return null;
            }
            if (!host.contains(".") && !"localhost".equalsIgnoreCase(host)) {
                return null;
            }
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isLocalHost(String host) {
        if (host == null) {
            return false;
        }
        String h = host.toLowerCase();
        if (h.equals("localhost") || h.endsWith(".local")) {
            return true;
        }
        String[] p = h.split("\\.");
        if (p.length != 4) {
            return false;
        }
        int[] o = new int[4];
        try {
            for (int i = 0; i < 4; i++) {
                o[i] = Integer.parseInt(p[i]);
                if (o[i] < 0 || o[i] > 255) {
                    return false;
                }
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return o[0] == 10
                || o[0] == 127
                || (o[0] == 172 && o[1] >= 16 && o[1] <= 31)
                || (o[0] == 192 && o[1] == 168);
    }

    /** Host tanpa "www." untuk ditampilkan di kartu layanan. */
    public static String hostOf(String url) {
        if (url == null) {
            return "";
        }
        try {
            String host = new URI(url).getHost();
            if (host == null) {
                return url;
            }
            if (host.toLowerCase().startsWith("www.")) {
                host = host.substring(4);
            }
            return host;
        } catch (Exception e) {
            return url;
        }
    }

    public static boolean isHttp(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase();
        return lower.startsWith("http://") || lower.startsWith("https://");
    }
}

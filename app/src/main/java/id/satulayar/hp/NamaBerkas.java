package id.satulayar.hp;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Menentukan nama berkas unduhan yang masuk akal dan aman.
 * Murni Java agar bisa diuji di JVM biasa (tools/UjiUnduhan.java).
 */
public final class NamaBerkas {

    private static final Map<String, String> EKSTENSI = new HashMap<>();

    static {
        EKSTENSI.put("image/jpeg", "jpg");
        EKSTENSI.put("image/png", "png");
        EKSTENSI.put("image/gif", "gif");
        EKSTENSI.put("image/webp", "webp");
        EKSTENSI.put("image/bmp", "bmp");
        EKSTENSI.put("image/svg+xml", "svg");
        EKSTENSI.put("image/heic", "heic");
        EKSTENSI.put("image/heif", "heif");
        EKSTENSI.put("image/avif", "avif");
        EKSTENSI.put("video/mp4", "mp4");
        EKSTENSI.put("video/webm", "webm");
        EKSTENSI.put("video/quicktime", "mov");
        EKSTENSI.put("video/x-matroska", "mkv");
        EKSTENSI.put("video/3gpp", "3gp");
        EKSTENSI.put("audio/mpeg", "mp3");
        EKSTENSI.put("audio/ogg", "ogg");
        EKSTENSI.put("audio/wav", "wav");
        EKSTENSI.put("audio/x-wav", "wav");
        EKSTENSI.put("audio/mp4", "m4a");
        EKSTENSI.put("audio/aac", "aac");
        EKSTENSI.put("audio/opus", "opus");
        EKSTENSI.put("application/pdf", "pdf");
        EKSTENSI.put("application/zip", "zip");
        EKSTENSI.put("application/vnd.android.package-archive", "apk");
        EKSTENSI.put("application/msword", "doc");
        EKSTENSI.put("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx");
        EKSTENSI.put("application/vnd.ms-excel", "xls");
        EKSTENSI.put("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx");
        EKSTENSI.put("application/vnd.ms-powerpoint", "ppt");
        EKSTENSI.put("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx");
        EKSTENSI.put("text/plain", "txt");
        EKSTENSI.put("text/csv", "csv");
        EKSTENSI.put("text/html", "html");
        EKSTENSI.put("application/json", "json");
    }

    private NamaBerkas() {
    }

    /** Ekstensi (tanpa titik) untuk mime type, atau null bila tidak dikenal. */
    public static String ekstensiDariMime(String mime) {
        if (mime == null) {
            return null;
        }
        String m = mime.toLowerCase(Locale.US).split(";")[0].trim();
        String ext = EKSTENSI.get(m);
        if (ext != null) {
            return ext;
        }
        // Mime umum lain: ambil subtipe bila bentuknya seperti ekstensi.
        int slash = m.indexOf('/');
        if (slash > 0) {
            String sub = m.substring(slash + 1).replaceAll("^x-", "");
            if (sub.matches("[a-z0-9]{2,5}")) {
                return sub;
            }
        }
        return null;
    }

    /** Mime bersih tanpa parameter, atau null. */
    public static String mimeBersih(String mime) {
        if (mime == null) {
            return null;
        }
        String m = mime.toLowerCase(Locale.US).split(";")[0].trim();
        return m.contains("/") ? m : null;
    }

    /** Nama berkas dari header Content-Disposition, atau null. */
    public static String dariContentDisposition(String cd) {
        if (cd == null) {
            return null;
        }
        // filename*=UTF-8''nama%20berkas.jpg  (RFC 5987, didahulukan)
        String lower = cd.toLowerCase(Locale.US);
        int bintang = lower.indexOf("filename*=");
        if (bintang >= 0) {
            String nilai = potongNilai(cd.substring(bintang + "filename*=".length()));
            int kutip1 = nilai.indexOf('\'');
            int kutip2 = kutip1 >= 0 ? nilai.indexOf('\'', kutip1 + 1) : -1;
            if (kutip2 >= 0) {
                nilai = nilai.substring(kutip2 + 1);
            }
            try {
                nilai = URLDecoder.decode(nilai, "UTF-8");
            } catch (UnsupportedEncodingException | IllegalArgumentException ignored) {
            }
            if (!nilai.trim().isEmpty()) {
                return nilai.trim();
            }
        }
        int biasa = lower.indexOf("filename=");
        if (biasa >= 0) {
            String nilai = potongNilai(cd.substring(biasa + "filename=".length())).trim();
            if (nilai.length() >= 2 && nilai.startsWith("\"") && nilai.endsWith("\"")) {
                nilai = nilai.substring(1, nilai.length() - 1);
            }
            if (!nilai.isEmpty()) {
                return nilai;
            }
        }
        return null;
    }

    private static String potongNilai(String s) {
        String t = s.trim();
        if (t.startsWith("\"")) {
            int akhir = t.indexOf('"', 1);
            return akhir > 0 ? t.substring(0, akhir + 1) : t;
        }
        int titikKoma = t.indexOf(';');
        return titikKoma >= 0 ? t.substring(0, titikKoma) : t;
    }

    /** Segmen terakhir path URL sebagai calon nama berkas, atau null. */
    public static String dariUrl(String url) {
        if (url == null) {
            return null;
        }
        String s = url;
        int tanya = s.indexOf('?');
        if (tanya >= 0) {
            s = s.substring(0, tanya);
        }
        int pagar = s.indexOf('#');
        if (pagar >= 0) {
            s = s.substring(0, pagar);
        }
        int slash = s.lastIndexOf('/');
        String nama = slash >= 0 ? s.substring(slash + 1) : s;
        try {
            nama = URLDecoder.decode(nama, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException ignored) {
        }
        nama = nama.trim();
        // Segmen tanpa titik biasanya id acak (mis. /media/12345), bukan nama berkas.
        if (nama.isEmpty() || !nama.contains(".")) {
            return null;
        }
        return nama;
    }

    /**
     * Nama akhir yang aman dipakai di folder Download: tanpa path, tanpa
     * karakter terlarang, tidak kosong, dan berekstensi sesuai mime bila
     * nama asalnya tidak punya ekstensi yang masuk akal.
     */
    public static String rapikan(String calon, String mime) {
        String nama = calon == null ? "" : calon.trim();
        // Buang path apa pun (cegah ../ dan sejenisnya).
        nama = nama.replace('\\', '/');
        int slash = nama.lastIndexOf('/');
        if (slash >= 0) {
            nama = nama.substring(slash + 1);
        }
        nama = nama.replaceAll("[\\x00-\\x1F\\x7F<>:\"|?*]", "_").trim();
        while (nama.startsWith(".")) {
            nama = nama.substring(1).trim();
        }
        if (nama.isEmpty()) {
            nama = "unduhan";
        }
        String extMime = ekstensiDariMime(mime);
        int titik = nama.lastIndexOf('.');
        String extAda = titik > 0 ? nama.substring(titik + 1).toLowerCase(Locale.US) : "";
        boolean extMasukAkal = extAda.matches("[a-z0-9]{2,5}");
        if (extMime != null && !extMasukAkal) {
            nama = (titik > 0 ? nama.substring(0, titik) : nama) + "." + extMime;
        } else if (extMime != null && titik > 0 && isMimeMedia(mime)
                && !extAda.equals(extMime) && !setara(extAda, extMime)) {
            // Mis. URL berakhir .bin/.tmp padahal isinya video mp4.
            if (extAda.equals("bin") || extAda.equals("tmp") || extAda.equals("dat")
                    || extAda.equals("octet-stream")) {
                nama = nama.substring(0, titik) + "." + extMime;
            }
        }
        if (nama.length() > 180) {
            int t = nama.lastIndexOf('.');
            String ext = t > 0 ? nama.substring(t) : "";
            nama = nama.substring(0, 180 - ext.length()) + ext;
        }
        return nama;
    }

    private static boolean isMimeMedia(String mime) {
        String m = mimeBersih(mime);
        return m != null && (m.startsWith("image/") || m.startsWith("video/")
                || m.startsWith("audio/"));
    }

    private static boolean setara(String a, String b) {
        return (a.equals("jpg") && b.equals("jpeg")) || (a.equals("jpeg") && b.equals("jpg"))
                || (a.equals("mpg") && b.equals("mpeg")) || (a.equals("mpeg") && b.equals("mpg"));
    }

    /**
     * Nama berkas akhir dari semua petunjuk yang ada.
     * Urutan: Content-Disposition > nama dari URL > nama bawaan per mime.
     */
    public static String tentukan(String url, String contentDisposition, String mime,
                                  String namaBawaan) {
        String calon = dariContentDisposition(contentDisposition);
        if (calon == null) {
            calon = dariUrl(url);
        }
        if (calon == null) {
            calon = namaBawaan;
        }
        return rapikan(calon, mime);
    }
}

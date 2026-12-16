import id.satulayar.hp.UrlUtil;

/** Uji logika normalisasi URL di JVM biasa (tidak ikut ke APK). */
public class UjiUrl {
    private static int lulus = 0;
    private static int gagal = 0;

    private static void cek(String input, String diharapkan) {
        String hasil = UrlUtil.normalize(input);
        boolean ok = diharapkan == null ? hasil == null : diharapkan.equals(hasil);
        if (ok) {
            lulus++;
        } else {
            gagal++;
            System.out.println("GAGAL normalize(" + input + ") = " + hasil
                    + ", diharapkan " + diharapkan);
        }
    }

    private static void cekHost(String url, String diharapkan) {
        String hasil = UrlUtil.hostOf(url);
        if (diharapkan.equals(hasil)) {
            lulus++;
        } else {
            gagal++;
            System.out.println("GAGAL hostOf(" + url + ") = " + hasil
                    + ", diharapkan " + diharapkan);
        }
    }

    public static void main(String[] args) {
        cek("mail.google.com", "https://mail.google.com");
        cek("https://muse.ai", "https://muse.ai");
        cek("http://contoh.com/jalur?x=1", "http://contoh.com/jalur?x=1");
        cek("  web.whatsapp.com  ", "https://web.whatsapp.com");
        cek("192.168.1.10:8080/sim", "http://192.168.1.10:8080/sim");
        cek("10.0.0.5", "http://10.0.0.5");
        cek("172.16.0.9/admin", "http://172.16.0.9/admin");
        cek("8.8.8.8", "https://8.8.8.8");
        cek("localhost:3000", "http://localhost:3000");
        cek("server.local/app", "http://server.local/app");
        cek("", null);
        cek("   ", null);
        cek(null, null);
        cek("bukan url", null);
        cek("ftp://contoh.com", null);
        cek("javascript:alert(1)", null);
        cek("tanpatitik", null);
        cek("https://", null);
        cekHost("https://www.youtube.com/watch", "youtube.com");
        cekHost("https://web.whatsapp.com", "web.whatsapp.com");
        cekHost("https://mail.google.com", "mail.google.com");
        System.out.println("UjiUrl: " + lulus + " lulus, " + gagal + " gagal");
        if (gagal > 0) {
            System.exit(1);
        }
    }
}

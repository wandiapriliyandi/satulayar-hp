import id.satulayar.hp.Layanan;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Uji logika kategori + migrasi di JVM biasa (tidak ikut ke APK). */
public class UjiKategori {
    private static int lulus = 0;
    private static int gagal = 0;

    private static void cek(boolean ok, String label) {
        if (ok) {
            lulus++;
        } else {
            gagal++;
            System.out.println("GAGAL " + label);
        }
    }

    public static void main(String[] args) {
        // Migrasi data lama: kategori ditebak dari host/nama
        cek("AI".equals(Layanan.tebakKategori("Muse", "https://muse.ai")), "Muse=AI");
        cek("Chat".equals(Layanan.tebakKategori("WhatsApp Web", "https://web.whatsapp.com")), "WA=Chat");
        cek("Email".equals(Layanan.tebakKategori("Gmail", "https://mail.google.com")), "Gmail=Email");
        cek("Video".equals(Layanan.tebakKategori("YouTube", "https://www.youtube.com")), "YT=Video");
        cek("Sosial".equals(Layanan.tebakKategori("Instagram", "https://www.instagram.com")), "IG=Sosial");
        cek("Sosial".equals(Layanan.tebakKategori("TikTok", "https://www.tiktok.com")), "TikTok=Sosial");
        cek("Lainnya".equals(Layanan.tebakKategori("SIM Pesantren", "http://192.168.1.10/sim")), "asing=Lainnya");
        cek("Lainnya".equals(Layanan.tebakKategori(null, null)), "null aman");

        // Normalisasi
        cek("Lainnya".equals(Layanan.normalisasiKategori("")), "kosong=Lainnya");
        cek("Lainnya".equals(Layanan.normalisasiKategori(null)), "null=Lainnya");
        cek("Belajar Anak".equals(Layanan.normalisasiKategori("  Belajar   Anak ")), "spasi dirapikan");

        // Daftar kategori: urutan bawaan dulu, buatan pengguna abjad, dedupe huruf
        List<Layanan> list = Arrays.asList(
                Layanan.baru("A", "https://a.com", false, "Sosial"),
                Layanan.baru("B", "https://b.com", false, "ai"),
                Layanan.baru("C", "https://c.com", false, "Pesantren"),
                Layanan.baru("D", "https://d.com", false, "Belajar"),
                Layanan.baru("E", "https://e.com", false, "AI"));
        List<String> kat = Layanan.daftarKategori(list);
        cek(kat.equals(Arrays.asList("ai", "Sosial", "Belajar", "Pesantren")),
                "urutan+dedupe kategori: " + kat);

        // Pencarian + filter
        Layanan gmail = Layanan.baru("Gmail Kerja", "https://mail.google.com", false, "Email");
        cek(gmail.cocok("", null), "tanpa filter cocok");
        cek(gmail.cocok("gmail", null), "cari nama");
        cek(gmail.cocok("google", null), "cari host");
        cek(gmail.cocok("email", null), "cari kategori");
        cek(gmail.cocok("", "Email"), "filter kategori cocok");
        cek(gmail.cocok("", "email"), "filter kategori beda huruf");
        cek(!gmail.cocok("", "Video"), "filter kategori tidak cocok");
        cek(!gmail.cocok("youtube", null), "kata tidak ditemukan");
        cek(gmail.cocok("kerja", "Email"), "kata+filter cocok");
        cek(!gmail.cocok("kerja", "Video"), "kata cocok filter tidak");

        // Buka/tutup kategori
        Set<String> tertutup = new HashSet<>(Arrays.asList("video", "sosial"));
        cek(Layanan.kategoriTerbuka(tertutup, "AI", false), "kategori tidak ditutup = terbuka");
        cek(!Layanan.kategoriTerbuka(tertutup, "Video", false), "kategori ditutup = tertutup");
        cek(!Layanan.kategoriTerbuka(tertutup, "VIDEO", false), "tutup tidak peka huruf");
        cek(Layanan.kategoriTerbuka(tertutup, "Video", true), "pencarian memaksa terbuka");
        cek(Layanan.kategoriTerbuka(null, "Video", false), "tanpa data tutup = terbuka");
        cek(Layanan.kategoriTerbuka(new HashSet<>(), "Video", false), "set kosong = terbuka");

        // URL terakhir untuk dibuka lagi (satu WebView aktif, ringan RAM)
        Layanan uji = Layanan.baru("Uji", "https://contoh.com/awal", false, "AI");
        cek(uji.urlUntukDibuka().equals("https://contoh.com/awal"),
                "tanpa URL terakhir buka alamat awal");
        uji.urlTerakhir = "https://contoh.com/halaman/terakhir";
        cek(uji.urlUntukDibuka().equals("https://contoh.com/halaman/terakhir"),
                "URL terakhir dibuka lagi");
        uji.urlTerakhir = "javascript:alert(1)";
        cek(uji.urlUntukDibuka().equals("https://contoh.com/awal"),
                "URL terakhir tidak valid ditolak");
        uji.urlTerakhir = null;
        cek(uji.urlUntukDibuka().equals("https://contoh.com/awal"),
                "URL terakhir null aman");

        cek(!uji.tetapAktif, "default tetap aktif = mati (ringan RAM)");

        System.out.println("UjiKategori: " + lulus + " lulus, " + gagal + " gagal");
        if (gagal > 0) {
            System.exit(1);
        }
    }
}

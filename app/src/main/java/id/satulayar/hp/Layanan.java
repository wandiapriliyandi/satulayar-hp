package id.satulayar.hp;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Satu layanan web di hub. Tiap layanan punya id tetap. Secara default
 * profil WebView-nya sendiri (diturunkan dari id), sehingga cookie/storage
 * terpisah dari layanan lain. Pengguna bisa memilih profil login bersama:
 * layanan-layanan dengan profil yang sama berbagi satu sesi login, mis.
 * Gmail a91 + Muse a91 cukup login Google sekali, sedangkan kelompok
 * a92/a93 tetap terisolasi penuh.
 */
public final class Layanan {

    /** Kategori bawaan yang ditawarkan; pengguna bebas membuat kategori lain. */
    public static final String[] KATEGORI_BAWAAN = {
            "AI", "Chat", "Email", "Video", "Sosial", "Kerja", "Lainnya"
    };
    public static final String KATEGORI_DEFAULT = "Lainnya";

    public String id;
    public String nama;
    public String url;
    public boolean desktop;
    public String kategori;
    /** URL terakhir yang dibuka di layanan ini; dibuka lagi saat layanan dipilih. */
    public String urlTerakhir;
    /**
     * Tetap aktif di latar saat pindah layanan? Default false (ringan RAM):
     * WebView dihancurkan saat ditinggal. True: WebView tetap hidup,
     * cepat kembali tetapi makan RAM. Pilihan pengguna per layanan.
     */
    public boolean tetapAktif;
    /**
     * Kunci profil login bersama; kosong = profil sendiri seperti semula.
     * Isi bisa "bersama_<nama>" (profil bernama buatan pengguna) atau
     * "svc_<id layanan lain>" (mengikuti profil layanan itu, loginnya
     * yang sudah ada ikut dipakai).
     */
    public String profil;
    /** Nama tampilan profil bersama, mis. "a91" atau "Gmail a91". */
    public String profilLabel;

    public Layanan(String id, String nama, String url, boolean desktop, String kategori) {
        this.id = id;
        this.nama = nama;
        this.url = url;
        this.desktop = desktop;
        this.kategori = normalisasiKategori(kategori);
        this.urlTerakhir = "";
        this.tetapAktif = false;
        this.profil = "";
        this.profilLabel = "";
    }

    public static Layanan baru(String nama, String url, boolean desktop, String kategori) {
        return new Layanan(UUID.randomUUID().toString(), nama, url, desktop, kategori);
    }

    /** Rapikan nama kategori; kosong berarti Lainnya. */
    public static String normalisasiKategori(String kategori) {
        if (kategori == null) {
            return KATEGORI_DEFAULT;
        }
        String k = kategori.trim().replaceAll("\\s+", " ");
        return k.isEmpty() ? KATEGORI_DEFAULT : k;
    }

    /**
     * Tebak kategori layanan lama (data v1.1.0 ke bawah belum punya field
     * kategori) dari host/namanya. Hanya untuk migrasi; sesudah tersimpan
     * ulang, kategori pilihan pengguna yang berlaku.
     */
    public static String tebakKategori(String nama, String url) {
        String host = UrlUtil.hostOf(url == null ? "" : url).toLowerCase(Locale.ROOT);
        String n = nama == null ? "" : nama.toLowerCase(Locale.ROOT);
        if (host.contains("muse.ai") || host.contains("chatgpt") || host.contains("openai")
                || host.contains("gemini") || host.contains("claude")) {
            return "AI";
        }
        if (host.contains("whatsapp") || host.contains("telegram") || n.contains("whatsapp")) {
            return "Chat";
        }
        if (host.contains("mail.google") || host.contains("outlook") || host.contains("yahoo")
                || n.contains("gmail") || n.contains("email")) {
            return "Email";
        }
        if (host.contains("youtube") || host.contains("youtu.be")) {
            return "Video";
        }
        if (host.contains("instagram") || host.contains("tiktok") || host.contains("facebook")
                || host.contains("threads") || host.contains("twitter") || host.contains("x.com")) {
            return "Sosial";
        }
        return KATEGORI_DEFAULT;
    }

    /**
     * Daftar kategori yang sedang dipakai, urut: kategori bawaan sesuai
     * urutan KATEGORI_BAWAAN, lalu kategori buatan pengguna menurut abjad.
     * Nama yang hanya beda huruf besar/kecil dianggap satu kategori.
     */
    public static List<String> daftarKategori(List<Layanan> list) {
        Map<String, String> unik = new LinkedHashMap<>();
        for (Layanan l : list) {
            String k = normalisasiKategori(l.kategori);
            unik.putIfAbsent(k.toLowerCase(Locale.ROOT), k);
        }
        List<String> hasil = new ArrayList<>();
        for (String bawaan : KATEGORI_BAWAAN) {
            String k = unik.remove(bawaan.toLowerCase(Locale.ROOT));
            if (k != null) {
                hasil.add(k);
            }
        }
        List<String> buatan = new ArrayList<>(unik.values());
        buatan.sort(String.CASE_INSENSITIVE_ORDER);
        hasil.addAll(buatan);
        return hasil;
    }

    /**
     * Kelompok kategori ini sedang terbuka?
     * tertutup berisi nama kategori (huruf kecil) yang ditutup pengguna.
     * paksaBuka (sedang mencari / filter kategori dipilih) selalu membuka,
     * supaya hasil yang cocok tidak tersembunyi di balik kategori tertutup.
     */
    public static boolean kategoriTerbuka(Set<String> tertutup, String kategori, boolean paksaBuka) {
        if (paksaBuka) {
            return true;
        }
        if (tertutup == null) {
            return true;
        }
        return !tertutup.contains(normalisasiKategori(kategori).toLowerCase(Locale.ROOT));
    }

    /**
     * Bandingkan dua nama untuk urut A-Z alami: tidak peka huruf besar/kecil
     * dan angka dibandingkan sebagai bilangan, jadi "Gmail a9" sebelum
     * "Gmail a10" dan "muse a92" di antara "Muse a91" dan "Muse a93".
     */
    public static int bandingNama(String a, String b) {
        String x = a == null ? "" : a.trim();
        String y = b == null ? "" : b.trim();
        int i = 0;
        int j = 0;
        while (i < x.length() && j < y.length()) {
            char cx = x.charAt(i);
            char cy = y.charAt(j);
            if (Character.isDigit(cx) && Character.isDigit(cy)) {
                int awalX = i;
                while (i < x.length() && Character.isDigit(x.charAt(i))) {
                    i++;
                }
                int awalY = j;
                while (j < y.length() && Character.isDigit(y.charAt(j))) {
                    j++;
                }
                String angkaX = x.substring(awalX, i).replaceFirst("^0+(?!$)", "");
                String angkaY = y.substring(awalY, j).replaceFirst("^0+(?!$)", "");
                if (angkaX.length() != angkaY.length()) {
                    return angkaX.length() < angkaY.length() ? -1 : 1;
                }
                int beda = angkaX.compareTo(angkaY);
                if (beda != 0) {
                    return beda;
                }
            } else {
                int beda = Character.compare(
                        Character.toLowerCase(cx), Character.toLowerCase(cy));
                if (beda != 0) {
                    return beda;
                }
                i++;
                j++;
            }
        }
        if (i < x.length()) {
            return 1;
        }
        if (j < y.length()) {
            return -1;
        }
        return x.compareTo(y);
    }

    /** Salinan daftar layanan terurut nama A-Z alami; daftar asal tidak diubah. */
    public static List<Layanan> urutNama(List<Layanan> daftar) {
        List<Layanan> hasil = new ArrayList<>(daftar);
        hasil.sort((a, b) -> bandingNama(a.nama, b.nama));
        return hasil;
    }

    /** URL yang dimuat saat layanan dibuka: URL terakhir bila valid, selain itu URL awal. */
    public String urlUntukDibuka() {
        if (urlTerakhir != null && UrlUtil.isHttp(urlTerakhir.trim())) {
            return urlTerakhir.trim();
        }
        return url;
    }

    /** Cocok dengan filter kategori terpilih dan kata pencarian? */
    public boolean cocok(String kataCari, String kategoriDipilih) {
        if (kategoriDipilih != null
                && !normalisasiKategori(kategori).equalsIgnoreCase(kategoriDipilih)) {
            return false;
        }
        if (kataCari == null || kataCari.trim().isEmpty()) {
            return true;
        }
        String k = kataCari.trim().toLowerCase(Locale.ROOT);
        return nama.toLowerCase(Locale.ROOT).contains(k)
                || UrlUtil.hostOf(url).toLowerCase(Locale.ROOT).contains(k)
                || normalisasiKategori(kategori).toLowerCase(Locale.ROOT).contains(k)
                || labelProfil().toLowerCase(Locale.ROOT).contains(k);
    }

    /** Kunci profil sendiri layanan ini, diturunkan dari id tetapnya. */
    public String profilSendiri() {
        return "svc_" + id.replace("-", "");
    }

    /** Sedang memakai profil sendiri (bukan profil bersama)? */
    public boolean pakaiProfilSendiri() {
        return profil == null || profil.trim().isEmpty();
    }

    /**
     * Nama profil WebView yang benar-benar dipakai: profil bersama pilihan
     * pengguna bila ada, selain itu profil sendiri. Hanya huruf/angka/
     * garis bawah.
     */
    public String profileName() {
        return pakaiProfilSendiri() ? profilSendiri() : profil.trim();
    }

    /** Nama tampilan profil: "Sendiri" atau label profil bersama. */
    public String labelProfil() {
        if (pakaiProfilSendiri()) {
            return "Sendiri";
        }
        return profilLabel == null || profilLabel.trim().isEmpty()
                ? profil.trim() : profilLabel.trim();
    }

    /** Kunci profil bersama dari nama buatan pengguna, mis. "a91" -> "bersama_a91". */
    public static String kunciProfilBersama(String nama) {
        if (nama == null) {
            return "";
        }
        String bersih = nama.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return bersih.isEmpty() ? "" : "bersama_" + bersih;
    }

    /**
     * Profil bersama yang sudah dipakai layanan lain: kunci -> label,
     * urut label A-Z alami. Untuk pilihan di form tambah/ubah.
     */
    public static Map<String, String> daftarProfilBersama(List<Layanan> list, String kecualiId) {
        Map<String, String> unik = new LinkedHashMap<>();
        for (Layanan l : list) {
            if (l.id.equals(kecualiId) || l.pakaiProfilSendiri()) {
                continue;
            }
            unik.putIfAbsent(l.profileName(), l.labelProfil());
        }
        List<Map.Entry<String, String>> entri = new ArrayList<>(unik.entrySet());
        entri.sort((a, b) -> bandingNama(a.getValue(), b.getValue()));
        Map<String, String> hasil = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : entri) {
            hasil.put(e.getKey(), e.getValue());
        }
        return hasil;
    }

    /**
     * Profil efektif layanan ini masih dipakai layanan lain di daftar?
     * Dipakai sebelum menghapus profil: menghapus satu layanan tidak boleh
     * menghapus profil bersama (atau profil sendiri yang diikuti layanan
     * lain) yang masih dipakai.
     */
    public static boolean profilMasihDipakai(List<Layanan> sisa, Layanan l) {
        for (Layanan lain : sisa) {
            if (!lain.id.equals(l.id) && lain.profileName().equals(l.profileName())) {
                return true;
            }
        }
        return false;
    }

    // ---- Penyimpanan (SharedPreferences + JSON) ----

    private static final String PREFS = "satulayar";
    private static final String KEY_LIST = "layanan_json";
    private static final String KEY_SEEDED = "sudah_ditanam";

    public static List<Layanan> load(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!sp.getBoolean(KEY_SEEDED, false)) {
            List<Layanan> awal = bawaan();
            save(ctx, awal);
            sp.edit().putBoolean(KEY_SEEDED, true).apply();
            return awal;
        }
        List<Layanan> out = new ArrayList<>();
        String json = sp.getString(KEY_LIST, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String nama = o.optString("nama", "Layanan");
                String url = o.optString("url", "");
                // Migrasi: data versi lama belum punya "kategori".
                // Layanan tetap utuh; kategorinya ditebak dari host/nama,
                // dan tersimpan permanen pada penyimpanan berikutnya.
                String kategori = o.has("kategori")
                        ? o.optString("kategori", KATEGORI_DEFAULT)
                        : tebakKategori(nama, url);
                Layanan l = new Layanan(
                        o.getString("id"),
                        nama,
                        url,
                        o.optBoolean("desktop", false),
                        kategori);
                l.urlTerakhir = o.optString("urlTerakhir", "");
                // Data lama belum punya pilihan ini: default tidak aktif (ringan).
                l.tetapAktif = o.optBoolean("tetapAktif", false);
                // Data lama belum punya profil bersama: tetap profil
                // sendiri seperti semula, tidak ada yang tercampur.
                l.profil = o.optString("profil", "");
                l.profilLabel = o.optString("profilLabel", "");
                out.add(l);
            }
        } catch (Exception e) {
            // Data rusak: mulai dari daftar kosong, jangan crash.
            return new ArrayList<>();
        }
        return out;
    }

    public static void save(Context ctx, List<Layanan> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Layanan l : list) {
                JSONObject o = new JSONObject();
                o.put("id", l.id);
                o.put("nama", l.nama);
                o.put("url", l.url);
                o.put("desktop", l.desktop);
                o.put("kategori", normalisasiKategori(l.kategori));
                o.put("urlTerakhir", l.urlTerakhir == null ? "" : l.urlTerakhir);
                o.put("tetapAktif", l.tetapAktif);
                o.put("profil", l.profil == null ? "" : l.profil);
                o.put("profilLabel", l.profilLabel == null ? "" : l.profilLabel);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_LIST, arr.toString()).apply();
    }

    /** Perbarui satu layanan (mis. mode desktop diubah dari dalam WebView). */
    public static void update(Context ctx, String id, boolean desktop) {
        List<Layanan> list = load(ctx);
        for (Layanan l : list) {
            if (l.id.equals(id)) {
                l.desktop = desktop;
            }
        }
        save(ctx, list);
    }

    private static List<Layanan> bawaan() {
        List<Layanan> list = new ArrayList<>();
        list.add(baru("Muse", "https://muse.ai", false, "AI"));
        list.add(baru("WhatsApp Web", "https://web.whatsapp.com", true, "Chat"));
        list.add(baru("Gmail", "https://mail.google.com", false, "Email"));
        list.add(baru("YouTube", "https://www.youtube.com", false, "Video"));
        list.add(baru("Instagram", "https://www.instagram.com", false, "Sosial"));
        list.add(baru("TikTok", "https://www.tiktok.com", false, "Sosial"));
        return list;
    }
}

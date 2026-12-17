package id.satulayar.hp;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unduhan dari dalam layanan WebView, dikerjakan aplikasi sendiri (bukan
 * dilempar ke browser luar). Alasan: browser luar tidak punya cookie sesi
 * profil layanan dan tidak bisa membuka URL blob:/data: milik halaman,
 * sehingga unduhan foto/video yang butuh login selalu gagal di sana.
 *
 * - http/https: diunduh di proses aplikasi (ikut VPN khusus SatuLayar),
 *   dengan cookie profil layanan + user-agent yang sama + Referer halaman.
 * - blob: dibaca di dalam halaman lewat fetch, dikirim per potongan ke
 *   jembatan Java dengan token sekali pakai yang dibuat Java (halaman tidak
 *   bisa menulis berkas sendiri tanpa token dari unduhan yang diminta).
 * - data: didekode langsung.
 * Hasil disimpan ke folder Download HP (MediaStore di Android 10+,
 * folder publik Download di Android 7-9) dengan notifikasi progres.
 */
public final class Unduhan {

    /** Activity memeriksa izin tulis (Android 7-9); lanjut dijalankan bila boleh. */
    public interface Izin {
        boolean pastikanBolehTulis(Runnable lanjut);
    }

    private static final String KANAL = "unduhan";
    private static final long MAKS_BLOB = 2_000_000_000L;
    private static final AtomicInteger ID_NOTIF = new AtomicInteger(7000);
    // Satu aksi unduh bisa memicu dua jalur (klik halaman + DownloadListener,
    // tekan lama + tombol halaman). Pemicu URL yang sama dalam 3 detik
    // dianggap satu unduhan; kegagalan jalur kembar tidak ditampilkan bila
    // media yang sama baru saja berhasil disimpan.
    private static final Map<String, Long> PEMICU_TERAKHIR = new ConcurrentHashMap<>();
    private static final Map<String, Long> BERHASIL_TERAKHIR = new ConcurrentHashMap<>();
    private static final java.util.Set<Integer> NOTIF_FINAL =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    private static String kunci(String url) {
        return url.startsWith("data:")
                ? "data:" + url.length() + ":" + url.hashCode() : url;
    }

    private static void catatBerhasil(String kunci) {
        if (kunci != null) {
            BERHASIL_TERAKHIR.put(kunci, System.currentTimeMillis());
        }
    }

    private static boolean baruBerhasil(String kunci) {
        Long t = kunci == null ? null : BERHASIL_TERAKHIR.get(kunci);
        return t != null && System.currentTimeMillis() - t < 20000;
    }

    /** Laporkan gagal, kecuali media yang sama baru berhasil lewat jalur lain. */
    private static void laporkanGagal(Activity act, int idNotif, String nama,
                                      String sebab, String kunci) {
        if (baruBerhasil(kunci)) {
            return;
        }
        notifGagal(act, idNotif, nama, sebab);
        toast(act, "Gagal mengunduh: " + sebab);
    }

    private Unduhan() {
    }

    // ---- Pintu masuk ----

    public static void tangani(final Activity act, final WebView web,
                               final CookieManager cookieManager, final Jembatan jembatan,
                               final String url, final String userAgent,
                               final String contentDisposition, final String mime,
                               final Izin izin) {
        if (url == null || url.isEmpty()) {
            toast(act, "Tautan unduhan kosong");
            return;
        }
        final String kunci = kunci(url);
        long sekarang = System.currentTimeMillis();
        Long pemicuLalu = PEMICU_TERAKHIR.put(kunci, sekarang);
        if (pemicuLalu != null && sekarang - pemicuLalu < 3000) {
            return; // pemicu ganda untuk unduhan yang sama
        }
        mintaIzinNotifikasi(act);
        final Runnable kerja = () -> {
            String lower = url.toLowerCase(Locale.US);
            if (lower.startsWith("blob:")) {
                unduhBlob(act, web, jembatan, url, contentDisposition, mime, kunci);
            } else if (lower.startsWith("data:")) {
                unduhData(act, url, contentDisposition, mime, kunci);
            } else if (UrlUtil.isHttp(url)) {
                String ua = userAgent != null && !userAgent.isEmpty()
                        ? userAgent : web.getSettings().getUserAgentString();
                unduhHttp(act, cookieManager, url, ua, contentDisposition, mime,
                        web.getUrl(), kunci);
            } else {
                toast(act, "Jenis tautan ini tidak bisa diunduh di SatuLayar: "
                        + url.substring(0, Math.min(40, url.length())));
            }
        };
        if (izin.pastikanBolehTulis(kerja)) {
            kerja.run();
        }
    }

    private static void mintaIzinNotifikasi(Activity act) {
        if (Build.VERSION.SDK_INT >= 33
                && act.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            try {
                act.requestPermissions(
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 4301);
            } catch (Exception ignored) {
                // Tanpa izin notifikasi unduhan tetap jalan; toast tetap tampil.
            }
        }
    }

    // ---- http/https ----

    private static void unduhHttp(final Activity act, final CookieManager cookieManager,
                                  final String urlAwal, final String userAgent,
                                  final String cdListener, final String mimeListener,
                                  final String referer, final String kunci) {
        new Thread(() -> {
            int idNotif = ID_NOTIF.incrementAndGet();
            Tujuan tujuan = null;
            String nama = null;
            try {
                String url = urlAwal;
                HttpURLConnection conn = null;
                for (int lompat = 0; lompat <= 8; lompat++) {
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(60000);
                    conn.setInstanceFollowRedirects(false);
                    if (userAgent != null) {
                        conn.setRequestProperty("User-Agent", userAgent);
                    }
                    conn.setRequestProperty("Accept", "*/*");
                    conn.setRequestProperty("Accept-Encoding", "identity");
                    if (referer != null && UrlUtil.isHttp(referer)) {
                        conn.setRequestProperty("Referer", referer);
                    }
                    if (cookieManager != null) {
                        String cookie = cookieManager.getCookie(url);
                        if (cookie != null && !cookie.isEmpty()) {
                            conn.setRequestProperty("Cookie", cookie);
                        }
                    }
                    int kode = conn.getResponseCode();
                    if (kode == 301 || kode == 302 || kode == 303
                            || kode == 307 || kode == 308) {
                        String lokasi = conn.getHeaderField("Location");
                        conn.disconnect();
                        if (lokasi == null || lompat == 8) {
                            throw new Exception("Pengalihan unduhan tidak valid");
                        }
                        url = new URL(new URL(url), lokasi).toString();
                        continue;
                    }
                    if (kode != 200) {
                        throw new Exception("Server menjawab " + kode);
                    }
                    break;
                }

                String mimeServer = NamaBerkas.mimeBersih(conn.getContentType());
                String mime = mimeServer != null ? mimeServer
                        : NamaBerkas.mimeBersih(mimeListener);
                String mimeHarap = NamaBerkas.mimeBersih(mimeListener);
                if ("text/html".equals(mimeServer) && mimeHarap != null
                        && !"text/html".equals(mimeHarap)) {
                    // Yang kembali halaman web, bukan berkasnya: biasanya sesi
                    // login tidak diterima server untuk unduhan ini.
                    throw new Exception("Server mengembalikan halaman web, bukan berkas "
                            + mimeHarap + " (sesi login mungkin tidak diterima)");
                }
                String cd = conn.getHeaderField("Content-Disposition");
                nama = NamaBerkas.tentukan(url, cd != null ? cd : cdListener, mime,
                        namaBawaan(mime));
                long total = conn.getContentLengthLong();
                tujuan = bukaTujuan(act, nama, mime);
                nama = tujuan.nama;
                toast(act, "Mengunduh " + nama + "…");
                notifProgres(act, idNotif, nama, 0, total);

                long tertulis = 0;
                int persenTerakhir = -1;
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        tujuan.out.write(buf, 0, n);
                        tertulis += n;
                        if (total > 0) {
                            int persen = (int) (tertulis * 100 / total);
                            if (persen != persenTerakhir) {
                                persenTerakhir = persen;
                                notifProgres(act, idNotif, nama, tertulis, total);
                            }
                        }
                    }
                }
                if (total > 0 && tertulis != total) {
                    throw new Exception("Unduhan tidak lengkap (" + tertulis
                            + " dari " + total + " byte)");
                }
                if (tertulis == 0) {
                    throw new Exception("Berkas kosong dari server");
                }
                Uri uri = tujuan.selesai(act);
                tujuan = null;
                catatBerhasil(kunci);
                notifSelesai(act, idNotif, nama, uri, mime);
                toast(act, "Tersimpan di Download: " + nama);
            } catch (Exception e) {
                if (tujuan != null) {
                    tujuan.batal(act);
                }
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                laporkanGagal(act, idNotif, nama, sebab, kunci);
            }
        }, "unduh-layanan").start();
    }

    // ---- data: ----

    private static void unduhData(final Activity act, final String url,
                                  final String cd, final String mimeListener,
                                  final String kunci) {
        new Thread(() -> {
            int idNotif = ID_NOTIF.incrementAndGet();
            Tujuan tujuan = null;
            String nama = null;
            try {
                int koma = url.indexOf(',');
                if (koma < 0) {
                    throw new Exception("URL data tidak valid");
                }
                String kepala = url.substring(5, koma);
                String isi = url.substring(koma + 1);
                boolean base64 = kepala.toLowerCase(Locale.US).endsWith(";base64");
                String mime = NamaBerkas.mimeBersih(
                        base64 ? kepala.substring(0, kepala.length() - 7) : kepala);
                if (mime == null) {
                    mime = NamaBerkas.mimeBersih(mimeListener);
                }
                byte[] data = base64
                        ? Base64.decode(isi, Base64.DEFAULT)
                        : URLDecoder.decode(isi, "UTF-8").getBytes(StandardCharsets.UTF_8);
                if (data.length == 0) {
                    throw new Exception("Berkas kosong");
                }
                nama = NamaBerkas.tentukan(null, cd, mime, namaBawaan(mime));
                tujuan = bukaTujuan(act, nama, mime);
                nama = tujuan.nama;
                tujuan.out.write(data);
                Uri uri = tujuan.selesai(act);
                tujuan = null;
                catatBerhasil(kunci);
                notifSelesai(act, idNotif, nama, uri, mime);
                toast(act, "Tersimpan di Download: " + nama);
            } catch (Exception e) {
                if (tujuan != null) {
                    tujuan.batal(act);
                }
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                laporkanGagal(act, idNotif, nama, sebab, kunci);
            }
        }, "unduh-data").start();
    }

    // ---- blob: (dibaca di dalam halaman) ----

    /**
     * Penjaga blob yang dipasang di tiap halaman layanan. Banyak halaman
     * (termasuk Muse) membuat blob, mengklik tautan unduh, lalu langsung
     * revokeObjectURL — fetch(blob:) sesudah itu pasti "Failed to fetch"
     * walau halaman sudah bilang "Media disimpan". Penjaga ini menahan
     * objek Blob-nya sendiri (bukan URL-nya) beberapa menit sesudah dicabut,
     * dan menangkap klik unduh blob/data yang tepercaya supaya satu aksi
     * hanya memicu satu unduhan lewat jembatan.
     */
    public static String skripPenjagaBlob() {
        return "(function(){try{"
                + "function pasang(w){try{"
                + "if(!w||w.__slPenjaga)return;w.__slPenjaga=1;w.__slBlob=new Map();"
                + "var buat=w.URL.createObjectURL.bind(w.URL);"
                + "var cabut=w.URL.revokeObjectURL.bind(w.URL);"
                + "w.URL.createObjectURL=function(o){var u=buat(o);try{"
                + "if(o instanceof w.Blob){w.__slBlob.set(u,o);"
                + "if(w.__slBlob.size>50){w.__slBlob.delete(w.__slBlob.keys().next().value);}}"
                + "}catch(e){}return u;};"
                + "w.URL.revokeObjectURL=function(u){try{"
                + "setTimeout(function(){w.__slBlob.delete(u);},180000);"
                + "}catch(e){}return cabut(u);};"
                + "w.document.addEventListener('click',function(e){try{"
                + "if(!e.isTrusted)return;"
                + "var a=e.target&&e.target.closest?e.target.closest('a[download]'):null;"
                + "if(!a)return;var href=a.href||'';"
                + "if(href.indexOf('blob:')===0||href.indexOf('data:')===0){"
                + "e.preventDefault();e.stopPropagation();"
                + "SatuLayarUnduh.dariKlik(href,a.getAttribute('download')||'');}"
                + "}catch(err){}},true);"
                + "}catch(e){}}"
                + "pasang(window);"
                + "setInterval(function(){try{"
                + "var f=document.querySelectorAll('iframe');"
                + "for(var i=0;i<f.length;i++){try{pasang(f[i].contentWindow);}catch(e){}}"
                + "}catch(e){}},2000);"
                + "}catch(e){}})();";
    }

    private static void unduhBlob(final Activity act, final WebView web,
                                  final Jembatan jembatan, final String url,
                                  final String cd, final String mimeListener,
                                  final String kunci) {
        if (jembatan == null) {
            toast(act, "Unduhan blob tidak tersedia di layanan ini");
            return;
        }
        final String token = UUID.randomUUID().toString();
        jembatan.daftar(token, cd, mimeListener, kunci);
        String petunjuk = "";
        String mimeBersih = NamaBerkas.mimeBersih(mimeListener);
        if (mimeBersih != null && mimeBersih.startsWith("video/")) {
            petunjuk = "VIDEO";
        } else if (mimeBersih != null && mimeBersih.startsWith("image/")) {
            petunjuk = "IMG";
        }
        // Urutan baca: Blob yang ditahan penjaga (tahan revoke) > fetch URL >
        // media sejenis yang sedang tampil di halaman (src http dialihkan ke
        // unduhan Java bercookie, src blob dibaca langsung).
        String skrip = "(async()=>{"
                + "const TOKEN=" + JSONObject.quote(token) + ";"
                + "const URLB=" + JSONObject.quote(url) + ";"
                + "const PETUNJUK=" + JSONObject.quote(petunjuk) + ";"
                + "async function ambilBlob(u){"
                + "try{if(window.__slBlob&&window.__slBlob.has(u))"
                + "return window.__slBlob.get(u);}catch(e){}"
                + "try{var f=document.querySelectorAll('iframe');"
                + "for(var i=0;i<f.length;i++){try{var w=f[i].contentWindow;"
                + "if(w&&w.__slBlob&&w.__slBlob.has(u))return w.__slBlob.get(u);"
                + "}catch(e){}}}catch(e){}"
                + "const r=await fetch(u);return await r.blob();}"
                + "async function kirim(b){"
                + "if(!SatuLayarUnduh.mulai(TOKEN,b.type||'',b.size))return;"
                + "const CH=196608;"
                + "for(let i=0;i<b.size;i+=CH){"
                + "const buf=await b.slice(i,i+CH).arrayBuffer();"
                + "const bytes=new Uint8Array(buf);let bin='';"
                + "for(let j=0;j<bytes.length;j+=32768){"
                + "bin+=String.fromCharCode.apply(null,bytes.subarray(j,j+32768));}"
                + "if(!SatuLayarUnduh.potongan(TOKEN,btoa(bin)))return;}"
                + "SatuLayarUnduh.selesai(TOKEN);}"
                + "try{await kirim(await ambilBlob(URLB));}"
                + "catch(e){"
                + "try{"
                + "let kandidat=[];"
                + "function kumpul(doc){try{"
                + "doc.querySelectorAll('video,img').forEach(function(el){"
                + "if(PETUNJUK&&el.tagName!==PETUNJUK)return;"
                + "var src=el.currentSrc||el.src||'';"
                + "if(src&&src!==URLB){var r=el.getBoundingClientRect();"
                + "kandidat.push({s:src,luas:r.width*r.height,"
                + "video:el.tagName==='VIDEO'});}});"
                + "}catch(err){}}"
                + "kumpul(document);"
                + "document.querySelectorAll('iframe').forEach(function(f){"
                + "try{kumpul(f.contentDocument);}catch(err){}});"
                + "kandidat.sort(function(a,b){"
                + "return (b.video-a.video)||(b.luas-a.luas);});"
                + "if(kandidat.length){var src=kandidat[0].s;"
                + "if(src.indexOf('http')===0){SatuLayarUnduh.alih(TOKEN,src);return;}"
                + "await kirim(await ambilBlob(src));return;}"
                + "}catch(e2){}"
                + "try{SatuLayarUnduh.gagal(TOKEN,"
                + "'berkas di halaman sudah dicabut/kedaluwarsa sebelum sempat "
                + "dibaca, coba tekan unduh lagi');}catch(_){}"
                + "}finally{try{if(window.__slBlob)window.__slBlob.delete(URLB);"
                + "}catch(e){}}"
                + "})();";
        act.runOnUiThread(() -> web.evaluateJavascript(skrip, null));
        // Bila halaman tidak pernah menjawab, jangan diam.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (jembatan.buangBilaBelumMulai(token) && !baruBerhasil(kunci)) {
                toast(act, "Gagal mengunduh: berkas di halaman tidak terbaca "
                        + "(mungkin sudah kedaluwarsa, coba tekan unduh lagi)");
            }
        }, 60000);
    }

    /** Jembatan JS per panel; hanya menerima token yang didaftarkan Java. */
    public static final class Jembatan {

        /** Meneruskan unduhan dari klik halaman / pengalihan blob ke Activity. */
        public interface Penangan {
            void tangani(String url, String contentDisposition, String mime);
        }

        private final Activity act;
        private final Map<String, TugasBlob> tugas = new ConcurrentHashMap<>();
        private Penangan penangan;

        public Jembatan(Activity act) {
            this.act = act;
        }

        public void pasang(Penangan penangan) {
            this.penangan = penangan;
        }

        void daftar(String token, String cd, String mimeListener, String kunci) {
            TugasBlob t = new TugasBlob();
            t.cd = cd;
            t.mimeListener = mimeListener;
            t.kunci = kunci;
            t.idNotif = ID_NOTIF.incrementAndGet();
            tugas.put(token, t);
        }

        /** Klik unduh blob/data tepercaya yang ditangkap penjaga halaman. */
        @JavascriptInterface
        public void dariKlik(String href, String nama) {
            if (penangan == null || href == null) {
                return;
            }
            String cd = nama == null || nama.isEmpty() ? null
                    : "attachment; filename=\"" + nama.replace("\"", "") + "\"";
            act.runOnUiThread(() -> penangan.tangani(href, cd, null));
        }

        /** Blob mati, tapi media yang sama punya src http: unduh lewat Java. */
        @JavascriptInterface
        public void alih(String token, String urlHttp) {
            TugasBlob t = tugas.remove(token);
            if (t == null || penangan == null || urlHttp == null) {
                return;
            }
            String mime = t.mimeListener;
            act.runOnUiThread(() -> penangan.tangani(urlHttp, null, mime));
        }

        boolean buangBilaBelumMulai(String token) {
            TugasBlob t = tugas.get(token);
            if (t != null && !t.mulai) {
                tugas.remove(token);
                return true;
            }
            return false;
        }

        @JavascriptInterface
        public boolean mulai(String token, String mimeBlob, long total) {
            TugasBlob t = tugas.get(token);
            if (t == null || t.mulai) {
                return false;
            }
            t.mulai = true;
            try {
                if (total <= 0) {
                    throw new Exception("Berkas kosong di halaman");
                }
                if (total > MAKS_BLOB) {
                    throw new Exception("Berkas terlalu besar untuk diunduh di SatuLayar");
                }
                t.total = total;
                t.mime = NamaBerkas.mimeBersih(mimeBlob);
                if (t.mime == null) {
                    t.mime = NamaBerkas.mimeBersih(t.mimeListener);
                }
                t.nama = NamaBerkas.tentukan(null, t.cd, t.mime, namaBawaan(t.mime));
                t.tujuan = bukaTujuan(act, t.nama, t.mime);
                t.nama = t.tujuan.nama;
                toast(act, "Mengunduh " + t.nama + "…");
                notifProgres(act, t.idNotif, t.nama, 0, t.total);
                return true;
            } catch (Exception e) {
                tugas.remove(token);
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                laporkanGagal(act, t.idNotif, t.nama, sebab, t.kunci);
                return false;
            }
        }

        @JavascriptInterface
        public boolean potongan(String token, String base64) {
            TugasBlob t = tugas.get(token);
            if (t == null || t.tujuan == null) {
                return false;
            }
            try {
                byte[] data = Base64.decode(base64, Base64.DEFAULT);
                synchronized (t) {
                    t.tujuan.out.write(data);
                    t.tertulis += data.length;
                }
                if (t.total > 0) {
                    int persen = (int) (t.tertulis * 100 / t.total);
                    if (persen != t.persenTerakhir) {
                        t.persenTerakhir = persen;
                        notifProgres(act, t.idNotif, t.nama, t.tertulis, t.total);
                    }
                    if (t.tertulis >= t.total) {
                        // Byte sudah lengkap. Bila halaman tidak kunjung
                        // memanggil selesai (pindah halaman, skrip mati),
                        // finalkan dari Java supaya notifikasi tidak
                        // nyangkut di 100% selamanya.
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            TugasBlob masih = tugas.get(token);
                            if (masih == t && t.tertulis >= t.total) {
                                selesai(token);
                            }
                        }, 8000);
                    }
                }
                return true;
            } catch (Exception e) {
                gagal(token, e.getMessage() == null ? e.toString() : e.getMessage());
                return false;
            }
        }

        @JavascriptInterface
        public void selesai(String token) {
            TugasBlob t = tugas.remove(token);
            if (t == null || t.tujuan == null) {
                return;
            }
            try {
                if (t.total > 0 && t.tertulis != t.total) {
                    throw new Exception("Unduhan tidak lengkap (" + t.tertulis
                            + " dari " + t.total + " byte)");
                }
                Uri uri = t.tujuan.selesai(act);
                t.tujuan = null;
                catatBerhasil(t.kunci);
                notifSelesai(act, t.idNotif, t.nama, uri, t.mime);
                toast(act, "Tersimpan di Download: " + t.nama);
            } catch (Exception e) {
                if (t.tujuan != null) {
                    t.tujuan.batal(act);
                }
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                laporkanGagal(act, t.idNotif, t.nama, sebab, t.kunci);
            }
        }

        @JavascriptInterface
        public void gagal(String token, String sebab) {
            TugasBlob t = tugas.remove(token);
            if (t == null) {
                return;
            }
            if (t.tujuan != null) {
                t.tujuan.batal(act);
            }
            laporkanGagal(act, t.idNotif, t.nama, sebab, t.kunci);
        }
    }

    private static final class TugasBlob {
        String kunci;
        String cd;
        String mimeListener;
        String mime;
        String nama;
        long total;
        long tertulis;
        int idNotif;
        int persenTerakhir = -1;
        boolean mulai;
        Tujuan tujuan;
    }

    // ---- Tujuan simpan: folder Download ----

    private static final class Tujuan {
        OutputStream out;
        Uri uriMediaStore;
        File berkas;
        String nama;

        Uri selesai(Context ctx) throws Exception {
            out.flush();
            out.close();
            if (uriMediaStore != null) {
                ContentValues nilai = new ContentValues();
                nilai.put(MediaStore.Downloads.IS_PENDING, 0);
                ctx.getContentResolver().update(uriMediaStore, nilai, null, null);
                long ukuran = -1;
                try (android.database.Cursor c = ctx.getContentResolver().query(
                        uriMediaStore,
                        new String[]{MediaStore.Downloads.SIZE}, null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        ukuran = c.getLong(0);
                    }
                } catch (Exception ignored) {
                }
                if (ukuran == 0) {
                    throw new Exception("Berkas di folder Download kosong");
                }
                return uriMediaStore;
            }
            if (!berkas.isFile() || berkas.length() == 0) {
                throw new Exception("Berkas di folder Download tidak ditemukan");
            }
            MediaScannerConnection.scanFile(ctx,
                    new String[]{berkas.getAbsolutePath()}, null, null);
            return BerkasProvider.uriUnduhan(nama);
        }

        void batal(Context ctx) {
            try {
                out.close();
            } catch (Exception ignored) {
            }
            try {
                if (uriMediaStore != null) {
                    ctx.getContentResolver().delete(uriMediaStore, null, null);
                } else if (berkas != null) {
                    berkas.delete();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static Tujuan bukaTujuan(Context ctx, String nama, String mime)
            throws Exception {
        Tujuan t = new Tujuan();
        t.nama = nama;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues nilai = new ContentValues();
            nilai.put(MediaStore.Downloads.DISPLAY_NAME, nama);
            if (mime != null) {
                nilai.put(MediaStore.Downloads.MIME_TYPE, mime);
            }
            nilai.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS);
            nilai.put(MediaStore.Downloads.IS_PENDING, 1);
            t.uriMediaStore = ctx.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, nilai);
            if (t.uriMediaStore == null) {
                throw new Exception("Folder Download tidak bisa ditulis");
            }
            t.out = ctx.getContentResolver().openOutputStream(t.uriMediaStore);
            if (t.out == null) {
                throw new Exception("Folder Download tidak bisa ditulis");
            }
        } else {
            File dir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS);
            if (!dir.exists() && !dir.mkdirs()) {
                throw new Exception("Folder Download tidak bisa dibuat");
            }
            File berkas = new File(dir, nama);
            int urut = 1;
            while (berkas.exists()) {
                int titik = nama.lastIndexOf('.');
                String dasar = titik > 0 ? nama.substring(0, titik) : nama;
                String ext = titik > 0 ? nama.substring(titik) : "";
                berkas = new File(dir, dasar + " (" + urut + ")" + ext);
                urut++;
            }
            t.berkas = berkas;
            t.nama = berkas.getName();
            t.out = new FileOutputStream(berkas);
        }
        return t;
    }

    private static String namaBawaan(String mime) {
        String jenis = "unduhan";
        if (mime != null) {
            if (mime.startsWith("image/")) {
                jenis = "foto";
            } else if (mime.startsWith("video/")) {
                jenis = "video";
            } else if (mime.startsWith("audio/")) {
                jenis = "audio";
            } else if (mime.equals("application/pdf")) {
                jenis = "dokumen";
            }
        }
        String cap = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        return jenis + "-" + cap;
    }

    // ---- Notifikasi & toast ----

    private static NotificationManager manajerNotif(Context ctx) {
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(
                    KANAL, "Unduhan", NotificationManager.IMPORTANCE_LOW));
        }
        return nm;
    }

    private static Notification.Builder pembangunNotif(Context ctx) {
        if (Build.VERSION.SDK_INT >= 26) {
            return new Notification.Builder(ctx, KANAL);
        }
        return new Notification.Builder(ctx);
    }

    private static void notifProgres(Context ctx, int id, String nama,
                                     long tertulis, long total) {
        if (NOTIF_FINAL.contains(id)) {
            return; // progres telat tidak menimpa notifikasi selesai/gagal
        }
        try {
            NotificationManager nm = manajerNotif(ctx);
            if (nm == null) {
                return;
            }
            Notification.Builder b = pembangunNotif(ctx)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("Mengunduh " + nama)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true);
            if (total > 0) {
                int persen = (int) (tertulis * 100 / total);
                b.setContentText(persen >= 100
                        ? "100% • menyelesaikan…"
                        : persen + "% • " + ukuran(tertulis)
                        + " dari " + ukuran(total));
                b.setProgress(100, persen, false);
            } else {
                b.setContentText(ukuran(tertulis));
                b.setProgress(0, 0, true);
            }
            nm.notify(id, b.build());
        } catch (Exception ignored) {
        }
    }

    private static void notifSelesai(Context ctx, int id, String nama,
                                     Uri uri, String mime) {
        NOTIF_FINAL.add(id);
        NotificationManager nm = manajerNotif(ctx);
        if (nm == null) {
            return;
        }
        // Batalkan notifikasi progres ongoing dulu, baru tampilkan yang
        // selesai: sebagian HP tidak mengganti notifikasi ongoing dengan
        // benar bila hanya ditimpa id yang sama.
        try {
            nm.cancel(id);
        } catch (Exception ignored) {
        }
        Notification.Builder b = pembangunNotif(ctx)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Selesai mengunduh " + nama)
                .setContentText("Tersimpan di folder Download")
                .setOngoing(false)
                .setProgress(0, 0, false)
                .setAutoCancel(true);
        try {
            if (uri != null) {
                Intent buka = new Intent(Intent.ACTION_VIEW);
                buka.setDataAndType(uri, mime != null ? mime : "*/*");
                buka.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                int bendera = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0);
                b.setContentIntent(PendingIntent.getActivity(ctx, id, buka, bendera));
            }
            nm.notify(id, b.build());
        } catch (Exception e) {
            // Apa pun yang gagal, notifikasi selesai tetap harus tampil
            // menggantikan progres yang nyangkut.
            try {
                nm.notify(id, pembangunNotif(ctx)
                        .setSmallIcon(android.R.drawable.stat_sys_download_done)
                        .setContentTitle("Selesai mengunduh " + nama)
                        .setContentText("Tersimpan di folder Download")
                        .setOngoing(false)
                        .setAutoCancel(true)
                        .build());
            } catch (Exception ignored) {
            }
        }
    }

    private static void notifGagal(Context ctx, int id, String nama, String sebab) {
        NOTIF_FINAL.add(id);
        try {
            NotificationManager nm = manajerNotif(ctx);
            if (nm == null) {
                return;
            }
            try {
                nm.cancel(id);
            } catch (Exception ignored) {
            }
            nm.notify(id, pembangunNotif(ctx)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Gagal mengunduh"
                            + (nama == null ? "" : " " + nama))
                    .setContentText(sebab)
                    .setStyle(new Notification.BigTextStyle().bigText(sebab))
                    .setOngoing(false)
                    .setProgress(0, 0, false)
                    .setAutoCancel(true)
                    .build());
        } catch (Exception ignored) {
        }
    }

    private static String ukuran(long byte_) {
        if (byte_ < 1024) {
            return byte_ + " B";
        }
        if (byte_ < 1024 * 1024) {
            return String.format(Locale.US, "%.0f KB", byte_ / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", byte_ / 1048576.0);
    }

    private static void toast(final Activity act, final String pesan) {
        act.runOnUiThread(() ->
                Toast.makeText(act, pesan, Toast.LENGTH_LONG).show());
    }
}

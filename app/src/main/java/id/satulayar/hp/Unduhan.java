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
        mintaIzinNotifikasi(act);
        final Runnable kerja = () -> {
            String lower = url.toLowerCase(Locale.US);
            if (lower.startsWith("blob:")) {
                unduhBlob(act, web, jembatan, url, contentDisposition, mime);
            } else if (lower.startsWith("data:")) {
                unduhData(act, url, contentDisposition, mime);
            } else if (UrlUtil.isHttp(url)) {
                String ua = userAgent != null && !userAgent.isEmpty()
                        ? userAgent : web.getSettings().getUserAgentString();
                unduhHttp(act, cookieManager, url, ua, contentDisposition, mime,
                        web.getUrl());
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
                                  final String referer) {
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
                notifSelesai(act, idNotif, nama, uri, mime);
                toast(act, "Tersimpan di Download: " + nama);
            } catch (Exception e) {
                if (tujuan != null) {
                    tujuan.batal(act);
                }
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                notifGagal(act, idNotif, nama, sebab);
                toast(act, "Gagal mengunduh: " + sebab);
            }
        }, "unduh-layanan").start();
    }

    // ---- data: ----

    private static void unduhData(final Activity act, final String url,
                                  final String cd, final String mimeListener) {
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
                notifSelesai(act, idNotif, nama, uri, mime);
                toast(act, "Tersimpan di Download: " + nama);
            } catch (Exception e) {
                if (tujuan != null) {
                    tujuan.batal(act);
                }
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                notifGagal(act, idNotif, nama, sebab);
                toast(act, "Gagal mengunduh: " + sebab);
            }
        }, "unduh-data").start();
    }

    // ---- blob: (dibaca di dalam halaman) ----

    private static void unduhBlob(final Activity act, final WebView web,
                                  final Jembatan jembatan, final String url,
                                  final String cd, final String mimeListener) {
        if (jembatan == null) {
            toast(act, "Unduhan blob tidak tersedia di layanan ini");
            return;
        }
        final String token = UUID.randomUUID().toString();
        jembatan.daftar(token, cd, mimeListener);
        String skrip = "(async()=>{try{"
                + "const r=await fetch(" + JSONObject.quote(url) + ");"
                + "const b=await r.blob();"
                + "if(!SatuLayarUnduh.mulai(" + JSONObject.quote(token)
                + ",b.type||'',b.size))return;"
                + "const CH=196608;"
                + "for(let i=0;i<b.size;i+=CH){"
                + "const buf=await b.slice(i,i+CH).arrayBuffer();"
                + "const bytes=new Uint8Array(buf);let bin='';"
                + "for(let j=0;j<bytes.length;j+=32768){"
                + "bin+=String.fromCharCode.apply(null,bytes.subarray(j,j+32768));}"
                + "if(!SatuLayarUnduh.potongan(" + JSONObject.quote(token)
                + ",btoa(bin)))return;}"
                + "SatuLayarUnduh.selesai(" + JSONObject.quote(token) + ");"
                + "}catch(e){try{SatuLayarUnduh.gagal(" + JSONObject.quote(token)
                + ",String((e&&e.message)||e));}catch(_){}}})();";
        act.runOnUiThread(() -> web.evaluateJavascript(skrip, null));
        // Bila halaman tidak pernah menjawab (blob sudah kedaluwarsa dsb.),
        // jangan diam: laporkan gagal dan buang tokennya.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (jembatan.buangBilaBelumMulai(token)) {
                toast(act, "Gagal mengunduh: berkas di halaman tidak terbaca "
                        + "(mungkin sudah kedaluwarsa, coba buka lagi fotonya)");
            }
        }, 60000);
    }

    /** Jembatan JS per panel; hanya menerima token yang didaftarkan Java. */
    public static final class Jembatan {
        private final Activity act;
        private final Map<String, TugasBlob> tugas = new ConcurrentHashMap<>();

        public Jembatan(Activity act) {
            this.act = act;
        }

        void daftar(String token, String cd, String mimeListener) {
            TugasBlob t = new TugasBlob();
            t.cd = cd;
            t.mimeListener = mimeListener;
            t.idNotif = ID_NOTIF.incrementAndGet();
            tugas.put(token, t);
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
                notifGagal(act, t.idNotif, t.nama, sebab);
                toast(act, "Gagal mengunduh: " + sebab);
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
                notifSelesai(act, t.idNotif, t.nama, uri, t.mime);
                toast(act, "Tersimpan di Download: " + t.nama);
            } catch (Exception e) {
                if (t.tujuan != null) {
                    t.tujuan.batal(act);
                }
                String sebab = e.getMessage() == null ? e.toString() : e.getMessage();
                notifGagal(act, t.idNotif, t.nama, sebab);
                toast(act, "Gagal mengunduh: " + sebab);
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
            notifGagal(act, t.idNotif, t.nama, sebab);
            toast(act, "Gagal mengunduh: " + sebab);
        }
    }

    private static final class TugasBlob {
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
                return uriMediaStore;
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
                b.setContentText(persen + "% • " + ukuran(tertulis)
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
        try {
            NotificationManager nm = manajerNotif(ctx);
            if (nm == null) {
                return;
            }
            Notification.Builder b = pembangunNotif(ctx)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Unduhan selesai")
                    .setContentText(nama + " • folder Download")
                    .setAutoCancel(true);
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
        } catch (Exception ignored) {
        }
    }

    private static void notifGagal(Context ctx, int id, String nama, String sebab) {
        try {
            NotificationManager nm = manajerNotif(ctx);
            if (nm == null) {
                return;
            }
            nm.notify(id, pembangunNotif(ctx)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("Gagal mengunduh"
                            + (nama == null ? "" : " " + nama))
                    .setContentText(sebab)
                    .setStyle(new Notification.BigTextStyle().bigText(sebab))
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

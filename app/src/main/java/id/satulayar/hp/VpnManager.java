package id.satulayar.hp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

import com.wireguard.android.backend.BackendException;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;
import com.wireguard.config.Interface;
import com.wireguard.config.Peer;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * VPN WireGuard khusus SatuLayar.
 *
 * Konfigurasi berasal dari file .conf milik pengguna sendiri (mis. hasil
 * generate Proton VPN Free) — tidak ada kredensial/server bawaan di APK.
 * Saat tunnel dinyalakan, Interface dibangun ulang dengan
 * includeApplication(paket aplikasi ini), yang oleh GoBackend diterjemahkan
 * menjadi VpnService.Builder.addAllowedApplication(...). Hasilnya hanya
 * trafik SatuLayar yang masuk VPN; aplikasi lain di HP tidak ikut.
 */
final class VpnManager {

    static final int REQ_IZIN_VPN = 51;

    interface Pendengar {
        void statusBerubah();
    }

    private static GoBackend backend;
    private static Pendengar pendengar;
    private static volatile boolean menyambung = false;
    private static volatile String kesalahanTerakhir = null;

    private static final Tunnel tunnel = new Tunnel() {
        @Override
        public String getName() {
            return "satulayar";
        }

        @Override
        public void onStateChange(State newState) {
            beriTahu();
        }
    };

    private VpnManager() {
    }

    static void setPendengar(Pendengar p) {
        pendengar = p;
    }

    private static void beriTahu() {
        Pendengar p = pendengar;
        if (p != null) {
            p.statusBerubah();
        }
    }

    private static GoBackend backend(Context ctx) {
        if (backend == null) {
            backend = new GoBackend(ctx.getApplicationContext());
        }
        return backend;
    }

    // ---- Konfigurasi tersimpan (penyimpanan internal aplikasi) ----

    private static File berkasConfig(Context ctx) {
        return new File(ctx.getFilesDir(), "wireguard.conf");
    }

    static boolean adaConfig(Context ctx) {
        return berkasConfig(ctx).exists();
    }

    static String labelEndpoint(Context ctx) {
        return ctx.getSharedPreferences("satulayar", Context.MODE_PRIVATE)
                .getString("vpn_endpoint", "");
    }

    /**
     * Validasi lalu simpan config. Mengembalikan label endpoint bila sukses,
     * atau melempar Exception dengan pesan Indonesia bila gagal.
     */
    static String imporConfig(Context ctx, String teks) throws Exception {
        Config config = parse(teks);
        String endpoint = endpointDari(config);
        File f = berkasConfig(ctx);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(teks.getBytes(StandardCharsets.UTF_8));
        }
        // Berkas berisi private key: hanya pemilik aplikasi yang boleh membaca.
        f.setReadable(false, false);
        f.setReadable(true, true);
        f.setWritable(false, false);
        f.setWritable(true, true);
        ctx.getSharedPreferences("satulayar", Context.MODE_PRIVATE)
                .edit().putString("vpn_endpoint", endpoint).apply();
        kesalahanTerakhir = null;
        beriTahu();
        return endpoint;
    }

    static void hapusConfig(Context ctx) {
        berkasConfig(ctx).delete();
        ctx.getSharedPreferences("satulayar", Context.MODE_PRIVATE)
                .edit().remove("vpn_endpoint").apply();
        kesalahanTerakhir = null;
        beriTahu();
    }

    private static Config parse(String teks) throws Exception {
        if (teks == null || teks.trim().isEmpty()) {
            throw new Exception("Config kosong");
        }
        Config config;
        try {
            config = Config.parse(new ByteArrayInputStream(
                    teks.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new Exception("Config WireGuard tidak valid: " + pesanSingkat(e));
        }
        if (config.getPeers().isEmpty()) {
            throw new Exception("Config tidak punya bagian [Peer] (server)");
        }
        if (!config.getPeers().get(0).getEndpoint().isPresent()) {
            throw new Exception("Config tidak punya Endpoint server");
        }
        return config;
    }

    private static String endpointDari(Config config) {
        return config.getPeers().get(0).getEndpoint()
                .map(Object::toString).orElse("");
    }

    /**
     * Muat config tersimpan dan paksa hanya aplikasi ini yang masuk VPN,
     * apa pun isi IncludedApplications pada file impor.
     */
    private static Config muatConfigKhususAplikasiIni(Context ctx) throws Exception {
        File f = berkasConfig(ctx);
        byte[] data = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) {
            int terbaca = 0;
            while (terbaca < data.length) {
                int n = in.read(data, terbaca, data.length - terbaca);
                if (n < 0) {
                    break;
                }
                terbaca += n;
            }
        }
        Config asli = parse(new String(data, StandardCharsets.UTF_8));
        Interface i = asli.getInterface();
        Interface.Builder b = new Interface.Builder()
                .setKeyPair(i.getKeyPair())
                .addAddresses(i.getAddresses())
                .addDnsServers(i.getDnsServers())
                .addDnsSearchDomains(i.getDnsSearchDomains())
                .includeApplication(ctx.getPackageName());
        if (i.getListenPort().isPresent()) {
            b.setListenPort(i.getListenPort().get());
        }
        if (i.getMtu().isPresent()) {
            b.setMtu(i.getMtu().get());
        }
        Config.Builder cb = new Config.Builder().setInterface(b.build());
        for (Peer p : asli.getPeers()) {
            cb.addPeer(p);
        }
        return cb.build();
    }

    // ---- Nyala / mati ----

    static boolean sedangAktif(Context ctx) {
        try {
            return backend(ctx).getRunningTunnelNames().contains(tunnel.getName());
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean sedangMenyambung() {
        return menyambung;
    }

    static String kesalahanTerakhir() {
        return kesalahanTerakhir;
    }

    /**
     * Minta izin VPN Android bila perlu. Mengembalikan true bila izin sudah
     * ada dan penyalaan langsung dimulai; false bila dialog izin ditampilkan
     * (hasilnya diteruskan lewat onActivityResult REQ_IZIN_VPN).
     */
    static boolean nyalakan(Activity activity) {
        if (!adaConfig(activity)) {
            kesalahanTerakhir = "Belum ada config WireGuard. Impor file .conf dulu.";
            beriTahu();
            return true;
        }
        Intent izin = VpnService.prepare(activity);
        if (izin != null) {
            activity.startActivityForResult(izin, REQ_IZIN_VPN);
            return false;
        }
        mulaiSambung(activity);
        return true;
    }

    static void izinDitolak() {
        kesalahanTerakhir = "Izin VPN ditolak, VPN tidak dinyalakan.";
        beriTahu();
    }

    static void mulaiSambung(final Context ctx) {
        if (menyambung) {
            return;
        }
        menyambung = true;
        kesalahanTerakhir = null;
        beriTahu();
        new Thread(() -> {
            try {
                Config config = muatConfigKhususAplikasiIni(ctx);
                backend(ctx).setState(tunnel, Tunnel.State.UP, config);
            } catch (Throwable t) {
                kesalahanTerakhir = terjemahkanKesalahan(t);
            } finally {
                menyambung = false;
                beriTahu();
            }
        }, "vpn-nyala").start();
    }

    static void matikan(final Context ctx) {
        new Thread(() -> {
            try {
                backend(ctx).setState(tunnel, Tunnel.State.DOWN, null);
                kesalahanTerakhir = null;
            } catch (Throwable t) {
                kesalahanTerakhir = terjemahkanKesalahan(t);
            } finally {
                beriTahu();
            }
        }, "vpn-mati").start();
    }

    private static String terjemahkanKesalahan(Throwable t) {
        if (t instanceof BackendException) {
            BackendException.Reason r = ((BackendException) t).getReason();
            switch (r) {
                case VPN_NOT_AUTHORIZED:
                    return "VPN belum diizinkan Android. Coba nyalakan lagi dan setujui izinnya.";
                case DNS_RESOLUTION_FAILURE:
                    return "Nama server VPN tidak bisa diterjemahkan (DNS gagal). Periksa koneksi internet dan config.";
                case TUN_CREATION_ERROR:
                    return "Antarmuka VPN gagal dibuat di HP ini.";
                case UNABLE_TO_START_VPN:
                    return "Layanan VPN Android gagal dimulai.";
                case TUNNEL_MISSING_CONFIG:
                    return "Config tunnel hilang. Impor ulang file .conf.";
                case GO_ACTIVATION_ERROR_CODE:
                    return "Mesin WireGuard gagal aktif (kode " + formatDari(t) + "). Config mungkin ditolak server atau tidak valid.";
                default:
                    return "VPN gagal: " + r + " " + formatDari(t);
            }
        }
        return "VPN gagal: " + pesanSingkat(t);
    }

    private static String formatDari(Throwable t) {
        Object[] f = ((BackendException) t).getFormat();
        if (f == null || f.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder("(");
        for (int i = 0; i < f.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(f[i]);
        }
        return sb.append(")").toString();
    }

    private static String pesanSingkat(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) {
            m = t.getClass().getSimpleName();
        }
        return m.length() > 220 ? m.substring(0, 220) + "…" : m;
    }
}

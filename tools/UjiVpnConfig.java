import com.wireguard.config.Config;
import com.wireguard.config.Interface;
import com.wireguard.config.Peer;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Uji logika config WireGuard di JVM biasa (tidak ikut ke APK):
 * parse .conf, lalu bangun ulang Interface dengan includeApplication
 * hanya paket SatuLayar — persis yang dilakukan VpnManager sebelum
 * GoBackend menerjemahkannya menjadi addAllowedApplication.
 * Kunci di sini kunci contoh buatan, bukan kredensial sungguhan.
 */
public class UjiVpnConfig {
    public static void main(String[] args) throws Exception {
        String priv = Base64.getEncoder().encodeToString(new byte[32]);
        byte[] pubBytes = new byte[32];
        pubBytes[0] = 7;
        String pub = Base64.getEncoder().encodeToString(pubBytes);

        String conf = "[Interface]\n"
                + "PrivateKey = " + priv + "\n"
                + "Address = 10.2.0.2/32\n"
                + "DNS = 10.2.0.1\n"
                + "IncludedApplications = com.contoh.lain\n"
                + "\n[Peer]\n"
                + "PublicKey = " + pub + "\n"
                + "AllowedIPs = 0.0.0.0/0, ::/0\n"
                + "Endpoint = contoh-server.example.com:51820\n"
                + "PersistentKeepalive = 25\n";

        Config asli = Config.parse(new ByteArrayInputStream(
                conf.getBytes(StandardCharsets.UTF_8)));
        cek(asli.getPeers().size() == 1, "satu peer terbaca");
        cek(asli.getPeers().get(0).getEndpoint().isPresent(), "endpoint ada");
        cek(asli.getPeers().get(0).getEndpoint().get().toString()
                .contains("contoh-server.example.com"), "endpoint benar");
        cek(asli.getInterface().getIncludedApplications()
                .contains("com.contoh.lain"), "config asal memang menyebut aplikasi lain");

        Interface i = asli.getInterface();
        Interface baru = new Interface.Builder()
                .setKeyPair(i.getKeyPair())
                .addAddresses(i.getAddresses())
                .addDnsServers(i.getDnsServers())
                .addDnsSearchDomains(i.getDnsSearchDomains())
                .includeApplication("id.satulayar.hp")
                .build();
        cek(baru.getIncludedApplications().size() == 1
                        && baru.getIncludedApplications().contains("id.satulayar.hp"),
                "hanya id.satulayar.hp yang masuk VPN");
        cek(baru.getExcludedApplications().isEmpty(), "tidak ada aplikasi dikecualikan");
        cek(baru.getAddresses().equals(i.getAddresses()), "alamat tunnel dipertahankan");
        cek(baru.getDnsServers().equals(i.getDnsServers()), "DNS dipertahankan");

        Config.Builder cb = new Config.Builder().setInterface(baru);
        for (Peer p : asli.getPeers()) {
            cb.addPeer(p);
        }
        Config hasil = cb.build();
        cek(hasil.getPeers().size() == 1, "config hasil tetap satu peer");

        boolean ditolak = false;
        try {
            Config.parse(new ByteArrayInputStream(
                    "bukan config".getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            ditolak = true;
        }
        cek(ditolak, "config rusak ditolak parser");

        System.out.println("UjiVpnConfig: semua lulus");
    }

    private static void cek(boolean ok, String label) {
        System.out.println((ok ? "LULUS " : "GAGAL ") + label);
        if (!ok) {
            System.exit(1);
        }
    }
}

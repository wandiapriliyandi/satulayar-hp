import id.satulayar.hp.NamaBerkas;

/** Uji logika nama berkas unduhan di JVM biasa (tidak ikut ke APK). */
public class UjiUnduhan {
    private static int lulus = 0;
    private static int gagal = 0;

    private static void cek(String label, String hasil, String diharapkan) {
        if (diharapkan.equals(hasil)) {
            lulus++;
        } else {
            gagal++;
            System.out.println("GAGAL " + label + " = " + hasil
                    + ", diharapkan " + diharapkan);
        }
    }

    public static void main(String[] args) {
        // Content-Disposition didahulukan, termasuk RFC 5987.
        cek("cd biasa",
                NamaBerkas.tentukan("https://x.com/a.bin",
                        "attachment; filename=\"laporan.pdf\"", "application/pdf", "dokumen"),
                "laporan.pdf");
        cek("cd rfc5987",
                NamaBerkas.tentukan(null,
                        "attachment; filename*=UTF-8''foto%20keluarga.jpg",
                        "image/jpeg", "foto"),
                "foto keluarga.jpg");
        // Nama dari URL.
        cek("dari url",
                NamaBerkas.tentukan("https://cdn.x.com/media/VID-2026.mp4?token=abc",
                        null, "video/mp4", "video"),
                "VID-2026.mp4");
        cek("url terenkode",
                NamaBerkas.tentukan("https://x.com/foto%20saya.png", null,
                        "image/png", "foto"),
                "foto saya.png");
        // Segmen URL tanpa ekstensi = id acak, pakai nama bawaan + ekstensi mime.
        cek("id acak blob",
                NamaBerkas.tentukan("blob:https://web.whatsapp.com/9f2c-uuid",
                        null, "image/jpeg", "foto-20261217-151600"),
                "foto-20261217-151600.jpg");
        cek("video tanpa nama",
                NamaBerkas.tentukan(null, null, "video/mp4", "video-20261217-151600"),
                "video-20261217-151600.mp4");
        // Ekstensi menyesatkan diganti sesuai isi.
        cek("bin jadi mp4",
                NamaBerkas.tentukan("https://x.com/unduh.bin", null,
                        "video/mp4", "video"),
                "unduh.mp4");
        // Keamanan: path traversal dan karakter terlarang dibuang.
        cek("traversal",
                NamaBerkas.tentukan(null, "attachment; filename=\"../../jahat.jpg\"",
                        "image/jpeg", "foto"),
                "jahat.jpg");
        cek("karakter terlarang",
                NamaBerkas.rapikan("a:b*c?d.jpg", "image/jpeg"),
                "a_b_c_d.jpg");
        cek("kosong jadi unduhan",
                NamaBerkas.rapikan("", "application/pdf"),
                "unduhan.pdf");
        cek("titik depan dibuang",
                NamaBerkas.rapikan(".tersembunyi.png", "image/png"),
                "tersembunyi.png");
        // Mime dengan parameter.
        cek("mime berparameter",
                NamaBerkas.tentukan(null, null, "image/jpeg; charset=binary", "foto"),
                "foto.jpg");
        // Nama sah tidak diubah walau ekstensinya beda keluarga.
        cek("nama sah tetap",
                NamaBerkas.tentukan("https://x.com/arsip.zip", null,
                        "application/zip", "unduhan"),
                "arsip.zip");

        System.out.println("UjiUnduhan: " + lulus + " lulus, " + gagal + " gagal");
        if (gagal > 0) {
            System.exit(1);
        }
    }
}

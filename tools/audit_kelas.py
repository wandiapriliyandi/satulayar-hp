#!/usr/bin/env python3
"""Audit kelas hilang SatuLayar HP (diadaptasi dari audit UnduhKu): bandingkan semua tipe yang dirujuk dex APK
terhadap kelas yang benar-benar terdefinisi di APK + framework Android
(android.jar). Kelas dirujuk-tapi-tidak-ada yang bukan framework = calon
NoClassDefFoundError berikutnya (commons-io v1.1.2, sintetis media3 v1.1.4).

Pakai: audit_kelas.py <apk> [android.jar]
Keluar 1 bila ada kelas hilang di luar ALLOWLIST.
"""
import struct
import sys
import zipfile

# Satu-satunya yang diizinkan hilang, dengan alasan terbukti:
# - org/tukaani/xz/*: dependensi opsional commons-compress (7z/xz);
#   tidak ada juga di APK contoh resmi YoutubeDL-Android 0.18.1 dan
#   jalur unduh/pratinjau tidak memakai 7z/xz (zip saja).
# - DOMImplementationRegistry: opsional Jackson DOMSerializer; juga
#   tidak ada di APK contoh resmi, jalur itu tidak dipakai.
ALLOW_PREFIX = ()
ALLOW_EXACT = set()
# Paket runtime Android/JVM yang tidak selalu ada di android.jar stub.
FRAMEWORK_PREFIX = (
    "Ljava/", "Ljavax/", "Ldalvik/", "Lsun/", "Ljdk/", "Lorg/json/",
    "Lorg/xml/", "Lorg/apache/http", "Landroid/", "Lcom/android/",
    "Llibcore/",
)


def parse_dex(data):
    def u32(o):
        return struct.unpack_from("<I", data, o)[0]

    s_size, s_off = u32(0x38), u32(0x3C)
    t_size, t_off = u32(0x40), u32(0x44)
    c_size, c_off = u32(0x60), u32(0x64)

    def read_str(off):
        p = off
        while data[p] & 0x80:
            p += 1
        p += 1
        end = data.index(b"\x00", p)
        return data[p:end].decode("utf-8", "replace")

    strings = [read_str(u32(s_off + 4 * i)) for i in range(s_size)]
    types = [strings[u32(t_off + 4 * i)] for i in range(t_size)]
    defined = {types[u32(c_off + 32 * i)] for i in range(c_size)}
    return set(types), defined


def main():
    apk = sys.argv[1]
    android_jar = sys.argv[2] if len(sys.argv) > 2 else \
        "/home/hatch/android-sdk/platforms/android-34/android.jar"
    z = zipfile.ZipFile(apk)
    refs, defined = set(), set()
    for n in z.namelist():
        if n.endswith(".dex"):
            r, d = parse_dex(z.read(n))
            refs |= r
            defined |= d
    framework = set()
    aj = zipfile.ZipFile(android_jar)
    for n in aj.namelist():
        if n.endswith(".class"):
            framework.add("L" + n[:-6] + ";")

    def norm(t):
        while t.startswith("["):
            t = t[1:]
        return t

    missing = sorted(
        {norm(t) for t in refs if norm(t).startswith("L")}
        - defined - framework
    )
    missing = [m for m in missing if not m.startswith(FRAMEWORK_PREFIX)]
    allowed = [m for m in missing
               if m.startswith(ALLOW_PREFIX) or m in ALLOW_EXACT]
    bad = [m for m in missing if m not in allowed]
    print(f"audit {apk}: dirujuk={len(refs)} terdefinisi={len(defined)} "
          f"hilang-bukan-framework={len(missing)} "
          f"diizinkan={len(allowed)} terlarang={len(bad)}")
    for m in allowed:
        print("  diizinkan:", m)
    for m in bad:
        print("  HILANG:", m)
    # Kelas inti aplikasi + API profil terpisah wajib ada di dex.
    wajib = [
        "Lid/satulayar/hp/MainActivity;",
        "Lid/satulayar/hp/BerkasProvider;",
        "Lid/satulayar/hp/Layanan;",
        "Landroidx/webkit/ProfileStore;",
        "Landroidx/webkit/Profile;",
        "Landroidx/webkit/WebViewCompat;",
        "Landroidx/core/util/Pair;",
        "Landroidx/core/util/ObjectsCompat;",
        "Lid/satulayar/hp/VpnManager;",
        "Lcom/wireguard/android/backend/GoBackend;",
        "Lcom/wireguard/android/backend/GoBackend$VpnService;",
        "Lcom/wireguard/config/Config;",
    ]
    for w in wajib:
        assert w in defined, "kelas wajib HILANG dari dex: " + w
    print("  kelas wajib (aplikasi + profil terpisah) ada di dex")
    if bad:
        print("AUDIT GAGAL")
        return 1
    print("AUDIT LULUS")
    return 0


if __name__ == "__main__":
    sys.exit(main())

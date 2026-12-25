# SatuLayar HP

Hub layanan Android (APK native Java, tanpa browser bebas): menu sidebar
berisi layanan berkelompok per kategori yang bisa dibuka-tutup dan dicari,
tiap layanan punya profil WebView terpisah (cookie/login sendiri), pilihan
"Tetap aktif di latar" per layanan di dashboard layanan pada halaman
Pengaturan (default mati agar RAM ringan; beranda bersih dari dashboard),
VPN WireGuard khusus aplikasi ini saja (impor file .conf milik pengguna)
di halaman Pengaturan, dan pembaruan aplikasi dari Pengaturan.

- Paket: `id.satulayar.hp`, minSdk 24 (Android 7.0), targetSdk 34.
- Pembaruan: aplikasi memeriksa `update.json` di repo ini, lalu mengunduh
  APK dari GitHub Releases dan membuka pemasang Android.
- Compile di GitHub Actions (`.github/workflows/build.yml` +
  `ci/build-unsigned.sh`, tanpa Gradle): hasil APK belum ditandatangani
  ditaruh di branch `ci-build`, lalu ditandatangani di luar CI dengan
  keystore rilis yang sama (keystore tidak masuk repo publik ini) supaya
  update menimpa aplikasi terpasang. `bash build.sh` adalah jalur lokal
  lama dengan pipeline yang sama; lihat `STATUS.md`.
- Library tunnel WireGuard di `deps/` adalah karya proyek WireGuard
  (Apache-2.0). Tidak ada kredensial, config VPN, atau kunci tanda tangan
  di repo ini.

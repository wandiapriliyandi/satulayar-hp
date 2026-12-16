# SatuLayar HP

Hub layanan Android (APK native Java, tanpa browser bebas): menu sidebar
berisi layanan berkelompok per kategori yang bisa dibuka-tutup dan dicari,
tiap layanan punya profil WebView terpisah (cookie/login sendiri), pilihan
"Tetap aktif di latar" per layanan di dashboard (default mati agar RAM
ringan), VPN WireGuard khusus aplikasi ini saja (impor file .conf milik
pengguna) di halaman Pengaturan, dan pembaruan aplikasi dari Pengaturan.

- Paket: `id.satulayar.hp`, minSdk 24 (Android 7.0), targetSdk 34.
- Pembaruan: aplikasi memeriksa `update.json` di repo ini, lalu mengunduh
  APK dari GitHub Releases dan membuka pemasang Android.
- Build manual tanpa Gradle: `bash build.sh` (butuh JDK 17, Android SDK
  build-tools 34, d8 build-tools 35, dan dependensi lokal AndroidX WebKit;
  lihat `STATUS.md` untuk detail pipeline dan batasannya).
- Library tunnel WireGuard di `deps/` adalah karya proyek WireGuard
  (Apache-2.0). Tidak ada kredensial, config VPN, atau kunci tanda tangan
  di repo ini.

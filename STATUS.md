# SatuLayar HP — STATUS Fase 1 (+VPN +kategori +sidebar): APK v1.7.4 JADI + REPO GITHUB

- Dibuat: 16 Des 2026 malam WIB, atas perintah Wandi via WhatsApp:
  "Buatkan SatuLayar versi HP (APK)". Tambahan malam yang sama: VPN khusus
  jalan di aplikasi SatuLayar saja, Wandi tidak punya akun/server VPN dan
  meminta dicarikan yang gratis → jalur Proton VPN Free + impor config
  WireGuard (lihat seksi VPN). Tambahan 21.10 WIB: "sy butuh kategori.
  jd gampang pencarian" → kategori + pencarian di v1.2.0; 21.11 WIB
  "n kategori bisa d buka tutup" → kategori buka-tutup v1.3.0; koreksi
  desain 21.11 WIB "knp pke halaman kartu? knp ga pke menu sidebar" →
  navigasi sidebar seperti desktop di v1.4.0, halaman kartu dihapus.
  Ketetapan RAM 21.12 WIB "agar ringan ram, halaman yg sedang tidak
  d buka ya d nonaktifkan kan?" → v1.4.1: hanya satu WebView aktif;
  21.13 WIB "klo gitu ad pilihan d aktifkan atau tidak. d halaman
  dashboard" → v1.5.0: pilihan tetap aktif per layanan di dashboard.
  21.35 WIB Wandi mengirim screenshot v1.5.0 berjalan di HP-nya dan
  memerintahkan "hapus ini" untuk blok sambutan → v1.5.1: blok sambutan
  (logo SL, judul, tagline, paragraf, tombol Buka menu layanan) dihapus,
  dashboard langsung tampil paling atas, entri sidebar "Dashboard"
  diganti "Dashboard". Screenshot itu bukti pertama aplikasi terpasang
  dan berjalan di HP Wandi. 21.36 WIB "pindahin ke menu setting. untuk
  vpn" → v1.5.2: semua kontrol VPN pindah ke halaman Pengaturan (entri
  ⚙ Pengaturan di sidebar); dashboard dan sidebar bersih dari kartu/
  status VPN. Jalur Cloudflare WARP gratis tanpa daftar sudah
  disampaikan ke Wandi tetapi BELUM disetujui, jadi tidak ditanam.
  21.36 WIB "tambahkan update apk jg d setting" + "ke git" → v1.6.0:
  pembaruan aplikasi di Pengaturan bersumber GitHub (repo di bawah).
  21.40 WIB "harusnya sort by name" (screenshot dashboard) → v1.6.1:
  daftar layanan urut nama A-Z alami di dashboard dan di dalam tiap
  kategori sidebar; urutan kategori tidak berubah.
  22.22 WIB "ad mslah. login google. jd tiap page harus login" → v1.7.0:
  profil login bersama per kelompok akun (a91/a92/a93), cukup login
  sekali per kelompok; default tetap profil sendiri (migrasi aman).
  17 Des 15.16 WIB "apk satu layar g bisa download ya? foto video gagal
  mengunduh" → v1.7.1: unduhan foto/video/berkas dikerjakan di dalam
  aplikasi (sebelumnya dilempar ke browser luar tanpa cookie profil dan
  URL blob: tidak bisa dibuka di sana — itu penyebab gagalnya).
- Konsep sama dengan desktop (~/workspace/sodium-rebrand/STATUS.md):
  **hub layanan dalam satu jendela, BUKAN browser bebas** (keputusan Wandi
  10 Des 2026: browsing bebas dibatalkan). Tidak ada address bar/tab bebas.
- Repo GitHub (sejak v1.6.0, atas perintah Wandi "ke git"):
  **https://github.com/wandiapriliyandi/satulayar-hp** (publik, supaya
  cek pembaruan tanpa login). Source di-push ke sana; keystore, config
  VPN, dan rahasia tidak ikut (.gitignore menutup *.apk di root,
  *.keystore, *.jks, *.conf).

## Hasil

- APK terbaru: `SatuLayarHP-v1.7.4.apk` di folder ini (menimpa v1.7.3)
  - Ukuran: **2.959.622 byte** (±2,8 MB — mesin WireGuard native
    arm64-v8a + armeabi-v7a; v1.0.0 tanpa VPN hanya 96.086 byte)
  - SHA256: `91beb5263efe60fd5fd803b98b201649e120c64386c0c65214fdd449dcf02a3f`
  - Paket: `id.satulayar.hp`, versionCode 16, versionName 1.7.4
  - Rilis GitHub: https://github.com/wandiapriliyandi/satulayar-hp/releases/tag/v1.7.4
  - APK publik: https://raw.githubusercontent.com/wandiapriliyandi/satulayar-hp/main/rilis/SatuLayarHP-v1.7.4.apk
    (blob SHA di repo identik dengan berkas lokal; unggah aset rilis via
    uploads.github.com ditolak 401 karena host itu tidak terdaftar di
    kredensial GitHub Muse, jadi APK ditaruh di folder rilis/ repo)
  - APK versi lama tetap ada di folder ini sebagai riwayat
  - minSdk 24 (Android 7.0), targetSdk 34
  - Tanda tangan: debug keystore yang sama dengan APK Wandi lain di VM ini
    (CN=Android Debug) — bisa dipasang sideload, bukan untuk Play Store.
- Ikon: tile kuning huruf SL hitam, senada ikon desktop
  (`tools/buat_ikon.py`, termasuk ikon adaptif).

## Fitur fase 1

- Navigasi utama menu sidebar seperti desktop (v1.4.0, menggantikan
  halaman kartu): drawer dari kiri lewat tombol ☰, bisa dibuka juga dari
  dalam layanan yang sedang tampil. Sidebar berisi pencarian, tombol
  Tambah layanan, daftar layanan berkelompok per kategori buka-tutup
  (baris layanan: avatar inisial, nama, host,
  menu ⋮ Buka/Ubah/Tutup/Hapus; ketuk lama = menu yang sama), pintasan
  Dashboard, dan status VPN. Area utama menampilkan layanan terpilih
  (WebView) atau dashboard (logo, tombol buka menu, status profil,
  kartu VPN) bila belum ada layanan dipilih.
- Tambah/edit/hapus layanan (nama + URL). URL tanpa skema otomatis
  `https://`, kecuali host lokal/privat (192.168.x.x, 10.x, 172.16–31.x,
  localhost, *.local) otomatis `http://` — untuk server lokal seperti SIM.
  Mengubah nama/URL tidak menghapus data login. Menghapus layanan ikut
  menghapus profil datanya (dinyatakan di dialog konfirmasi).
- Layanan bawaan awal (bisa dihapus/diubah): Muse, WhatsApp Web
  (mode desktop aktif), Gmail, YouTube, Instagram, TikTok.
- Layanan dibuka di area utama: bilah atas berisi ☰ sidebar, nama + host
  aktif, ⟳ muat ulang, menu ⋮ (Muat ulang, Buka di browser luar, Salin
  tautan, Aktif/matikan mode desktop, Ubah layanan, Tutup layanan,
  Dashboard). Tombol Back HP: tutup sidebar bila
  terbuka, lalu mundur riwayat halaman, lalu ke dashboard.
- **Pilihan "Tetap aktif di latar" per layanan** (v1.5.0), diatur di
  dashboard pada dashboard (saklar tiap layanan + ringkasan berapa
  layanan diatur tetap aktif dan berapa WebView sedang hidup, tanpa
  klaim angka RAM) dan juga di form tambah/ubah layanan. Default MATI
  (ringan): pindah layanan menghancurkan WebView sebelumnya. DINYALAKAN:
  WebView layanan itu tetap hidup tersembunyi saat ditinggal (cepat
  kembali, makan RAM), ditandai ● di sidebar/dashboard. Mematikan saklar
  langsung menonaktifkan panel latarnya. Pilihan tersimpan persisten per
  layanan; data lama aman (default mati). Jumlah yang dinyalakan tidak
  dibatasi aplikasi — batasnya RAM HP, Android bisa membunuh proses bila
  RAM penuh. Data login selalu tersimpan di profil terpisah dan URL
  terakhir disimpan, jadi layanan yang dinonaktifkan membuka lagi
  halaman terakhirnya dengan login tetap ada; menu "Kembali ke alamat
  awal" mengosongkan URL terakhir. Konsekuensi pilihan mati: muat ulang
  sebentar saat kembali, scroll/form belum tersimpan bisa hilang.
- Tautan http/https tetap di dalam layanan (termasuk pindah domain untuk
  login); skema lain (intent://, whatsapp://, tel:, mailto:) diteruskan ke
  aplikasi luar. Tautan target=_blank dibuka di WebView yang sama.
- Mode desktop per layanan (User-Agent desktop), bisa diubah dari dialog
  tambah/ubah maupun dari menu di dalam layanan; tersimpan.
- Unggah berkas dari halaman web (input file) didukung; permintaan
  kamera/mikrofon web diteruskan ke izin Android; halaman error jaringan
  menampilkan layar "Gagal memuat layanan" + Coba lagi; error sertifikat SSL
  ditolak (tidak dilanjutkan).
- Status profil ditampilkan jujur di dashboard: "Profil terpisah aktif" atau
  "tidak didukung" + versi WebView HP, sesuai pemeriksaan saat aplikasi jalan.

## Isolasi akun per layanan (inti konsep) — mekanisme & bukti

- Mekanisme: API multi-profil resmi AndroidX WebKit 1.9.0
  (`ProfileStore.getOrCreateProfile`, `WebViewCompat.setProfile`,
  fitur `WebViewFeature.MULTI_PROFILE`). Tiap layanan punya nama profil tetap
  `svc_<id layanan>`; profil dipasang ke WebView **segera sesudah WebView
  dibuat, sebelum URL dimuat**. Menurut dokumentasi resmi Android, tiap
  profil adalah sesi browsing tersendiri dengan cookie, web storage,
  geolocation, dan service worker sendiri.
- Cookie pihak ketiga diizinkan pada CookieManager **profil itu sendiri**
  (bukan global), dan di-flush saat halaman selesai / aplikasi dijeda.
- Hapus layanan memanggil `ProfileStore.deleteProfile` untuk profilnya.
- Syarat jalan: Android System WebView di HP harus mendukung MULTI_PROFILE
  (WebView modern; fitur ini ada sejak androidx.webkit 1.9.0-alpha01 untuk
  WebView yang mendukungnya). Aplikasi memeriksa dukungan ini saat berjalan
  dan menampilkannya di hub. **Bila WebView HP tidak mendukung, layanan tetap
  dibuka tetapi akun antar layanan bisa berbagi** — aplikasi menyatakan itu
  di layar, tidak mengklaim terpisah.
- Bukti di mesin ini: string `setProfile`, `getOrCreateProfile`,
  `deleteProfile`, `MULTI_PROFILE` ada di dex APK final; audit kelas lulus.
- **Belum terbukti di HP asli** (tidak ada HP/emulator terhubung ke VM).
  Bukti akhir: di HP Wandi hub menampilkan "Profil terpisah aktif", lalu
  login dua akun berbeda pada dua layanan sejenis (mis. tambah "Gmail 2")
  dan keduanya tetap login masing-masing sesudah keluar-masuk layanan.

## Kategori + pencarian (v1.2.0) + buka-tutup (v1.3.0)

- Tiap layanan punya kategori. Bawaan yang ditawarkan: AI, Chat, Email,
  Video, Sosial, Kerja, Lainnya. Di form tambah/ubah ada kolom kategori
  (bisa ketik kategori buatan sendiri) plus chip pilihan cepat berisi
  kategori bawaan dan kategori yang sudah dipakai.
- Sidebar: kolom pencarian "Cari layanan…" (mencari nama, host, dan
  kategori). Daftar dikelompokkan per kategori dengan kepala kelompok.
  (Chip filter kategori v1.2.0 dihapus pada rombakan sidebar v1.4.0 —
  pengelompokan + pencarian menggantikannya.)
- Layanan bawaan awal: Muse=AI, WhatsApp Web=Chat, Gmail=Email,
  YouTube=Video, Instagram/TikTok=Sosial.
- Migrasi aman dari v1.1.0: data lama belum punya field kategori; saat
  dimuat, layanan tetap utuh (id/nama/URL/mode desktop sama, profil login
  tidak berubah) dan kategorinya ditebak dari host/nama untuk layanan yang
  dikenal (Muse→AI, WhatsApp→Chat, Gmail→Email, YouTube→Video,
  Instagram/TikTok→Sosial), selain itu Lainnya. Sesudah penyimpanan
  berikutnya kategori tersimpan permanen dan bisa diubah bebas.
- Nama kategori yang hanya beda huruf besar/kecil dianggap satu kategori.
- Buka-tutup kategori (v1.3.0): ketuk kepala kelompok (▾/▸ + nama +
  jumlah layanan) untuk membuka/menutup daftarnya. Keadaan tutup tiap
  kategori tersimpan persisten (SharedPreferences `kategori_tertutup`),
  tidak reset saat aplikasi dibuka lagi. Ada tombol Buka semua /
  Tutup semua. Saat mencari atau filter kategori dipilih, kelompok yang
  berisi hasil dipaksa terbuka supaya hasil tidak tersembunyi, tanpa
  mengubah keadaan tutup yang tersimpan.

## VPN khusus SatuLayar (v1.1.0)

- Mesin: library tunnel resmi WireGuard `com.wireguard.android:tunnel`
  1.0.20260102 dari Maven Central (Apache-2.0), disimpan di `deps/`
  (SHA256 AAR `2b9c16db026496123e4db695d26d03d1958a201096c7c4c89b21077dc70f3119`).
  Native lib yang dikemas: arm64-v8a + armeabi-v7a (x86/x86_64 emulator
  tidak dikemas).
- Khusus aplikasi ini: config hasil impor dibangun ulang dengan
  `Interface.Builder.includeApplication(paket aplikasi ini)` sebelum
  dinyalakan. Terbukti dari bytecode GoBackend: daftar includedApplications
  diterjemahkan menjadi `VpnService.Builder.addAllowedApplication(...)`.
  Apa pun isi IncludedApplications pada file impor, yang masuk VPN hanya
  `id.satulayar.hp`; aplikasi lain di HP tidak ikut.
- Sumber config: file .conf milik Wandi sendiri. **Tidak ada kredensial/
  server VPN gratis acak yang ditanam di APK**, dan server VPN Gate tidak
  dipakai sebagai default (log koneksi + relawan tak dikenal).
  Jalur gratis yang disarankan di UI aplikasi: daftar Proton VPN Free,
  unduh config WireGuard server free, impor di SatuLayar.
- UI di halaman Pengaturan (v1.5.2; sebelumnya di dashboard): kartu
  "VPN khusus SatuLayar" berisi status jujur
  (belum ada config / mati / menyambung / aktif / gagal + alasan),
  server endpoint dari config, penjelasan singkat, tombol Nyalakan/Matikan
  VPN, Impor .conf (pemilih berkas), Tempel config, Hapus config.
  Izin VPN Android diminta lewat dialog sistem saat pertama menyalakan;
  penolakan izin ditampilkan sebagai status, bukan diam.
- Config tersimpan di penyimpanan internal aplikasi
  (`files/wireguard.conf`, hanya bisa dibaca aplikasi ini) karena berisi
  private key. Validasi saat impor memakai parser resmi WireGuard;
  config rusak / tanpa [Peer] / tanpa Endpoint ditolak dengan pesan.
- Manifest: service `GoBackend$VpnService` exported=false,
  permission BIND_VPN_SERVICE, intent-filter android.net.VpnService
  (terbukti di manifest APK final via aapt dump xmltree).
- Status "VPN aktif" berarti antarmuka tunnel naik menurut backend;
  handshake ke server tetap bergantung config/server/jaringan.
- **Koneksi nyata ke server Proton BELUM terverifikasi** — tidak ada akun
  Wandi dan tidak ada HP/emulator di VM. Bukti akhir di HP Wandi: impor
  config Proton, nyalakan, status aktif, lalu layanan di SatuLayar
  menunjukkan IP/lokasi server VPN sedangkan aplikasi lain tidak berubah.

## Cara build

Pipeline manual yang sudah terbukti di VM ini untuk APK Wandi lain
(Gradle tidak dipakai): aapt2 → javac (JDK 17) → d8 → zipalign → apksigner.

```bash
bash ~/workspace/satulayar-hp/build.sh
```

Dependensi: androidx.webkit 1.9.0 (+ annotation, Pair/ObjectsCompat dari
androidx.core, collection) dari `~/mbuild`, plus library tunnel WireGuard
di `deps/`. d8 memakai build-tools 35.0.0 di `~/tools/build-tools-35.0.0`
karena d8 34 crash (NPE) pada kelas enum library tunnel; aapt2/zipalign/
apksigner tetap 34. Sumber: `app/src/main/java/id/satulayar/hp/`
(MainActivity, ServiceActivity, Layanan, UrlUtil, Ui, VpnManager).

## Verifikasi yang sudah dilakukan

- `apksigner verify` lulus; `aapt dump badging`: paket id.satulayar.hp,
  versi 1.0.0, sdk 24/34, izin sesuai manifest.
- `zipalign -c` lulus.
- Audit kelas hilang (`tools/audit_kelas.py`, diadaptasi dari audit UnduhKu):
  v1.7.0 **LULUS** — dirujuk 591, terdefinisi 321, hilang bukan-framework 0
  (termasuk kelas wajib VpnManager/GoBackend/VpnService/Config).
  Pada v1.0.0 audit sempat menemukan 1 kelas hilang sungguhan
  (ObjectsCompat dirujuk Pair); diperbaiki lalu build ulang dan lulus.
- Uji logika config VPN di JVM (`tools/UjiVpnConfig.java`, kunci contoh
  buatan): **10/10 lulus** — parse .conf, endpoint terbaca, config asal yang
  menyebut aplikasi lain dipaksa menjadi hanya id.satulayar.hp, alamat/DNS
  dipertahankan, config rusak ditolak.
- Uji logika kategori di JVM (`tools/UjiKategori.java`): **50/50 lulus** —
  tebakan kategori migrasi, normalisasi, urutan/dedupe daftar kategori,
  pencarian + filter, logika buka/tutup termasuk paksa-buka saat mencari,
  pemilihan URL terakhir, default tetap aktif mati, dan urut nama alami
  dari daftar screenshot dashboard Wandi, dan pemetaan profil bersama
  a91/a92/a93 + hapus aman.
- Isi APK v1.7.0: classes.dex + libwg-go/libwg/libwg-quick untuk
  arm64-v8a dan armeabi-v7a; string addAllowedApplication,
  includeApplication, teks UI VPN, dan setProfile ada di dex.
- Uji logika URL di JVM (`tools/UjiUrl.java`): **21 lulus, 0 gagal**
  (normalisasi https/http lokal, penolakan skema lain, hostOf).
- Ikon dilihat visual: tile kuning SL hitam benar.
- TIDAK dilakukan: pasang & jalankan di HP/emulator (tidak ada perangkat
  terhubung ke VM). Semua perilaku runtime di atas adalah dari kode +
  dokumentasi API, bukan dari uji perangkat.



## Profil login bersama (v1.7.0)

- Masalah: profil terpisah per layanan membuat login Google diulang di
  tiap layanan walau akunnya sama (kelompok a91/a92/a93 Wandi).
- Form tambah/ubah layanan punya pilihan "Profil login": Sendiri
  (default, seperti semula), profil bersama yang sudah ada, Ikuti profil
  <layanan lain> (login yang sudah ada di layanan itu ikut dipakai), atau
  Buat profil bersama baru bernama (mis. a91).
- Layanan berprofil sama berbagi cookie/storage/sesi; profil berbeda
  terisolasi penuh. Label profil tampil di dashboard dan sidebar.
- Mengganti profil memberi peringatan sesi ikut berganti; panel lama
  dihancurkan dan URL terakhir dikosongkan.
- Menghapus layanan tidak menghapus profil yang masih dipakai layanan
  lain. Migrasi: data lama tetap profil sendiri, tidak tercampur.
- Cookie diaudit: CookieManager per profil (Profile.getCookieManager),
  cookie pihak ketiga diizinkan, DOM storage nyala, flush saat halaman
  selesai dimuat, saat pindah layanan, dan saat aplikasi di-pause;
  penanda "; wv" dibuang dari user-agent. Penyebab login berulang yang
  ditemukan murni profil terpisah per layanan.

## Pembaruan aplikasi + cara menerbitkan versi berikutnya (v1.6.0)

- Di halaman Pengaturan ada kartu "Pembaruan aplikasi": versi terpasang,
  tombol Cek pembaruan, dan bila ada versi lebih baru tampil nomor versi
  + catatan + tombol Unduh & pasang (unduh APK dari dalam aplikasi
  dengan persen, lalu buka pemasang Android; izin pasang dari sumber ini
  diminta lewat pengaturan Android bila belum diberikan). Sudah terbaru
  dan gagal cek/unduh ditampilkan sebagai pesan jujur.
- URL cek pembaruan (stabil, publik):
  https://raw.githubusercontent.com/wandiapriliyandi/satulayar-hp/main/update.json
  Isinya versionCode, versionName, apkUrl, catatan.
- Pola rilis berikutnya:
  1. Naikkan versionCode/versionName di build.sh + teks versi di aplikasi,
     build dengan keystore yang sama (wajib, supaya update menimpa).
  2. Perbarui update.json (versionCode, versionName, apkUrl ke
     rilis/SatuLayarHP-vX.Y.Z.apk, catatan singkat).
  3. Push source + update.json + APK baru ke folder rilis/ repo
     wandiapriliyandi/satulayar-hp (Git Data API pola yang sama).
  4. Buat GitHub Release tag vX.Y.Z dengan catatan + SHA256 APK.
  5. Verifikasi update.json publik dan blob SHA APK di repo identik lokal.

## Unduhan foto/video/berkas (v1.7.1)

- Penyebab gagal yang ditemukan (17 Des 2026): `DownloadListener` lama
  hanya melempar URL ke browser luar. Cookie sesi profil layanan tidak
  ikut (unduhan yang butuh login ditolak server) dan URL `blob:`/`data:`
  milik halaman tidak bisa dibuka aplikasi lain sama sekali — persis pola
  unduh foto/video WhatsApp Web/Gmail. STATUS lama pun mencatat batas ini.
- Sekarang unduhan dikerjakan aplikasi sendiri (`Unduhan.java`):
  http/https diunduh di proses aplikasi (ikut VPN khusus SatuLayar) dengan
  cookie profil layanan, user-agent yang sama, dan Referer halaman;
  pengalihan diikuti manual supaya cookie tiap host benar. `blob:` dibaca
  di dalam halaman (fetch per potongan 192 KB ke jembatan Java bertoken
  sekali pakai dari Java, jadi halaman tidak bisa menulis berkas sendiri).
  `data:` didekode langsung. Popup window.open blob/data juga ditangani.
- Tekan lama foto/video/tautan di layanan → menu "Unduh … ke folder
  Download" (+ buka di browser luar / salin tautan). Elemen `<video>`
  dicari lewat elementFromPoint bila hit-test WebView tidak mengenalnya.
- Hasil masuk folder Download HP: MediaStore Downloads (Android 10+,
  tanpa izin), folder publik Download (Android 7-9, izin tulis diminta
  saat pertama unduh). Nama berkas dari Content-Disposition (termasuk
  RFC 5987) > nama di URL > foto/video/dokumen + cap waktu, selalu
  berekstensi sesuai mime dan bebas path traversal (`NamaBerkas.java`,
  uji JVM `tools/UjiUnduhan.java` 13 lulus).
- Notifikasi progres + selesai (ketuk untuk membuka berkas) / gagal dengan
  sebabnya, plus toast. Server yang mengembalikan halaman HTML padahal
  yang diminta foto/video/dokumen dilaporkan gagal apa adanya (sesi login
  tidak diterima), bukan disimpan sebagai berkas rusak.
- Jalur unduh APK pembaruan dicek hidup 17 Des 2026: update.json dan APK
  v1.7.0 di raw.githubusercontent.com menjawab 200, content-type dan
  ukuran benar, tanpa pengalihan — servernya sehat. Diperkeras juga:
  cek pembaruan anti-cache CDN, unduh APK dua percobaan dengan lanjut
  Range, dan APK hasil unduhan diverifikasi (paket + versi lebih baru)
  sebelum pemasang dibuka.
- Bukti mesin: build v1.7.1 lulus, audit kelas lulus (0 hilang), tanda
  tangan sama persis dengan v1.7.0 (update menimpa, data tidak hilang),
  string unduhan + profil + VPN ada di dex.

## Unduhan blob dicabut halaman (v1.7.2)

- Laporan Wandi 17 Des 15.57 WIB (screenshot Muse a94, video): di atas
  "Media disimpan", di bawah toast SatuLayar "Gagal mengunduh: Failed to
  fetch" — atas bawah beda. "Media disimpan" adalah pesan halaman Muse
  sendiri, bukan bukti berkas tersimpan; toast SatuLayar tidak pernah
  memakai kalimat itu.
- Penyebab: halaman membuat blob, mengklik tautan unduh, menampilkan
  "Media disimpan", lalu langsung revokeObjectURL. Fetch blob sesudah
  dicabut selalu gagal, jadi berkas sebenarnya belum tersimpan. Dibuktikan
  simulasi Node: fetch sesudah revoke gagal, persis gejala di screenshot.
- Perbaikan: penjaga blob dipasang di tiap halaman layanan (termasuk
  iframe se-origin): objek Blob ditahan di registry halaman ±3 menit
  sesudah URL-nya dicabut, jadi tetap terbaca walau fetch URL-nya mati.
  Klik unduh blob/data tepercaya ditangkap penjaga dan diteruskan sekali
  ke jembatan (DownloadListener tidak ikut terpicu). Bila blob tetap tidak
  terbaca, cadangan membaca media sejenis yang sedang tampil di halaman;
  src http-nya diunduh Java dengan cookie profil.
- Satu aksi = satu unduhan: pemicu URL sama dalam 3 detik diabaikan, dan
  pesan gagal jalur kembar ditekan bila media yang sama baru berhasil
  disimpan. Pesan ke pengguna satu dan jujur.
- Bukti mesin: build v1.7.2 lulus, audit kelas 0 hilang, sintaks kedua
  skrip JS lolos node --check, simulasi penjaga di Node lulus (blob
  dicabut tetap terbaca isinya), tanda tangan sama dengan versi
  sebelumnya.
- Uji HP 17 Des 16.05 WIB: unduhan video Muse jalan sampai 100%
  (32,5 MB) — penjaga blob terbukti bekerja di HP asli — tetapi
  notifikasi tetap "Mengunduh … 100%" tidak berubah selesai.
- v1.7.3 memperbaiki notifikasi final: notifikasi progres ongoing
  dibatalkan dulu sebelum notifikasi "Selesai mengunduh <nama>" tampil
  (bar hilang, ongoing lepas, ketuk membuka berkas, bisa digeser hilang;
  gagal jadi "Gagal mengunduh <nama>" + sebab). Progres telat tidak bisa
  menimpa notifikasi final. Watchdog Java memfinalkan unduhan blob yang
  byte-nya sudah lengkap bila halaman tidak memanggil selesai. Berkas
  diverifikasi ada dan tidak kosong di folder Download sebelum pesan
  selesai tampil.

## Batasan jujur fase 1

- Layanan yang tetap aktif di latar pun tidak menerima notifikasi push
  seperti aplikasi asli (ini WebView): pesan baru terlihat saat layanan
  dibuka, tidak ada bunyi notifikasi HP dari layanan latar.
- Sidebar dibuka lewat tombol ☰ (belum ada geser tepi/swipe untuk membuka);
  menutupnya bisa ketuk area gelap, tombol ✕, memilih layanan, atau Back.
- Login Google di dalam WebView kadang ditolak Google
  ("browser tidak aman"/disallowed_useragent) — penanda `; wv` sudah dibuang
  dari User-Agent untuk menguranginya, tetapi Gmail/Google bisa tetap
  menolak di sebagian HP. Belum teruji di HP Wandi.
- WhatsApp Web di HP yang sama sulit ditautkan (perlu pindai QR dari HP
  utama); layanan ini berguna bila akun WA utama ada di HP lain.
- Unduhan dari halaman web dikerjakan di dalam aplikasi sejak v1.7.1
  (lihat seksi Unduhan). Batas jujur: berkas blob di atas ±2 GB ditolak;
  video yang hanya bisa diputar streaming (MSE/DRM, tanpa berkas utuh di
  halaman) tidak bisa diunduh sebagai berkas. Unggah berkas didukung.
- Tidak ada notifikasi layanan, tidak ada jalan latar belakang, tidak ada
  kunci PIN/biometrik seperti desktop, tidak ada impor/ekspor daftar layanan.
- `usesCleartextTraffic=true`: layanan http (termasuk server lokal) diizinkan
  karena layanan ditambahkan sendiri oleh pengguna.
- Tanda tangan debug: untuk sideload pribadi; pembaruan harus memakai
  keystore yang sama agar bisa menimpa versi lama.

## Utang fase berikutnya (hanya bila Wandi memerintahkan)

1. Uji HP Wandi: status profil, isolasi dua akun, login tiap layanan bawaan,
   dan VPN dengan config Proton VPN Free milik Wandi (impor, nyalakan,
   cek IP layanan berubah sedangkan aplikasi lain tidak).
2. ~~Unduhan di dalam aplikasi memakai cookie profil~~ — selesai v1.7.1.
3. Kunci aplikasi (PIN/biometrik) seperti desktop.
4. Notifikasi / layanan tetap hidup di latar belakang.
5. Impor/ekspor daftar layanan; urutan layanan bisa digeser.
6. Repo GitHub + rilis, bila Wandi meminta (fase 1 lokal saja).


## Dashboard pindah ke Pengaturan (v1.7.4, 25 Des 2026)

- Perintah Wandi via WhatsApp (screenshot dashboard layanan): "pinfahkan
  ini ke pengaturan". Kartu Dashboard layanan (ringkasan + saklar "Tetap
  aktif di latar" per layanan) sekarang di halaman Pengaturan, paling atas
  sebelum kartu VPN dan Pembaruan aplikasi. Beranda bersih dari dashboard:
  hanya kartu status profil terpisah + versi; subjudul "Pilih layanan dari
  menu"; entri sidebar dan menu atas "Dashboard" menjadi "Beranda".
- Fungsi saklar, data layanan, profil/login tersimpan, dan perilaku
  WebView tidak berubah (kode saklar yang sama, hanya wadahnya pindah).
- Compile di GitHub Actions (`.github/workflows/build.yml` +
  `ci/build-unsigned.sh`): run 51734986867 sukses dari commit b07f4756,
  hasil unsigned di branch `ci-build` (SHA256
  9aa9a5038b7710d99a73d9de811ee8d3b0ace7668b0bd76d4c82b8eb4875a0be).
  Ditandatangani di luar CI dengan keystore yang sama seperti v1.7.3
  (sertifikat SHA-256 identik 74058584…f71bd) karena keystore tidak boleh
  masuk repo publik; token GitHub tidak punya akses Actions secrets.
- Rilis: GitHub Release v1.7.4 + APK di `rilis/` + `update.json` 1.7.4;
  juga masuk katalog myApk (repo wandiapriliyandi/apk-wandi folder
  `satulayar/` + entri katalog + ikon). Uji tampilan di HP Wandi menunggu.

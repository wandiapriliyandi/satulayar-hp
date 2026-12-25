package id.satulayar.hp;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * SatuLayar HP: navigasi utama menu sidebar (drawer kiri) seperti desktop.
 * Sidebar berisi pencarian + layanan berkelompok per kategori buka-tutup.
 * Area utama menampilkan layanan terpilih (WebView) atau beranda bersih.
 * Dashboard layanan (pilihan tetap aktif per layanan) ada di Pengaturan.
 * Default hanya satu WebView aktif supaya RAM ringan: pindah layanan
 * menghancurkan WebView sebelumnya. Layanan yang pilihan "Tetap aktif
 * di latar"-nya dinyalakan pengguna di Pengaturan tetap hidup saat
 * ditinggal. Data login selalu tersimpan di profil terpisah dan URL
 * terakhir disimpan, jadi layanan yang dinonaktifkan pun membuka lagi
 * halaman terakhirnya dengan login tetap ada.
 */
public class MainActivity extends Activity {

    private static final int REQ_TULIS_UNDUHAN = 43;
    private static final int REQ_IMPOR_CONF = 52;
    private static final int REQ_FILE = 41;
    private static final int REQ_MEDIA = 42;
    private static final String UA_DESKTOP =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    /** Panel layanan yang WebView-nya sedang hidup (aktif atau tetap aktif di latar). */
    private static final class Panel {
        Layanan layanan;
        WebView webView;
        CookieManager cookieManager;
        Unduhan.Jembatan jembatanUnduh;
        float sentuhX;
        float sentuhY;
        FrameLayout wadah;
        LinearLayout errorView;
        TextView errorPesan;
    }

    private List<Layanan> layanan;
    private String kataCari = "";
    private final Set<String> kategoriTertutup = new HashSet<>();
    private Panel panelAktif = null;
    private final Map<String, Panel> panelHidup = new HashMap<>();

    private FrameLayout root;
    private LinearLayout sidebar;
    private View scrim;
    private boolean sidebarTerbuka = false;
    private int lebarSidebar;

    private TextView judulAtas;
    private TextView subJudulAtas;
    private TextView tombolMuatUlang;
    private ProgressBar progres;
    private FrameLayout konten;
    private ScrollView layarDashboard;
    private ScrollView layarPengaturan;
    private LinearLayout kartuVpn;
    private TextView statusPembaruan;
    private TextView tombolPasangPembaruan;
    private String urlApkPembaruan;
    private String namaVersiPembaruan;
    private LinearLayout dashboard;
    private TextView ringkasanDashboard;
    private LinearLayout daftarSidebar;

    private Runnable unduhanMenungguIzin;
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest izinWebTertunda;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        layanan = Layanan.load(this);
        kategoriTertutup.addAll(getSharedPreferences("satulayar", MODE_PRIVATE)
                .getStringSet("kategori_tertutup", new HashSet<>()));
        setContentView(bangunLayar());
        gambarSidebar();
        gambarKartuVpn();
        gambarDashboard();
    }

    @Override
    protected void onResume() {
        super.onResume();
        layanan = Layanan.load(this);
        // Samakan objek layanan pada panel hidup dengan data terbaru.
        for (Panel panel : panelHidup.values()) {
            for (Layanan l : layanan) {
                if (l.id.equals(panel.layanan.id)) {
                    panel.layanan = l;
                }
            }
        }
        gambarSidebar();
        VpnManager.setPendengar(() -> runOnUiThread(this::gambarKartuVpn));
        gambarKartuVpn();
        gambarDashboard();
        if (panelAktif != null) {
            panelAktif.webView.onResume();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (Panel panel : panelHidup.values()) {
            simpanUrlTerakhir(panel);
            if (panel.cookieManager != null) {
                panel.cookieManager.flush();
            }
        }
    }

    @Override
    protected void onDestroy() {
        VpnManager.setPendengar(null);
        for (Panel panel : new ArrayList<>(panelHidup.values())) {
            hancurkanPanel(panel);
        }
        panelHidup.clear();
        panelAktif = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (sidebarTerbuka) {
            tutupSidebar();
        } else if (panelAktif != null && panelAktif.webView.canGoBack()) {
            panelAktif.webView.goBack();
        } else if (panelAktif != null) {
            tampilDashboard();
        } else if (layarPengaturan.getVisibility() == View.VISIBLE) {
            tampilDashboard();
        } else {
            super.onBackPressed();
        }
    }

    static boolean profilTerpisahDidukung() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        } catch (Throwable t) {
            return false;
        }
    }

    // ---- Kerangka layar: area utama + scrim + sidebar ----

    private View bangunLayar() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout utama = new LinearLayout(this);
        utama.setOrientation(LinearLayout.VERTICAL);
        root.addView(utama, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        utama.addView(bilahAtas());

        progres = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progres.setMax(100);
        progres.getProgressDrawable().setTint(Ui.YELLOW);
        progres.setVisibility(View.GONE);
        utama.addView(progres, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));

        konten = new FrameLayout(this);
        utama.addView(konten, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        layarDashboard = bangunDashboard();
        konten.addView(layarDashboard, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        layarPengaturan = bangunPengaturan();
        layarPengaturan.setVisibility(View.GONE);
        konten.addView(layarPengaturan, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        scrim = new View(this);
        scrim.setBackgroundColor(Color.parseColor("#B3000000"));
        scrim.setVisibility(View.GONE);
        scrim.setOnClickListener(v -> tutupSidebar());
        root.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        int lebarLayar = getResources().getDisplayMetrics().widthPixels;
        lebarSidebar = Math.min(Ui.dp(this, 320), (int) (lebarLayar * 0.86f));
        sidebar = bangunSidebar();
        sidebar.setElevation(Ui.dp(this, 16));
        sidebar.setTranslationX(-lebarSidebar);
        FrameLayout.LayoutParams sidebarLp = new FrameLayout.LayoutParams(
                lebarSidebar, FrameLayout.LayoutParams.MATCH_PARENT);
        sidebarLp.gravity = Gravity.START;
        root.addView(sidebar, sidebarLp);

        return root;
    }

    private View bilahAtas() {
        LinearLayout bilah = new LinearLayout(this);
        bilah.setOrientation(LinearLayout.HORIZONTAL);
        bilah.setGravity(Gravity.CENTER_VERTICAL);
        bilah.setBackgroundColor(Color.parseColor("#0E141C"));
        bilah.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));

        TextView hamburger = tombolBilah("☰");
        hamburger.setContentDescription("Buka menu sidebar layanan");
        hamburger.setOnClickListener(v -> {
            if (sidebarTerbuka) {
                tutupSidebar();
            } else {
                bukaSidebar();
            }
        });
        bilah.addView(hamburger);

        LinearLayout judul = new LinearLayout(this);
        judul.setOrientation(LinearLayout.VERTICAL);
        judulAtas = Ui.text(this, "SatuLayar", 16, Ui.TEXT, true);
        judulAtas.setSingleLine(true);
        judulAtas.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subJudulAtas = Ui.text(this, "Pilih layanan dari menu", 11, Ui.MUTED, false);
        subJudulAtas.setSingleLine(true);
        subJudulAtas.setEllipsize(android.text.TextUtils.TruncateAt.END);
        judul.addView(judulAtas);
        judul.addView(subJudulAtas);
        bilah.addView(judul, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        tombolMuatUlang = tombolBilah("⟳");
        tombolMuatUlang.setContentDescription("Muat ulang layanan");
        tombolMuatUlang.setVisibility(View.GONE);
        tombolMuatUlang.setOnClickListener(v -> {
            if (panelAktif != null) {
                panelAktif.webView.reload();
            }
        });
        bilah.addView(tombolMuatUlang);

        TextView menu = tombolBilah("⋮");
        menu.setContentDescription("Menu");
        menu.setOnClickListener(v -> menuAtas());
        bilah.addView(menu);
        return bilah;
    }

    private TextView tombolBilah(String simbol) {
        TextView t = Ui.text(this, simbol, 20, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        return t;
    }

    private void bukaSidebar() {
        sidebarTerbuka = true;
        gambarSidebar();
        scrim.setVisibility(View.VISIBLE);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(180).start();
        sidebar.animate().translationX(0).setDuration(180).start();
    }

    private void tutupSidebar() {
        sidebarTerbuka = false;
        sidebar.animate().translationX(-lebarSidebar).setDuration(180).start();
        scrim.animate().alpha(0f).setDuration(180)
                .withEndAction(() -> scrim.setVisibility(View.GONE)).start();
    }

    // ---- Beranda (area utama sebelum layanan dipilih, tanpa dashboard) ----

    private ScrollView bangunDashboard() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout isi = new LinearLayout(this);
        isi.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        isi.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 24));
        scroll.addView(isi);

        View status = kartuStatus();
        isi.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView kaki = Ui.text(this, "SatuLayar HP v" + namaVersiTerpasang(), 12, Ui.MUTED, false);
        kaki.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams kakiLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kakiLp.topMargin = Ui.dp(this, 20);
        isi.addView(kaki, kakiLp);
        return scroll;
    }

    private ScrollView bangunPengaturan() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout isi = new LinearLayout(this);
        isi.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        isi.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 24));
        scroll.addView(isi);

        isi.addView(Ui.text(this, "Pengaturan", 20, Ui.TEXT, true));

        dashboard = new LinearLayout(this);
        dashboard.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams dashboardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dashboardLp.topMargin = Ui.dp(this, 12);
        isi.addView(dashboard, dashboardLp);

        kartuVpn = new LinearLayout(this);
        kartuVpn.setOrientation(LinearLayout.VERTICAL);
        isi.addView(kartuVpn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        isi.addView(kartuPembaruan());
        return scroll;
    }

    private void tampilPengaturan() {
        tinggalkanPanelAktif();
        layarDashboard.setVisibility(View.GONE);
        layarPengaturan.setVisibility(View.VISIBLE);
        judulAtas.setText("Pengaturan");
        subJudulAtas.setText("Dashboard layanan, VPN, pembaruan");
        tombolMuatUlang.setVisibility(View.GONE);
        progres.setVisibility(View.GONE);
        gambarDashboard();
        gambarKartuVpn();
        tutupSidebar();
    }

    private View kartuStatus() {
        boolean didukung = profilTerpisahDidukung();
        LinearLayout kartu = new LinearLayout(this);
        kartu.setOrientation(LinearLayout.VERTICAL);
        kartu.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        kartu.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 14, this));

        String versiWebView = "";
        try {
            PackageInfo pi = WebViewCompat.getCurrentWebViewPackage(this);
            if (pi != null && pi.versionName != null) {
                versiWebView = " (WebView " + pi.versionName + ")";
            }
        } catch (Throwable ignored) {
        }

        if (didukung) {
            kartu.addView(Ui.text(this, "●  Profil terpisah aktif", 14, Ui.GREEN, true));
            kartu.addView(Ui.text(this,
                    "Tiap layanan punya cookie & data login sendiri" + versiWebView + ".",
                    12, Ui.MUTED, false));
        } else {
            kartu.addView(Ui.text(this, "●  Profil terpisah tidak didukung", 14, Ui.ORANGE, true));
            kartu.addView(Ui.text(this,
                    "WebView HP ini belum mendukung profil terpisah" + versiWebView
                            + ", jadi akun antar layanan bisa berbagi. "
                            + "Perbarui Android System WebView di Play Store.",
                    12, Ui.MUTED, false));
        }
        return kartu;
    }

    // ---- Sidebar ----

    private LinearLayout bangunSidebar() {
        LinearLayout sisi = new LinearLayout(this);
        sisi.setOrientation(LinearLayout.VERTICAL);
        sisi.setBackgroundColor(Color.parseColor("#0E141C"));
        sisi.setPadding(Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 12));

        LinearLayout kepala = new LinearLayout(this);
        kepala.setOrientation(LinearLayout.HORIZONTAL);
        kepala.setGravity(Gravity.CENTER_VERTICAL);
        TextView tile = Ui.text(this, "SL", 16, Color.parseColor("#101418"), true);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(Ui.rounded(Ui.YELLOW, 0, 11, this));
        kepala.addView(tile, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        TextView judul = Ui.text(this, "  SatuLayar", 19, Ui.TEXT, true);
        kepala.addView(judul, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView tutup = tombolBilah("✕");
        tutup.setContentDescription("Tutup menu sidebar");
        tutup.setOnClickListener(v -> tutupSidebar());
        kepala.addView(tutup);
        sisi.addView(kepala);

        EditText cari = new EditText(this);
        cari.setHint("Cari layanan…");
        cari.setSingleLine(true);
        cari.setInputType(InputType.TYPE_CLASS_TEXT);
        cari.setTextColor(Ui.TEXT);
        cari.setHintTextColor(Ui.MUTED);
        cari.setTextSize(14);
        cari.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        cari.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 999, this));
        LinearLayout.LayoutParams cariLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cariLp.topMargin = Ui.dp(this, 14);
        cari.setLayoutParams(cariLp);
        cari.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                kataCari = e.toString();
                gambarSidebar();
            }
        });
        sisi.addView(cari);

        TextView tambah = Ui.text(this, "+  Tambah layanan", 14,
                Color.parseColor("#101418"), true);
        tambah.setGravity(Gravity.CENTER);
        tambah.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        tambah.setBackground(Ui.rounded(Ui.YELLOW, 0, 999, this));
        LinearLayout.LayoutParams tambahLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tambahLp.topMargin = Ui.dp(this, 10);
        tambah.setLayoutParams(tambahLp);
        tambah.setOnClickListener(v -> dialogLayanan(null));
        sisi.addView(tambah);

        ScrollView gulir = new ScrollView(this);
        daftarSidebar = new LinearLayout(this);
        daftarSidebar.setOrientation(LinearLayout.VERTICAL);
        daftarSidebar.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        gulir.addView(daftarSidebar);
        sisi.addView(gulir, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView dashboardItem = Ui.text(this, "⌂   Beranda", 14, Ui.TEXT, true);
        dashboardItem.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 6));
        dashboardItem.setOnClickListener(v -> {
            tampilDashboard();
            tutupSidebar();
        });
        sisi.addView(dashboardItem);

        TextView pengaturanItem = Ui.text(this, "⚙   Pengaturan", 14, Ui.TEXT, true);
        pengaturanItem.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 12));
        pengaturanItem.setOnClickListener(v -> tampilPengaturan());
        sisi.addView(pengaturanItem);
        return sisi;
    }


    private void simpanKategoriTertutup() {
        getSharedPreferences("satulayar", MODE_PRIVATE)
                .edit().putStringSet("kategori_tertutup", new HashSet<>(kategoriTertutup))
                .apply();
    }

    private void gambarSidebar() {
        if (daftarSidebar == null) {
            return;
        }
        daftarSidebar.removeAllViews();

        List<Layanan> tampil = new ArrayList<>();
        for (Layanan l : layanan) {
            if (l.cocok(kataCari, null)) {
                tampil.add(l);
            }
        }
        if (layanan.isEmpty()) {
            TextView kosong = Ui.text(this,
                    "Belum ada layanan.\nKetuk + Tambah layanan di atas.",
                    13, Ui.MUTED, false);
            kosong.setGravity(Gravity.CENTER);
            kosong.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 28));
            daftarSidebar.addView(kosong);
            return;
        }
        if (tampil.isEmpty()) {
            TextView kosong = Ui.text(this,
                    "Tidak ada layanan yang cocok.\nCoba kata lain.",
                    13, Ui.MUTED, false);
            kosong.setGravity(Gravity.CENTER);
            kosong.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 28));
            daftarSidebar.addView(kosong);
            return;
        }

        boolean mencari = !kataCari.trim().isEmpty();
        if (!mencari && Layanan.daftarKategori(tampil).size() > 1) {
            daftarSidebar.addView(barisBukaTutupSemua());
        }

        for (final String kategori : Layanan.daftarKategori(tampil)) {
            List<Layanan> grup = new ArrayList<>();
            for (Layanan l : tampil) {
                if (Layanan.normalisasiKategori(l.kategori).equalsIgnoreCase(kategori)) {
                    grup.add(l);
                }
            }
            boolean terbuka = Layanan.kategoriTerbuka(kategoriTertutup, kategori, mencari);

            LinearLayout kepalaGrup = new LinearLayout(this);
            kepalaGrup.setOrientation(LinearLayout.HORIZONTAL);
            kepalaGrup.setGravity(Gravity.CENTER_VERTICAL);
            kepalaGrup.setPadding(Ui.dp(this, 4), Ui.dp(this, 11), Ui.dp(this, 4), Ui.dp(this, 7));
            kepalaGrup.setContentDescription((terbuka ? "Tutup kategori " : "Buka kategori ")
                    + kategori);
            kepalaGrup.addView(Ui.text(this, terbuka ? "▾" : "▸", 14, Ui.YELLOW, true));
            TextView judulGrup = Ui.text(this, "  " + kategori.toUpperCase(Locale.ROOT),
                    12, Ui.YELLOW, true);
            kepalaGrup.addView(judulGrup, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            kepalaGrup.addView(Ui.text(this, String.valueOf(grup.size()), 12, Ui.MUTED, false));
            kepalaGrup.setOnClickListener(v -> {
                String kunci = kategori.toLowerCase(Locale.ROOT);
                if (kategoriTertutup.contains(kunci)) {
                    kategoriTertutup.remove(kunci);
                } else {
                    kategoriTertutup.add(kunci);
                }
                simpanKategoriTertutup();
                gambarSidebar();
            });
            daftarSidebar.addView(kepalaGrup);

            if (!terbuka) {
                continue;
            }
            for (Layanan l : Layanan.urutNama(grup)) {
                daftarSidebar.addView(barisLayanan(l));
            }
        }
    }

    private View barisBukaTutupSemua() {
        LinearLayout baris = new LinearLayout(this);
        baris.setOrientation(LinearLayout.HORIZONTAL);
        baris.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView buka = Ui.text(this, "Buka semua", 12, Ui.MUTED, true);
        buka.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 2));
        buka.setOnClickListener(v -> {
            kategoriTertutup.clear();
            simpanKategoriTertutup();
            gambarSidebar();
        });
        TextView tutup = Ui.text(this, "Tutup semua", 12, Ui.MUTED, true);
        tutup.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 2));
        tutup.setOnClickListener(v -> {
            for (String k : Layanan.daftarKategori(layanan)) {
                kategoriTertutup.add(k.toLowerCase(Locale.ROOT));
            }
            simpanKategoriTertutup();
            gambarSidebar();
        });
        baris.addView(buka);
        baris.addView(tutup);
        return baris;
    }

    private View barisLayanan(final Layanan l) {
        boolean aktif = panelAktif != null && panelAktif.layanan.id.equals(l.id);

        LinearLayout baris = new LinearLayout(this);
        baris.setOrientation(LinearLayout.HORIZONTAL);
        baris.setGravity(Gravity.CENTER_VERTICAL);
        baris.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 2), Ui.dp(this, 8));
        if (aktif) {
            baris.setBackground(Ui.rounded(Color.parseColor("#1B2635"), Ui.CARD_STROKE, 12, this));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 2);
        baris.setLayoutParams(lp);

        baris.addView(Ui.avatar(this, l.nama, 36),
                new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

        LinearLayout teks = new LinearLayout(this);
        teks.setOrientation(LinearLayout.VERTICAL);
        teks.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView nama = Ui.text(this,
                (panelHidup.containsKey(l.id) ? "● " : "") + l.nama, 14,
                aktif ? Ui.YELLOW : Ui.TEXT, true);
        nama.setSingleLine(true);
        nama.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView host = Ui.text(this, UrlUtil.hostOf(l.url)
                + (l.pakaiProfilSendiri() ? "" : " • profil " + l.labelProfil()),
                11, Ui.MUTED, false);
        host.setSingleLine(true);
        host.setEllipsize(android.text.TextUtils.TruncateAt.END);
        teks.addView(nama);
        teks.addView(host);
        baris.addView(teks, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView menu = Ui.text(this, "⋮", 18, Ui.MUTED, true);
        menu.setGravity(Gravity.CENTER);
        menu.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        menu.setContentDescription("Menu " + l.nama);
        menu.setOnClickListener(v -> menuLayanan(l));
        baris.addView(menu);

        baris.setOnClickListener(v -> bukaLayanan(l));
        baris.setOnLongClickListener(v -> {
            menuLayanan(l);
            return true;
        });
        return baris;
    }

    // ---- Membuka / menutup layanan di area utama ----

    private void bukaLayanan(Layanan l) {
        if (panelAktif != null && panelAktif.layanan.id.equals(l.id)) {
            tutupSidebar();
            return;
        }
        tinggalkanPanelAktif();
        Panel panel = panelHidup.get(l.id);
        boolean baru = panel == null;
        if (baru) {
            panel = buatPanel(l);
            panelHidup.put(l.id, panel);
            konten.addView(panel.wadah, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        } else {
            panel.layanan = l;
        }
        panelAktif = panel;
        layarDashboard.setVisibility(View.GONE);
        layarPengaturan.setVisibility(View.GONE);
        for (Panel p : panelHidup.values()) {
            p.wadah.setVisibility(p == panel ? View.VISIBLE : View.GONE);
        }
        judulAtas.setText(l.nama);
        String urlBuka = baru ? l.urlUntukDibuka() : panel.webView.getUrl();
        subJudulAtas.setText(UrlUtil.hostOf(urlBuka != null ? urlBuka : l.url));
        tombolMuatUlang.setVisibility(View.VISIBLE);
        if (baru) {
            panel.webView.loadUrl(l.urlUntukDibuka());
        }
        tutupSidebar();
        gambarSidebar();
    }

    private void tampilDashboard() {
        tinggalkanPanelAktif();
        layarPengaturan.setVisibility(View.GONE);
        layarDashboard.setVisibility(View.VISIBLE);
        judulAtas.setText("SatuLayar");
        subJudulAtas.setText("Pilih layanan dari menu");
        tombolMuatUlang.setVisibility(View.GONE);
        progres.setVisibility(View.GONE);
        gambarSidebar();
        gambarKartuVpn();
        gambarDashboard();
    }

    /**
     * Tinggalkan layanan aktif: bila pilihan "Tetap aktif di latar" menyala,
     * WebView-nya tetap hidup tersembunyi; bila mati, WebView dihancurkan
     * supaya RAM ringan (login tetap di profil, URL terakhir disimpan).
     */
    private void tinggalkanPanelAktif() {
        if (panelAktif == null) {
            return;
        }
        Panel panel = panelAktif;
        panelAktif = null;
        simpanUrlTerakhir(panel);
        if (panel.cookieManager != null) {
            panel.cookieManager.flush();
        }
        if (panel.layanan.tetapAktif) {
            panel.wadah.setVisibility(View.GONE);
        } else {
            nonaktifkanPanel(panel);
        }
    }

    /** Hancurkan WebView panel ini sekarang juga, apa pun pilihannya. */
    private void nonaktifkanPanel(Panel panel) {
        simpanUrlTerakhir(panel);
        if (panel.cookieManager != null) {
            panel.cookieManager.flush();
        }
        panelHidup.remove(panel.layanan.id);
        konten.removeView(panel.wadah);
        hancurkanPanel(panel);
    }

    /** Simpan URL terakhir layanan ini supaya dibuka lagi di halaman yang sama. */
    private void simpanUrlTerakhir(Panel panel) {
        String url = panel.webView.getUrl();
        if (url != null && UrlUtil.isHttp(url)
                && !url.equals(panel.layanan.urlTerakhir)) {
            panel.layanan.urlTerakhir = url;
            Layanan.save(this, layanan);
        }
    }

    /** Tutup layanan ini (hancurkan WebView-nya) dan kembali ke beranda bila aktif. */
    private void tutupLayanan(Panel panel) {
        boolean sedangAktif = panel == panelAktif;
        if (sedangAktif) {
            panelAktif = null;
        }
        nonaktifkanPanel(panel);
        if (sedangAktif) {
            layarDashboard.setVisibility(View.VISIBLE);
            judulAtas.setText("SatuLayar");
            subJudulAtas.setText("Pilih layanan dari menu");
            tombolMuatUlang.setVisibility(View.GONE);
            progres.setVisibility(View.GONE);
            gambarKartuVpn();
            gambarDashboard();
        }
        gambarSidebar();
    }

    private void hancurkanPanel(Panel panel) {
        try {
            panel.webView.stopLoading();
            panel.webView.destroy();
        } catch (Throwable ignored) {
        }
    }

    private Panel buatPanel(final Layanan l) {
        final Panel panel = new Panel();
        panel.layanan = l;
        panel.wadah = new FrameLayout(this);
        panel.webView = new WebView(this);

        // Inti isolasi: profil per layanan, dipasang sebelum memuat apa pun.
        panel.cookieManager = CookieManager.getInstance();
        if (profilTerpisahDidukung()) {
            try {
                String profileName = l.profileName();
                Profile profil = ProfileStore.getInstance().getOrCreateProfile(profileName);
                WebViewCompat.setProfile(panel.webView, profileName);
                panel.cookieManager = profil.getCookieManager();
            } catch (Throwable t) {
                // Gagal memasang profil: tetap buka layanan, jangan crash.
            }
        }
        panel.cookieManager.setAcceptCookie(true);
        try {
            panel.cookieManager.setAcceptThirdPartyCookies(panel.webView, true);
        } catch (Throwable ignored) {
        }

        WebSettings s = panel.webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        terapkanUserAgent(panel);

        panel.webView.setWebViewClient(new KlienWeb(panel));
        panel.webView.setWebChromeClient(new KlienChrome(panel));
        // Unduhan dikerjakan aplikasi sendiri dengan cookie profil layanan.
        // Dulu dilempar ke browser luar: cookie tidak ikut dan URL blob:
        // tidak bisa dibuka di sana, jadi unduh foto/video selalu gagal.
        panel.jembatanUnduh = new Unduhan.Jembatan(this);
        panel.jembatanUnduh.pasang((url, cd, mime) -> tanganiUnduhan(panel, url,
                panel.webView.getSettings().getUserAgentString(), cd, mime));
        panel.webView.addJavascriptInterface(panel.jembatanUnduh, "SatuLayarUnduh");
        panel.webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, len) ->
                tanganiUnduhan(panel, url, userAgent, contentDisposition, mimeType));
        panel.webView.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                panel.sentuhX = e.getX();
                panel.sentuhY = e.getY();
            }
            return false;
        });
        panel.webView.setOnLongClickListener(v -> menuTekanLama(panel));

        panel.wadah.addView(panel.webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        panel.errorView = new LinearLayout(this);
        panel.errorView.setOrientation(LinearLayout.VERTICAL);
        panel.errorView.setGravity(Gravity.CENTER);
        panel.errorView.setBackgroundColor(Ui.BG);
        panel.errorView.setPadding(Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32), Ui.dp(this, 32));
        panel.errorView.setVisibility(View.GONE);
        panel.errorView.addView(Ui.text(this, "Gagal memuat layanan", 18, Ui.TEXT, true));
        panel.errorPesan = Ui.text(this, "", 13, Ui.MUTED, false);
        panel.errorPesan.setGravity(Gravity.CENTER);
        panel.errorPesan.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 20));
        panel.errorView.addView(panel.errorPesan);
        TextView coba = Ui.text(this, "Coba lagi", 14, Color.parseColor("#101418"), true);
        coba.setGravity(Gravity.CENTER);
        coba.setPadding(Ui.dp(this, 22), Ui.dp(this, 11), Ui.dp(this, 22), Ui.dp(this, 11));
        coba.setBackground(Ui.rounded(Ui.YELLOW, 0, 999, this));
        coba.setOnClickListener(v -> {
            panel.errorView.setVisibility(View.GONE);
            panel.webView.reload();
        });
        panel.errorView.addView(coba);
        panel.wadah.addView(panel.errorView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return panel;
    }

    private void terapkanUserAgent(Panel panel) {
        if (panel.layanan.desktop) {
            panel.webView.getSettings().setUserAgentString(UA_DESKTOP);
        } else {
            String bawaan = WebSettings.getDefaultUserAgent(this);
            panel.webView.getSettings().setUserAgentString(bawaan.replace("; wv", ""));
        }
    }

    private void bukaDiLuar(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan ini",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void tanganiUnduhan(Panel panel, String url, String userAgent,
                                String contentDisposition, String mimeType) {
        Unduhan.tangani(this, panel.webView, panel.cookieManager,
                panel.jembatanUnduh, url, userAgent, contentDisposition,
                mimeType, this::pastikanBolehTulisUnduhan);
    }

    /** Android 10+ folder Download lewat MediaStore tanpa izin; 7-9 perlu izin tulis. */
    private boolean pastikanBolehTulisUnduhan(Runnable lanjut) {
        if (android.os.Build.VERSION.SDK_INT >= 29
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        unduhanMenungguIzin = lanjut;
        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                REQ_TULIS_UNDUHAN);
        return false;
    }

    /** Tekan lama foto/video/tautan: tawarkan unduh ke folder Download. */
    private boolean menuTekanLama(final Panel panel) {
        WebView.HitTestResult hasil = panel.webView.getHitTestResult();
        int jenis = hasil == null ? WebView.HitTestResult.UNKNOWN_TYPE : hasil.getType();
        String extra = hasil == null ? null : hasil.getExtra();
        if (extra != null && (jenis == WebView.HitTestResult.IMAGE_TYPE
                || jenis == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)) {
            dialogUnduh(panel, extra, "foto");
            return true;
        }
        if (extra != null && jenis == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
            dialogUnduh(panel, extra, "tautan");
            return true;
        }
        // Elemen <video> sering tidak terbaca hit-test; tanya halaman langsung.
        float skala = panel.webView.getScale();
        if (skala <= 0) {
            skala = getResources().getDisplayMetrics().density;
        }
        String skrip = "(()=>{let e=document.elementFromPoint("
                + (panel.sentuhX / skala) + "," + (panel.sentuhY / skala) + ");"
                + "for(let i=0;e&&i<6;i++,e=e.parentElement){"
                + "if(e.tagName==='VIDEO'&&(e.currentSrc||e.src))"
                + "return 'video|'+(e.currentSrc||e.src);"
                + "if(e.tagName==='IMG'&&(e.currentSrc||e.src))"
                + "return 'foto|'+(e.currentSrc||e.src);"
                + "if(e.tagName==='A'&&e.href)return 'tautan|'+e.href;}"
                + "return '';})()";
        panel.webView.evaluateJavascript(skrip, nilai -> {
            try {
                String teks = new org.json.JSONArray("[" + nilai + "]").optString(0, "");
                int pisah = teks.indexOf('|');
                if (pisah > 0) {
                    dialogUnduh(panel, teks.substring(pisah + 1),
                            teks.substring(0, pisah));
                }
            } catch (Exception ignored) {
            }
        });
        return false; // biarkan seleksi teks halaman tetap bekerja
    }

    private void dialogUnduh(final Panel panel, final String url, String jenis) {
        if (url == null || url.isEmpty()) {
            return;
        }
        boolean http = UrlUtil.isHttp(url);
        java.util.List<String> item = new ArrayList<>();
        item.add("Unduh " + jenis + " ke folder Download");
        if (http) {
            item.add("Buka di browser luar");
        }
        item.add("Salin tautan");
        new AlertDialog.Builder(this)
                .setTitle(panel.layanan.nama)
                .setItems(item.toArray(new CharSequence[0]), (dialog, which) -> {
                    String dipilih = item.get(which);
                    if (dipilih.startsWith("Unduh")) {
                        tanganiUnduhan(panel, url,
                                panel.webView.getSettings().getUserAgentString(),
                                null, null);
                    } else if (dipilih.startsWith("Buka")) {
                        bukaDiLuar(url);
                    } else {
                        ClipboardManager cm = (ClipboardManager)
                                getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("tautan", url));
                        Toast.makeText(this, "Tautan disalin", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    // ---- Menu ----

    private void menuAtas() {
        if (panelAktif == null) {
            new AlertDialog.Builder(this)
                    .setTitle("SatuLayar")
                    .setItems(new CharSequence[]{"Buka menu layanan", "Tambah layanan"},
                            (dialog, which) -> {
                                if (which == 0) {
                                    bukaSidebar();
                                } else {
                                    dialogLayanan(null);
                                }
                            })
                    .show();
            return;
        }
        final Panel panel = panelAktif;
        String urlSekarang = panel.webView.getUrl() != null
                ? panel.webView.getUrl() : panel.layanan.url;
        new AlertDialog.Builder(this)
                .setTitle(panel.layanan.nama)
                .setItems(new CharSequence[]{
                        "Muat ulang",
                        "Kembali ke alamat awal",
                        "Buka di browser luar",
                        "Salin tautan",
                        panel.layanan.desktop ? "Matikan mode desktop" : "Aktifkan mode desktop",
                        "Ubah layanan",
                        "Tutup layanan",
                        "Beranda",
                }, (dialog, which) -> {
                    if (which == 0) {
                        panel.webView.reload();
                    } else if (which == 1) {
                        panel.layanan.urlTerakhir = "";
                        Layanan.save(this, layanan);
                        panel.webView.loadUrl(panel.layanan.url);
                    } else if (which == 2) {
                        bukaDiLuar(urlSekarang);
                    } else if (which == 3) {
                        ClipboardManager cm = (ClipboardManager)
                                getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("tautan", urlSekarang));
                        Toast.makeText(this, "Tautan disalin", Toast.LENGTH_SHORT).show();
                    } else if (which == 4) {
                        panel.layanan.desktop = !panel.layanan.desktop;
                        Layanan.save(this, layanan);
                        terapkanUserAgent(panel);
                        panel.webView.reload();
                        Toast.makeText(this,
                                panel.layanan.desktop ? "Mode desktop aktif" : "Mode desktop nonaktif",
                                Toast.LENGTH_SHORT).show();
                    } else if (which == 5) {
                        dialogLayanan(panel.layanan);
                    } else if (which == 6) {
                        tutupLayanan(panel);
                    } else {
                        tampilDashboard();
                    }
                })
                .show();
    }

    private void menuLayanan(final Layanan l) {
        boolean hidup = panelHidup.containsKey(l.id);
        List<String> item = new ArrayList<>();
        item.add("Buka");
        item.add("Ubah");
        if (hidup) {
            item.add("Tutup layanan");
        }
        item.add("Hapus");
        new AlertDialog.Builder(this)
                .setTitle(l.nama)
                .setItems(item.toArray(new CharSequence[0]), (dialog, which) -> {
                    String dipilih = item.get(which);
                    if ("Buka".equals(dipilih)) {
                        bukaLayanan(l);
                    } else if ("Ubah".equals(dipilih)) {
                        dialogLayanan(l);
                    } else if (dipilih.startsWith("Tutup")) {
                        Panel p = panelHidup.get(l.id);
                        if (p != null) {
                            tutupLayanan(p);
                        }
                    } else {
                        konfirmasiHapus(l);
                    }
                })
                .show();
    }

    // ---- Tambah / ubah / hapus layanan ----

    private EditText kolom(String hint, String isi, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(isi);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setTextSize(15);
        e.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        e.setBackground(Ui.rounded(Color.parseColor("#0E141C"), Ui.CARD_STROKE, 10, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 10);
        e.setLayoutParams(lp);
        return e;
    }

    /** l == null berarti tambah layanan baru. */
    private void dialogLayanan(final Layanan l) {
        LinearLayout isi = new LinearLayout(this);
        isi.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        isi.setPadding(pad, Ui.dp(this, 6), pad, 0);

        final EditText nama = kolom("Nama layanan, mis. Gmail 2",
                l == null ? "" : l.nama, InputType.TYPE_CLASS_TEXT);
        final EditText url = kolom("Alamat web, mis. mail.google.com",
                l == null ? "" : l.url,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        final EditText kategori = kolom("Kategori, mis. AI / Kerja / buatanmu sendiri",
                l == null ? Layanan.KATEGORI_DEFAULT : Layanan.normalisasiKategori(l.kategori),
                InputType.TYPE_CLASS_TEXT);
        final CheckBox tetapAktif = new CheckBox(this);
        tetapAktif.setText("Tetap aktif di latar (cepat kembali, makan RAM; "
                + "mati = ringan, dimuat ulang saat dibuka lagi)");
        tetapAktif.setTextColor(Ui.TEXT);
        tetapAktif.setChecked(l != null && l.tetapAktif);
        LinearLayout.LayoutParams taLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        taLp.topMargin = Ui.dp(this, 8);
        tetapAktif.setLayoutParams(taLp);

        final CheckBox desktop = new CheckBox(this);
        desktop.setText("Mode desktop (untuk WhatsApp Web dan sejenisnya)");
        desktop.setTextColor(Ui.TEXT);
        desktop.setChecked(l != null && l.desktop);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = Ui.dp(this, 8);
        desktop.setLayoutParams(cbLp);

        // Pilihan profil login: sendiri (default), profil bersama yang
        // sudah ada, mengikuti profil layanan lain, atau buat baru.
        // Layanan dengan profil sama berbagi satu sesi login.
        final String[] profilPilihan = {l == null ? "" : (l.profil == null ? "" : l.profil)};
        final String[] labelPilihan = {l == null ? "" : (l.profilLabel == null ? "" : l.profilLabel)};
        final TextView tombolProfil = Ui.text(this, "", 14, Ui.TEXT, true);
        tombolProfil.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        tombolProfil.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 12, this));
        LinearLayout.LayoutParams profilLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        profilLp.topMargin = Ui.dp(this, 12);
        tombolProfil.setLayoutParams(profilLp);
        final Runnable gambarTombolProfil = () -> tombolProfil.setText("Profil login: "
                + (profilPilihan[0].isEmpty() ? "Sendiri"
                        : (labelPilihan[0].isEmpty() ? profilPilihan[0] : labelPilihan[0]))
                + "  ▾");
        gambarTombolProfil.run();
        tombolProfil.setOnClickListener(v ->
                dialogPilihProfil(l, profilPilihan, labelPilihan, gambarTombolProfil));
        TextView keteranganProfil = Ui.text(this,
                "Layanan dengan profil sama berbagi login, mis. Gmail a91 dan "
                        + "Muse a91 memakai profil a91: login Google cukup sekali. "
                        + "Profil berbeda tetap terpisah penuh.",
                12, Ui.MUTED, false);
        keteranganProfil.setPadding(0, Ui.dp(this, 6), 0, 0);

        isi.addView(nama);
        isi.addView(url);
        isi.addView(kategori);
        isi.addView(chipPilihanKategori(kategori));
        isi.addView(tombolProfil);
        isi.addView(keteranganProfil);
        isi.addView(desktop);
        isi.addView(tetapAktif);
        if (l != null) {
            TextView catatan = Ui.text(this,
                    "Mengubah nama/alamat/kategori tidak menghapus data login. "
                            + "Mengganti profil login akan mengganti sesi loginnya.",
                    12, Ui.MUTED, false);
            catatan.setPadding(0, Ui.dp(this, 8), 0, 0);
            isi.addView(catatan);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(l == null ? "Tambah layanan" : "Ubah layanan")
                .setView(isi)
                .setPositiveButton("Simpan", null)
                .setNegativeButton("Batal", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String namaBaru = nama.getText().toString().trim();
            String urlBaru = UrlUtil.normalize(url.getText().toString());
            if (namaBaru.isEmpty()) {
                nama.setError("Nama wajib diisi");
                return;
            }
            if (urlBaru == null) {
                url.setError("Alamat web tidak valid");
                return;
            }
            String kategoriBaru = Layanan.normalisasiKategori(kategori.getText().toString());
            boolean profilBerubah = l != null
                    && !profilPilihan[0].equals(l.profil == null ? "" : l.profil);
            Runnable simpan = () -> {
            if (l == null) {
                Layanan baru = Layanan.baru(namaBaru, urlBaru, desktop.isChecked(), kategoriBaru);
                baru.tetapAktif = tetapAktif.isChecked();
                baru.profil = profilPilihan[0];
                baru.profilLabel = labelPilihan[0];
                layanan.add(baru);
                Toast.makeText(this, "Layanan \"" + namaBaru + "\" ditambahkan",
                        Toast.LENGTH_SHORT).show();
            } else {
                boolean urlBerubah = !urlBaru.equals(l.url);
                if (urlBerubah) {
                    l.urlTerakhir = "";
                }
                boolean desktopBerubah = desktop.isChecked() != l.desktop;
                l.nama = namaBaru;
                l.url = urlBaru;
                l.desktop = desktop.isChecked();
                l.kategori = kategoriBaru;
                l.tetapAktif = tetapAktif.isChecked();
                l.profil = profilPilihan[0];
                l.profilLabel = labelPilihan[0];
                if (profilBerubah) {
                    // Profil WebView hanya bisa dipasang saat WebView dibuat:
                    // panel lama dihancurkan, dibuka lagi memakai profil baru.
                    Panel panelLama = panelHidup.get(l.id);
                    if (panelLama != null) {
                        tutupLayanan(panelLama);
                    }
                    l.urlTerakhir = "";
                }
                Panel panel = panelHidup.get(l.id);
                if (panel != null) {
                    panel.layanan = l;
                    if (desktopBerubah) {
                        terapkanUserAgent(panel);
                    }
                    if (urlBerubah) {
                        panel.webView.loadUrl(urlBaru);
                    } else if (desktopBerubah) {
                        panel.webView.reload();
                    }
                    if (panel == panelAktif) {
                        judulAtas.setText(l.nama);
                        subJudulAtas.setText(UrlUtil.hostOf(urlBaru));
                    }
                }
                Toast.makeText(this, "Layanan \"" + namaBaru + "\" disimpan",
                        Toast.LENGTH_SHORT).show();
            }
            Layanan.save(this, layanan);
            if (l != null && !l.tetapAktif) {
                Panel panel = panelHidup.get(l.id);
                if (panel != null && panel != panelAktif) {
                    nonaktifkanPanel(panel);
                }
            }
            gambarSidebar();
            gambarDashboard();
            dialog.dismiss();
            };
            if (profilBerubah) {
                new AlertDialog.Builder(this)
                        .setTitle("Ganti profil login?")
                        .setMessage("Sesi login \"" + namaBaru + "\" akan berganti ke profil "
                                + (profilPilihan[0].isEmpty() ? "sendiri"
                                        : "\"" + labelPilihan[0] + "\"")
                                + ". Login di profil lama tidak ikut pindah; "
                                + "layanan ini akan memakai login yang ada di profil baru.")
                        .setPositiveButton("Ganti profil", (d, w) -> simpan.run())
                        .setNegativeButton("Batal", null)
                        .show();
            } else {
                simpan.run();
            }
        });
    }

    /** Pilihan profil login untuk form tambah/ubah layanan. */
    private void dialogPilihProfil(final Layanan l, final String[] profilPilihan,
                                   final String[] labelPilihan, final Runnable sesudahPilih) {
        final List<String> labelOpsi = new ArrayList<>();
        final List<String> kunciOpsi = new ArrayList<>();
        final List<String> namaOpsi = new ArrayList<>();
        labelOpsi.add("Sendiri (profil layanan ini saja)");
        kunciOpsi.add("");
        namaOpsi.add("");
        for (Map.Entry<String, String> e
                : Layanan.daftarProfilBersama(layanan, l == null ? "" : l.id).entrySet()) {
            labelOpsi.add("Profil bersama: " + e.getValue());
            kunciOpsi.add(e.getKey());
            namaOpsi.add(e.getValue());
        }
        for (Layanan lain : Layanan.urutNama(layanan)) {
            if ((l != null && lain.id.equals(l.id)) || !lain.pakaiProfilSendiri()) {
                continue;
            }
            labelOpsi.add("Ikuti profil " + lain.nama);
            kunciOpsi.add(lain.profilSendiri());
            namaOpsi.add(lain.nama);
        }
        labelOpsi.add("Buat profil bersama baru…");
        kunciOpsi.add(null);
        namaOpsi.add(null);
        int terpilih = kunciOpsi.indexOf(profilPilihan[0]);
        new AlertDialog.Builder(this)
                .setTitle("Profil login")
                .setSingleChoiceItems(labelOpsi.toArray(new String[0]), terpilih,
                        (dialog, which) -> {
                            dialog.dismiss();
                            if (kunciOpsi.get(which) == null) {
                                dialogBuatProfil(profilPilihan, labelPilihan, sesudahPilih);
                            } else {
                                profilPilihan[0] = kunciOpsi.get(which);
                                labelPilihan[0] = namaOpsi.get(which);
                                sesudahPilih.run();
                            }
                        })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Buat profil bersama bernama baru, mis. "a91". */
    private void dialogBuatProfil(final String[] profilPilihan, final String[] labelPilihan,
                                  final Runnable sesudahPilih) {
        final EditText kolomNama = kolom("Nama profil, mis. a91", "",
                InputType.TYPE_CLASS_TEXT);
        LinearLayout isi = new LinearLayout(this);
        isi.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        isi.setPadding(pad, Ui.dp(this, 6), pad, 0);
        isi.addView(kolomNama);
        TextView keterangan = Ui.text(this,
                "Semua layanan yang memakai profil ini berbagi satu login. "
                        + "Login sekali di salah satunya, yang lain ikut login.",
                12, Ui.MUTED, false);
        keterangan.setPadding(0, Ui.dp(this, 8), 0, 0);
        isi.addView(keterangan);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Profil bersama baru")
                .setView(isi)
                .setPositiveButton("Pakai profil ini", null)
                .setNegativeButton("Batal", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String namaProfil = kolomNama.getText().toString().trim();
            String kunci = Layanan.kunciProfilBersama(namaProfil);
            if (kunci.isEmpty()) {
                kolomNama.setError("Nama profil wajib diisi");
                return;
            }
            profilPilihan[0] = kunci;
            labelPilihan[0] = namaProfil;
            sesudahPilih.run();
            dialog.dismiss();
        });
    }

    private View chipPilihanKategori(final EditText kolomKategori) {
        HorizontalScrollView gulir = new HorizontalScrollView(this);
        gulir.setHorizontalScrollBarEnabled(false);
        LinearLayout baris = new LinearLayout(this);
        baris.setOrientation(LinearLayout.HORIZONTAL);
        gulir.addView(baris);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 8);
        gulir.setLayoutParams(lp);

        List<String> pilihan = new ArrayList<>();
        for (String k : Layanan.KATEGORI_BAWAAN) {
            pilihan.add(k);
        }
        for (String k : Layanan.daftarKategori(layanan)) {
            boolean sudah = false;
            for (String p : pilihan) {
                if (p.equalsIgnoreCase(k)) {
                    sudah = true;
                }
            }
            if (!sudah) {
                pilihan.add(k);
            }
        }
        for (final String k : pilihan) {
            TextView chip = Ui.text(this, k, 12, Ui.TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            chip.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 999, this));
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chipLp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(chipLp);
            chip.setOnClickListener(v -> {
                kolomKategori.setText(k);
                kolomKategori.setSelection(k.length());
            });
            baris.addView(chip);
        }
        return gulir;
    }

    private void konfirmasiHapus(final Layanan l) {
        new AlertDialog.Builder(this)
                .setTitle("Hapus \"" + l.nama + "\"?")
                .setMessage(Layanan.profilMasihDipakai(layanan, l)
                        ? "Layanan ini dihapus dari sidebar. Profil login \""
                                + l.labelProfil() + "\" masih dipakai layanan lain, "
                                + "jadi data loginnya tidak ikut dihapus."
                        : "Layanan ini dihapus dari sidebar beserta data loginnya "
                                + "(cookie dan storage profilnya). "
                                + "Tindakan ini tidak bisa dibatalkan.")
                .setPositiveButton("Hapus", (dialog, which) -> {
                    Panel panel = panelHidup.get(l.id);
                    if (panel != null) {
                        boolean sedangAktif = panel == panelAktif;
                        if (sedangAktif) {
                            panelAktif = null;
                        }
                        panelHidup.remove(l.id);
                        konten.removeView(panel.wadah);
                        hancurkanPanel(panel);
                        if (sedangAktif) {
                            layarDashboard.setVisibility(View.VISIBLE);
                            judulAtas.setText("SatuLayar");
                            subJudulAtas.setText("Pilih layanan dari menu");
                            tombolMuatUlang.setVisibility(View.GONE);
                        }
                    }
                    layanan.remove(l);
                    Layanan.save(this, layanan);
                    boolean profilTerhapus = true;
                    if (Layanan.profilMasihDipakai(layanan, l)) {
                        // Profil bersama masih dipakai layanan lain: jangan dihapus.
                        profilTerhapus = true;
                    } else if (profilTerpisahDidukung()) {
                        try {
                            profilTerhapus = ProfileStore.getInstance()
                                    .deleteProfile(l.profileName());
                        } catch (Throwable t) {
                            profilTerhapus = false;
                        }
                    }
                    gambarSidebar();
                    gambarDashboard();
                    Toast.makeText(this,
                            !profilTerhapus
                                    ? "Layanan dihapus, tetapi data profilnya belum terhapus"
                                    : Layanan.profilMasihDipakai(layanan, l)
                                            ? "Layanan \"" + l.nama + "\" dihapus; profil \""
                                                    + l.labelProfil()
                                                    + "\" tetap ada untuk layanan lain"
                                            : "Layanan \"" + l.nama
                                                    + "\" dan data loginnya dihapus",
                            Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }


    // ---- Dashboard layanan di Pengaturan: pilihan tetap aktif per layanan ----

    private String teksRingkasanDashboard() {
        int diatur = 0;
        for (Layanan l : layanan) {
            if (l.tetapAktif) {
                diatur++;
            }
        }
        return diatur + " dari " + layanan.size()
                + " layanan diatur tetap aktif di latar • "
                + panelHidup.size() + " WebView sedang hidup";
    }

    private void gambarDashboard() {
        if (dashboard == null) {
            return;
        }
        dashboard.removeAllViews();
        dashboard.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 8));
        dashboard.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 14, this));
        LinearLayout.LayoutParams dashboardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dashboardLp.topMargin = Ui.dp(this, 12);
        dashboard.setLayoutParams(dashboardLp);

        dashboard.addView(Ui.text(this, "Dashboard layanan", 15, Ui.TEXT, true));
        TextView penjelasan = Ui.text(this,
                "Tetap aktif di latar: WebView layanan tetap hidup saat kamu "
                        + "pindah, cepat kembali tetapi makan RAM. Mati (default): "
                        + "dinonaktifkan saat ditinggal, ringan RAM dan dimuat ulang "
                        + "saat dibuka lagi, login tetap tersimpan.",
                12, Ui.MUTED, false);
        penjelasan.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        dashboard.addView(penjelasan);

        ringkasanDashboard = Ui.text(this, teksRingkasanDashboard(), 12, Ui.YELLOW, true);
        ringkasanDashboard.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        dashboard.addView(ringkasanDashboard);

        if (layanan.isEmpty()) {
            dashboard.addView(Ui.text(this, "Belum ada layanan.", 13, Ui.MUTED, false));
            return;
        }
        for (final Layanan l : Layanan.urutNama(layanan)) {
            LinearLayout baris = new LinearLayout(this);
            baris.setOrientation(LinearLayout.HORIZONTAL);
            baris.setGravity(Gravity.CENTER_VERTICAL);
            baris.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));

            baris.addView(Ui.avatar(this, l.nama, 34),
                    new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34)));

            LinearLayout teks = new LinearLayout(this);
            teks.setOrientation(LinearLayout.VERTICAL);
            teks.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
            TextView nama = Ui.text(this,
                    (panelHidup.containsKey(l.id) ? "● " : "") + l.nama, 14, Ui.TEXT, true);
            nama.setSingleLine(true);
            nama.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView sub = Ui.text(this,
                    Layanan.normalisasiKategori(l.kategori) + " • " + UrlUtil.hostOf(l.url)
                            + (l.pakaiProfilSendiri() ? ""
                                    : " • profil " + l.labelProfil()),
                    11, Ui.MUTED, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            teks.addView(nama);
            teks.addView(sub);
            baris.addView(teks, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Switch saklar = new Switch(this);
            saklar.setContentDescription("Tetap aktif di latar untuk " + l.nama);
            saklar.setChecked(l.tetapAktif);
            saklar.setOnCheckedChangeListener((button, menyala) ->
                    aturTetapAktif(l, menyala));
            baris.addView(saklar);
            dashboard.addView(baris);
        }
    }

    /** Ubah pilihan tetap aktif; mematikan langsung menonaktifkan panel latar. */
    private void aturTetapAktif(Layanan l, boolean menyala) {
        l.tetapAktif = menyala;
        Layanan.save(this, layanan);
        if (!menyala) {
            Panel panel = panelHidup.get(l.id);
            if (panel != null && panel != panelAktif) {
                nonaktifkanPanel(panel);
            }
        }
        if (ringkasanDashboard != null) {
            ringkasanDashboard.setText(teksRingkasanDashboard());
        }
        gambarSidebar();
        Toast.makeText(this, menyala
                        ? "\"" + l.nama + "\" tetap aktif di latar"
                        : "\"" + l.nama + "\" dinonaktifkan saat ditinggal (ringan RAM)",
                Toast.LENGTH_SHORT).show();
    }


    // ---- Pembaruan aplikasi (di halaman Pengaturan, sumber GitHub) ----

    private static final String URL_MANIFEST_PEMBARUAN =
            "https://raw.githubusercontent.com/wandiapriliyandi/satulayar-hp/main/update.json";

    private long kodeVersiTerpasang() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return android.os.Build.VERSION.SDK_INT >= 28
                    ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private String namaVersiTerpasang() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "?" : pi.versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private View kartuPembaruan() {
        LinearLayout kartu = new LinearLayout(this);
        kartu.setOrientation(LinearLayout.VERTICAL);
        kartu.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        kartu.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 14, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        kartu.setLayoutParams(lp);

        kartu.addView(Ui.text(this, "Pembaruan aplikasi", 15, Ui.TEXT, true));
        kartu.addView(Ui.text(this,
                "Versi terpasang: " + namaVersiTerpasang()
                        + " • Sumber: GitHub wandiapriliyandi/satulayar-hp",
                12, Ui.MUTED, false));

        statusPembaruan = Ui.text(this, "", 13, Ui.MUTED, false);
        statusPembaruan.setPadding(0, Ui.dp(this, 8), 0, 0);
        kartu.addView(statusPembaruan);

        TextView cek = tombolKecil("Cek pembaruan", true);
        LinearLayout.LayoutParams cekLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cekLp.topMargin = Ui.dp(this, 12);
        cek.setLayoutParams(cekLp);
        cek.setOnClickListener(v -> cekPembaruan());
        kartu.addView(cek);

        tombolPasangPembaruan = tombolKecil("Unduh & pasang", false);
        LinearLayout.LayoutParams pasangLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pasangLp.topMargin = Ui.dp(this, 10);
        tombolPasangPembaruan.setLayoutParams(pasangLp);
        tombolPasangPembaruan.setVisibility(View.GONE);
        tombolPasangPembaruan.setOnClickListener(v -> unduhDanPasangPembaruan());
        kartu.addView(tombolPasangPembaruan);
        return kartu;
    }

    private void cekPembaruan() {
        statusPembaruan.setText("Memeriksa pembaruan…");
        tombolPasangPembaruan.setVisibility(View.GONE);
        new Thread(() -> {
            String pesan;
            String urlApk = null;
            String namaVersi = null;
            boolean adaBaru = false;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(
                        URL_MANIFEST_PEMBARUAN + "?t=" + System.currentTimeMillis())
                        .openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setUseCaches(false);
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setRequestProperty("User-Agent", "SatuLayarHP/" + namaVersiTerpasang());
                if (conn.getResponseCode() != 200) {
                    throw new Exception("Server menjawab " + conn.getResponseCode());
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
                org.json.JSONObject manifest = new org.json.JSONObject(
                        new String(out.toByteArray(), StandardCharsets.UTF_8));
                long kodeBaru = manifest.optLong("versionCode", 0);
                namaVersi = manifest.optString("versionName", "?");
                urlApk = manifest.optString("apkUrl", "");
                String catatan = manifest.optString("catatan", "");
                if (kodeBaru > kodeVersiTerpasang() && UrlUtil.isHttp(urlApk)) {
                    adaBaru = true;
                    pesan = "Versi baru tersedia: " + namaVersi
                            + (catatan.isEmpty() ? "" : "\n" + catatan);
                } else {
                    pesan = "Sudah versi terbaru (" + namaVersiTerpasang() + ").";
                }
            } catch (Exception e) {
                pesan = "Gagal memeriksa pembaruan: "
                        + (e.getMessage() == null ? e.toString() : e.getMessage())
                        + "\nPeriksa koneksi internet, lalu coba lagi.";
            }
            final String pesanAkhir = pesan;
            final boolean tampilPasang = adaBaru;
            final String urlAkhir = urlApk;
            final String versiAkhir = namaVersi;
            runOnUiThread(() -> {
                statusPembaruan.setText(pesanAkhir);
                urlApkPembaruan = tampilPasang ? urlAkhir : null;
                namaVersiPembaruan = versiAkhir;
                tombolPasangPembaruan.setVisibility(tampilPasang ? View.VISIBLE : View.GONE);
                if (tampilPasang) {
                    tombolPasangPembaruan.setText("Unduh & pasang versi " + versiAkhir);
                }
            });
        }, "cek-pembaruan").start();
    }

    private void unduhDanPasangPembaruan() {
        if (urlApkPembaruan == null) {
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 26
                && !getPackageManager().canRequestPackageInstalls()) {
            statusPembaruan.setText("Android perlu izin memasang aplikasi dari "
                    + "SatuLayar. Aktifkan izinnya, lalu ketuk Unduh & pasang lagi.");
            try {
                startActivity(new Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                Toast.makeText(this, "Buka Pengaturan Android > Aplikasi > SatuLayar "
                        + "> Pasang aplikasi tidak dikenal", Toast.LENGTH_LONG).show();
            }
            return;
        }
        statusPembaruan.setText("Mengunduh versi " + namaVersiPembaruan + "…");
        tombolPasangPembaruan.setVisibility(View.GONE);
        final String urlAwal = urlApkPembaruan;
        new Thread(() -> {
            String gagal = null;
            File tujuan = new File(getCacheDir(), BerkasProvider.NAMA_BERKAS);
            tujuan.delete();
            // Dua percobaan; percobaan kedua melanjutkan (Range) bila server
            // mendukung, supaya jaringan putus di tengah tidak mengulang nol.
            for (int percobaan = 0; percobaan < 2; percobaan++) {
                try {
                    unduhApkPembaruan(urlAwal, tujuan);
                    gagal = null;
                    break;
                } catch (Exception e) {
                    gagal = e.getMessage() == null ? e.toString() : e.getMessage();
                    if (percobaan == 0) {
                        final String sebab = gagal;
                        runOnUiThread(() -> statusPembaruan.setText(
                                "Unduhan terganggu (" + sebab + "), mencoba lagi…"));
                        try {
                            Thread.sleep(1200);
                        } catch (InterruptedException ignored) {
                        }
                    }
                }
            }
            final String gagalAkhir = gagal;
            runOnUiThread(() -> {
                if (gagalAkhir != null) {
                    statusPembaruan.setText("Gagal mengunduh pembaruan: " + gagalAkhir
                            + "\nCoba lagi nanti.");
                    tombolPasangPembaruan.setVisibility(View.VISIBLE);
                    return;
                }
                statusPembaruan.setText("Unduhan selesai. Membuka pemasang Android…");
                Intent pasang = new Intent(Intent.ACTION_VIEW);
                pasang.setDataAndType(BerkasProvider.uriApk(),
                        "application/vnd.android.package-archive");
                pasang.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(pasang);
                } catch (Exception e) {
                    statusPembaruan.setText("Gagal membuka pemasang Android: "
                            + e.getMessage());
                    tombolPasangPembaruan.setVisibility(View.VISIBLE);
                }
            });
        }, "unduh-pembaruan").start();
    }

    /** Unduh APK pembaruan (lanjutkan bila ada sisa) lalu verifikasi isinya. */
    private void unduhApkPembaruan(String urlAwal, File tujuan) throws Exception {
        long sudahAda = tujuan.isFile() ? tujuan.length() : 0;
        String url = urlAwal;
        HttpURLConnection conn = null;
        boolean lanjutkan = false;
        long total = -1;
        for (int lompat = 0; lompat <= 8; lompat++) {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "SatuLayarHP/" + namaVersiTerpasang());
            conn.setRequestProperty("Accept-Encoding", "identity");
            if (sudahAda > 0) {
                conn.setRequestProperty("Range", "bytes=" + sudahAda + "-");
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
            if (kode == 206 && sudahAda > 0) {
                lanjutkan = true;
                long sisa = conn.getContentLengthLong();
                total = sisa > 0 ? sudahAda + sisa : -1;
            } else if (kode == 200) {
                lanjutkan = false;
                sudahAda = 0;
                total = conn.getContentLengthLong();
            } else {
                throw new Exception("Server menjawab " + kode);
            }
            break;
        }
        long terunduh = sudahAda;
        int persenTerakhir = -1;
        try (InputStream in = conn.getInputStream();
             FileOutputStream fos = new FileOutputStream(tujuan, lanjutkan)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                terunduh += n;
                if (total > 0) {
                    int persen = (int) (terunduh * 100 / total);
                    if (persen != persenTerakhir) {
                        persenTerakhir = persen;
                        final int p = persen;
                        runOnUiThread(() -> statusPembaruan.setText(
                                "Mengunduh versi " + namaVersiPembaruan
                                        + "… " + p + "%"));
                    }
                }
            }
        }
        if (total > 0 && terunduh != total) {
            throw new Exception("Unduhan tidak lengkap (" + terunduh
                    + " dari " + total + " byte)");
        }
        // Jangan buka pemasang untuk berkas rusak/bukan APK SatuLayar:
        // pemasang hanya akan bilang gagal tanpa sebab yang jelas.
        PackageInfo arsip;
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            arsip = getPackageManager().getPackageArchiveInfo(
                    tujuan.getAbsolutePath(), PackageManager.PackageInfoFlags.of(0));
        } else {
            arsip = getPackageManager().getPackageArchiveInfo(
                    tujuan.getAbsolutePath(), 0);
        }
        if (arsip == null || !getPackageName().equals(arsip.packageName)) {
            tujuan.delete();
            throw new Exception("Berkas terunduh bukan APK SatuLayar yang valid");
        }
        long kodeArsip = android.os.Build.VERSION.SDK_INT >= 28
                ? arsip.getLongVersionCode() : arsip.versionCode;
        if (kodeArsip <= kodeVersiTerpasang()) {
            tujuan.delete();
            throw new Exception("APK terunduh bukan versi yang lebih baru ("
                    + arsip.versionName + ")");
        }
    }

    // ---- VPN khusus SatuLayar (di halaman Pengaturan) ----

    private TextView tombolKecil(String label, boolean utama) {
        TextView t = Ui.text(this, label, 13,
                utama ? Color.parseColor("#101418") : Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        t.setBackground(utama
                ? Ui.rounded(Ui.YELLOW, 0, 999, this)
                : Ui.rounded(Color.parseColor("#0E141C"), Ui.CARD_STROKE, 999, this));
        return t;
    }

    private void gambarKartuVpn() {
        if (kartuVpn == null) {
            return;
        }
        kartuVpn.removeAllViews();
        kartuVpn.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 14));
        kartuVpn.setBackground(Ui.rounded(Ui.CARD, Ui.CARD_STROKE, 14, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 16);
        kartuVpn.setLayoutParams(lp);

        boolean adaConfig = VpnManager.adaConfig(this);
        boolean aktif = adaConfig && VpnManager.sedangAktif(this);
        boolean menyambung = VpnManager.sedangMenyambung();
        String salah = VpnManager.kesalahanTerakhir();

        kartuVpn.addView(Ui.text(this, "VPN khusus SatuLayar", 15, Ui.TEXT, true));

        String status;
        int warnaStatus;
        if (menyambung) {
            status = "●  Menyambung…";
            warnaStatus = Ui.ORANGE;
        } else if (aktif) {
            status = "●  VPN aktif — hanya trafik SatuLayar yang lewat VPN";
            warnaStatus = Ui.GREEN;
        } else if (!adaConfig) {
            status = "●  Belum ada config — VPN mati";
            warnaStatus = Ui.MUTED;
        } else {
            status = "●  VPN mati";
            warnaStatus = Ui.MUTED;
        }
        TextView statusView = Ui.text(this, status, 13, warnaStatus, true);
        statusView.setPadding(0, Ui.dp(this, 6), 0, 0);
        kartuVpn.addView(statusView);

        if (adaConfig && !VpnManager.labelEndpoint(this).isEmpty()) {
            kartuVpn.addView(Ui.text(this, "Server: " + VpnManager.labelEndpoint(this),
                    12, Ui.MUTED, false));
        }
        if (salah != null && !aktif && !menyambung) {
            TextView salahView = Ui.text(this, salah, 12, Ui.ORANGE, false);
            salahView.setPadding(0, Ui.dp(this, 6), 0, 0);
            kartuVpn.addView(salahView);
        }

        TextView penjelasan = Ui.text(this,
                "Aplikasi lain di HP tidak ikut VPN ini. VPN butuh file config "
                        + "WireGuard (.conf) milikmu sendiri — contoh gratis: daftar "
                        + "Proton VPN Free, unduh config WireGuard server free-nya, "
                        + "lalu impor di sini. Config tersimpan di penyimpanan "
                        + "internal aplikasi.",
                12, Ui.MUTED, false);
        penjelasan.setPadding(0, Ui.dp(this, 8), 0, 0);
        kartuVpn.addView(penjelasan);

        TextView saklar = tombolKecil(
                menyambung ? "Menyambung…" : aktif ? "Matikan VPN" : "Nyalakan VPN", true);
        LinearLayout.LayoutParams saklarLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saklarLp.topMargin = Ui.dp(this, 12);
        saklar.setLayoutParams(saklarLp);
        saklar.setEnabled(!menyambung);
        saklar.setAlpha(menyambung ? 0.5f : 1f);
        saklar.setOnClickListener(v -> {
            if (VpnManager.sedangAktif(this)) {
                VpnManager.matikan(this);
            } else {
                VpnManager.nyalakan(this);
            }
            gambarKartuVpn();
        });
        kartuVpn.addView(saklar);

        LinearLayout baris = new LinearLayout(this);
        baris.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams barisLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        barisLp.topMargin = Ui.dp(this, 10);
        baris.setLayoutParams(barisLp);

        TextView impor = tombolKecil("Impor .conf", false);
        impor.setOnClickListener(v -> pilihBerkasConf());
        baris.addView(impor, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tempel = tombolKecil("Tempel config", false);
        LinearLayout.LayoutParams tempelLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tempelLp.leftMargin = Ui.dp(this, 8);
        tempel.setLayoutParams(tempelLp);
        tempel.setOnClickListener(v -> dialogTempelConfig());
        baris.addView(tempel);

        if (adaConfig) {
            TextView hapus = tombolKecil("Hapus config", false);
            LinearLayout.LayoutParams hapusLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            hapusLp.leftMargin = Ui.dp(this, 8);
            hapus.setLayoutParams(hapusLp);
            hapus.setOnClickListener(v -> konfirmasiHapusConfig());
            baris.addView(hapus);
        }
        kartuVpn.addView(baris);
    }

    private void pilihBerkasConf() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPOR_CONF);
        } catch (Exception e) {
            Toast.makeText(this, "Pemilih berkas tidak tersedia, pakai Tempel config",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void imporDariUri(Uri uri) {
        new Thread(() -> {
            String hasil;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    throw new Exception("Berkas tidak bisa dibuka");
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 1024 * 1024) {
                        throw new Exception("Berkas terlalu besar untuk config WireGuard");
                    }
                }
                String endpoint = VpnManager.imporConfig(this,
                        new String(out.toByteArray(), StandardCharsets.UTF_8));
                hasil = "Config VPN tersimpan. Server: " + endpoint;
            } catch (Exception e) {
                hasil = e.getMessage();
            }
            final String pesan = hasil;
            runOnUiThread(() -> {
                Toast.makeText(this, pesan, Toast.LENGTH_LONG).show();
                gambarKartuVpn();
            });
        }, "vpn-impor").start();
    }

    private void dialogTempelConfig() {
        EditText isi = new EditText(this);
        isi.setHint("[Interface]\nPrivateKey = …\nAddress = …\n\n[Peer]\nPublicKey = …\nEndpoint = …");
        isi.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        isi.setMinLines(8);
        isi.setGravity(Gravity.TOP);
        isi.setTextColor(Ui.TEXT);
        isi.setHintTextColor(Ui.MUTED);
        isi.setTextSize(13);
        isi.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        isi.setBackground(Ui.rounded(Color.parseColor("#0E141C"), Ui.CARD_STROKE, 10, this));

        LinearLayout wadah = new LinearLayout(this);
        wadah.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 20);
        wadah.setPadding(pad, Ui.dp(this, 6), pad, 0);
        wadah.addView(isi);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Tempel config WireGuard")
                .setView(wadah)
                .setPositiveButton("Simpan", null)
                .setNegativeButton("Batal", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String endpoint = VpnManager.imporConfig(this, isi.getText().toString());
                Toast.makeText(this, "Config VPN tersimpan. Server: " + endpoint,
                        Toast.LENGTH_LONG).show();
                gambarKartuVpn();
                dialog.dismiss();
            } catch (Exception e) {
                Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private void konfirmasiHapusConfig() {
        new AlertDialog.Builder(this)
                .setTitle("Hapus config VPN?")
                .setMessage("File config WireGuard dihapus dari aplikasi. "
                        + "VPN yang sedang aktif dimatikan dulu.")
                .setPositiveButton("Hapus", (dialog, which) -> {
                    if (VpnManager.sedangAktif(this)) {
                        VpnManager.matikan(this);
                    }
                    VpnManager.hapusConfig(this);
                    gambarKartuVpn();
                    Toast.makeText(this, "Config VPN dihapus", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ---- Hasil aktivitas & izin ----

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VpnManager.REQ_IZIN_VPN) {
            if (resultCode == RESULT_OK) {
                VpnManager.mulaiSambung(this);
            } else {
                VpnManager.izinDitolak();
            }
            gambarKartuVpn();
        } else if (requestCode == REQ_IMPOR_CONF) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                imporDariUri(data.getData());
            }
        } else if (requestCode == REQ_FILE && fileCallback != null) {
            Uri[] hasil = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            fileCallback.onReceiveValue(hasil);
            fileCallback = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_TULIS_UNDUHAN) {
            Runnable lanjut = unduhanMenungguIzin;
            unduhanMenungguIzin = null;
            boolean diberikan = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (diberikan && lanjut != null) {
                lanjut.run();
            } else if (lanjut != null) {
                Toast.makeText(this, "Izin folder Download ditolak, "
                        + "unduhan dibatalkan", Toast.LENGTH_LONG).show();
            }
        }
        if (requestCode == REQ_MEDIA && izinWebTertunda != null) {
            List<String> diberikan = new ArrayList<>();
            for (String sumber : izinWebTertunda.getResources()) {
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(sumber)
                        && checkSelfPermission(Manifest.permission.CAMERA)
                        == PackageManager.PERMISSION_GRANTED) {
                    diberikan.add(sumber);
                }
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(sumber)
                        && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    diberikan.add(sumber);
                }
            }
            if (diberikan.isEmpty()) {
                izinWebTertunda.deny();
            } else {
                izinWebTertunda.grant(diberikan.toArray(new String[0]));
            }
            izinWebTertunda = null;
        }
    }

    // ---- Klien WebView per panel ----

    private class KlienWeb extends WebViewClient {
        private final Panel panel;

        KlienWeb(Panel panel) {
            this.panel = panel;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl().toString();
            if (UrlUtil.isHttp(url) || url.startsWith("about:") || url.startsWith("data:")
                    || url.startsWith("blob:")) {
                return false;
            }
            try {
                Intent i;
                if (url.startsWith("intent://")) {
                    i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                } else {
                    i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                }
                startActivity(i);
            } catch (Exception e) {
                Toast.makeText(MainActivity.this,
                        "Tidak ada aplikasi untuk membuka tautan ini", Toast.LENGTH_SHORT).show();
            }
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            view.evaluateJavascript(Unduhan.skripPenjagaBlob(), null);
            panel.errorView.setVisibility(View.GONE);
            if (panel == panelAktif) {
                progres.setVisibility(View.VISIBLE);
                if (url != null) {
                    subJudulAtas.setText(UrlUtil.hostOf(url));
                }
            }
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            view.evaluateJavascript(Unduhan.skripPenjagaBlob(), null);
            if (panel == panelAktif) {
                progres.setVisibility(View.GONE);
                if (url != null) {
                    subJudulAtas.setText(UrlUtil.hostOf(url));
                }
            }
            if (panel.cookieManager != null) {
                panel.cookieManager.flush();
            }
            if (panel == panelAktif) {
                simpanUrlTerakhir(panel);
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            if (request.isForMainFrame()) {
                if (panel == panelAktif) {
                    progres.setVisibility(View.GONE);
                }
                panel.errorPesan.setText("Periksa koneksi internet, lalu coba lagi.\n("
                        + error.getDescription() + ")");
                panel.errorView.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Sertifikat keamanan bermasalah")
                    .setMessage("Situs ini tidak bisa diverifikasi keamanannya. "
                            + "SatuLayar tidak melanjutkan demi keamanan akunmu.")
                    .setPositiveButton("Mengerti", (dialog, which) -> handler.cancel())
                    .setOnCancelListener(dialog -> handler.cancel())
                    .show();
        }
    }

    private class KlienChrome extends WebChromeClient {
        private final Panel panel;

        KlienChrome(Panel panel) {
            this.panel = panel;
        }

        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            if (panel == panelAktif) {
                progres.setProgress(newProgress);
                progres.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        }

        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog,
                                      boolean isUserGesture, android.os.Message resultMsg) {
            WebView sementara = new WebView(MainActivity.this);
            sementara.setDownloadListener((url, userAgent, contentDisposition, mimeType, len) ->
                    tanganiUnduhan(panel, url, userAgent, contentDisposition, mimeType));
            sementara.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                    String url = request.getUrl().toString();
                    if (url.startsWith("blob:") || url.startsWith("data:")) {
                        tanganiUnduhan(panel, url,
                                panel.webView.getSettings().getUserAgentString(),
                                null, null);
                    } else {
                        panel.webView.loadUrl(url);
                    }
                    return true;
                }
            });
            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(sementara);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback,
                                         FileChooserParams fileChooserParams) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(null);
            }
            fileCallback = filePathCallback;
            try {
                startActivityForResult(fileChooserParams.createIntent(), REQ_FILE);
            } catch (Exception e) {
                fileCallback = null;
                Toast.makeText(MainActivity.this, "Pemilih berkas tidak tersedia",
                        Toast.LENGTH_SHORT).show();
                return false;
            }
            return true;
        }

        @Override
        public void onPermissionRequest(final PermissionRequest request) {
            runOnUiThread(() -> {
                List<String> perlu = new ArrayList<>();
                for (String sumber : request.getResources()) {
                    if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(sumber)
                            && checkSelfPermission(Manifest.permission.CAMERA)
                            != PackageManager.PERMISSION_GRANTED) {
                        perlu.add(Manifest.permission.CAMERA);
                    }
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(sumber)
                            && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                            != PackageManager.PERMISSION_GRANTED) {
                        perlu.add(Manifest.permission.RECORD_AUDIO);
                    }
                }
                if (perlu.isEmpty()) {
                    request.grant(request.getResources());
                } else {
                    izinWebTertunda = request;
                    requestPermissions(perlu.toArray(new String[0]), REQ_MEDIA);
                }
            });
        }
    }
}

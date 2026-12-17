package id.satulayar.hp;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import android.os.Environment;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Locale;

/**
 * Menyajikan APK pembaruan yang sudah diunduh ke pemasang Android.
 * Hanya satu berkas: cacheDir/pembaruan.apk. Provider tidak diekspor;
 * akses diberikan per-intent lewat FLAG_GRANT_READ_URI_PERMISSION.
 */
public class BerkasProvider extends ContentProvider {

    public static final String OTORITAS = "id.satulayar.hp.berkas";
    public static final String NAMA_BERKAS = "pembaruan.apk";

    public static Uri uriApk() {
        return Uri.parse("content://" + OTORITAS + "/" + NAMA_BERKAS);
    }

    /** URI untuk berkas hasil unduhan di folder Download (Android 7-9). */
    public static Uri uriUnduhan(String nama) {
        return Uri.parse("content://" + OTORITAS + "/unduhan/" + Uri.encode(nama));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File berkas;
        if (NAMA_BERKAS.equals(uri.getLastPathSegment())) {
            berkas = new File(getContext().getCacheDir(), NAMA_BERKAS);
            if (!berkas.isFile()) {
                throw new FileNotFoundException("APK pembaruan belum diunduh");
            }
        } else if (uri.getPathSegments().size() == 2
                && "unduhan".equals(uri.getPathSegments().get(0))) {
            // Hanya nama berkas polos di folder Download, tanpa path lain.
            String nama = new File(uri.getLastPathSegment()).getName();
            berkas = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), nama);
            if (!berkas.isFile()) {
                throw new FileNotFoundException("Berkas unduhan tidak ditemukan");
            }
        } else {
            throw new FileNotFoundException("Berkas tidak dikenal");
        }
        return ParcelFileDescriptor.open(berkas, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        if (NAMA_BERKAS.equals(uri.getLastPathSegment())) {
            return "application/vnd.android.package-archive";
        }
        String nama = uri.getLastPathSegment();
        int titik = nama == null ? -1 : nama.lastIndexOf('.');
        if (titik > 0) {
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                    nama.substring(titik + 1).toLowerCase(Locale.US));
            if (mime != null) {
                return mime;
            }
        }
        return "*/*";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}

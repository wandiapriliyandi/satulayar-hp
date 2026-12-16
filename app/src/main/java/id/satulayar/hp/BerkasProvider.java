package id.satulayar.hp;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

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

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!NAMA_BERKAS.equals(uri.getLastPathSegment())) {
            throw new FileNotFoundException("Berkas tidak dikenal");
        }
        File berkas = new File(getContext().getCacheDir(), NAMA_BERKAS);
        if (!berkas.isFile()) {
            throw new FileNotFoundException("APK pembaruan belum diunduh");
        }
        return ParcelFileDescriptor.open(berkas, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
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

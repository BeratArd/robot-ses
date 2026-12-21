package com.robotses.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * İndirilen güncelleme APK'sını yalnızca okuma izniyle paket yükleyiciye verir.
 * Dışa açık değildir; erişim yalnızca uygulamanın verdiği geçici izinle olur.
 */
public final class ApkProvider extends ContentProvider {

    public static final String AUTHORITY = "com.robotses.app.apk";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/update.apk");
    static final String MIME = "application/vnd.android.package-archive";

    public static File file(android.content.Context c) { return new File(c.getCacheDir(), "update.apk"); }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return MIME; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode) || !"/update.apk".equals(uri.getPath())) throw new FileNotFoundException();
        File f = file(getContext());
        if (!f.exists()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) {
        if (!"/update.apk".equals(uri.getPath())) return null;
        File f = file(getContext());
        MatrixCursor c = new MatrixCursor(new String[]{"_display_name", "_size"});
        c.addRow(new Object[]{"RobotSes.apk", f.length()});
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}

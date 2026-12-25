/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.hippo.unifile;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore.MediaColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * A content provider that is not a documents provider, as FileProvider or
 * MediaStore are. UniFile wraps its uris in {@link MediaFile}. It opens a
 * file as {@link ContentProvider#openFileHelper(Uri, String)} does: the mode
 * goes to {@link ParcelFileDescriptor#parseMode(String)}.
 */
public class TestFileProvider extends ContentProvider {

    static final String AUTHORITY = "com.hippo.unifile.test.files";

    static Uri uriFor(String name) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(name).build();
    }

    private File fileFor(Uri uri) {
        return new File(TestProviders.dir(getContext()), uri.getLastPathSegment());
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        final File file = fileFor(uri);
        final String[] columns = projection != null ? projection
                : new String[] { MediaColumns.DISPLAY_NAME, MediaColumns.SIZE };
        final MatrixCursor cursor = new MatrixCursor(columns);
        if (!file.exists()) {
            return cursor;
        }

        final Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            if (MediaColumns.DISPLAY_NAME.equals(columns[i])) {
                row[i] = file.getName();
            } else if (MediaColumns.SIZE.equals(columns[i])) {
                row[i] = file.length();
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return TestProviders.open(fileFor(uri), mode);
    }

    @Override
    public String getType(Uri uri) {
        return "application/octet-stream";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return fileFor(uri).delete() ? 1 : 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}

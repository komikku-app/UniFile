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

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * A documents provider over a directory of the test app. It opens a document
 * the way the platform's FileSystemProvider does, which is what
 * com.android.externalstorage.documents runs on: the mode goes to
 * {@link ParcelFileDescriptor#parseMode(String)}. Document ids are paths
 * below {@link #ROOT_ID}, as in the platform provider.
 */
public class TestDocumentsProvider extends DocumentsProvider {

    static final String AUTHORITY = "com.hippo.unifile.test.documents";
    static final String ROOT_ID = "root";

    private static final String[] ROOT_PROJECTION = {
            Root.COLUMN_ROOT_ID, Root.COLUMN_FLAGS, Root.COLUMN_TITLE, Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_ICON,
    };

    private static final String[] DOCUMENT_PROJECTION = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
    };

    @Override
    public boolean onCreate() {
        return true;
    }

    private File fileFor(String documentId) throws FileNotFoundException {
        final File root = TestProviders.dir(getContext());
        if (ROOT_ID.equals(documentId)) {
            return root;
        }
        if (!documentId.startsWith(ROOT_ID + "/") || documentId.contains("..")) {
            throw new FileNotFoundException("Bad document id " + documentId);
        }
        return new File(root, documentId.substring(ROOT_ID.length() + 1));
    }

    private void addRow(MatrixCursor cursor, String documentId) throws FileNotFoundException {
        final File file = fileFor(documentId);
        if (!file.exists()) {
            throw new FileNotFoundException("Missing file for " + documentId);
        }

        final String[] columns = cursor.getColumnNames();
        final Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            final String column = columns[i];
            if (Document.COLUMN_DOCUMENT_ID.equals(column)) {
                row[i] = documentId;
            } else if (Document.COLUMN_DISPLAY_NAME.equals(column)) {
                row[i] = file.getName();
            } else if (Document.COLUMN_MIME_TYPE.equals(column)) {
                row[i] = file.isDirectory() ? Document.MIME_TYPE_DIR : "application/octet-stream";
            } else if (Document.COLUMN_SIZE.equals(column)) {
                row[i] = file.length();
            } else if (Document.COLUMN_LAST_MODIFIED.equals(column)) {
                row[i] = file.lastModified();
            } else if (Document.COLUMN_FLAGS.equals(column)) {
                row[i] = file.isDirectory()
                        ? Document.FLAG_DIR_SUPPORTS_CREATE | Document.FLAG_SUPPORTS_DELETE
                        : Document.FLAG_SUPPORTS_WRITE | Document.FLAG_SUPPORTS_DELETE;
            }
        }
        cursor.addRow(row);
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        final MatrixCursor cursor = new MatrixCursor(projection != null ? projection : ROOT_PROJECTION);
        final String[] columns = cursor.getColumnNames();
        final Object[] row = new Object[columns.length];
        for (int i = 0; i < columns.length; i++) {
            final String column = columns[i];
            if (Root.COLUMN_ROOT_ID.equals(column) || Root.COLUMN_DOCUMENT_ID.equals(column)) {
                row[i] = ROOT_ID;
            } else if (Root.COLUMN_FLAGS.equals(column)) {
                row[i] = Root.FLAG_SUPPORTS_CREATE | Root.FLAG_SUPPORTS_IS_CHILD;
            } else if (Root.COLUMN_TITLE.equals(column)) {
                row[i] = "UniFile test";
            } else if (Root.COLUMN_ICON.equals(column)) {
                row[i] = android.R.drawable.sym_def_app_icon;
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection)
            throws FileNotFoundException {
        final MatrixCursor cursor = new MatrixCursor(
                projection != null ? projection : DOCUMENT_PROJECTION);
        addRow(cursor, documentId);
        return cursor;
    }

    @Override
    public Cursor queryChildDocuments(String parentDocumentId, String[] projection,
            String sortOrder) throws FileNotFoundException {
        final MatrixCursor cursor = new MatrixCursor(
                projection != null ? projection : DOCUMENT_PROJECTION);
        final String[] names = fileFor(parentDocumentId).list();
        if (names != null) {
            for (String name : names) {
                addRow(cursor, parentDocumentId + "/" + name);
            }
        }
        return cursor;
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String documentId) {
        return documentId.equals(parentDocumentId)
                || documentId.startsWith(parentDocumentId + "/");
    }

    /**
     * Names a new document as FileUtils.buildUniqueFile() of the platform
     * does: a display name whose extension does not belong to the mime type
     * gets the extension of the mime type added.
     */
    private static String nameFor(String mimeType, String displayName) {
        final MimeTypeMap map = MimeTypeMap.getSingleton();
        final int lastDot = displayName.lastIndexOf('.');
        final String ext = lastDot >= 0 ? displayName.substring(lastDot + 1) : null;
        String mimeTypeFromExt = ext != null ? map.getMimeTypeFromExtension(ext.toLowerCase()) : null;
        if (mimeTypeFromExt == null) {
            mimeTypeFromExt = "application/octet-stream";
        }
        final String extFromMimeType = "application/octet-stream".equals(mimeType)
                ? null : map.getExtensionFromMimeType(mimeType);

        if (mimeType.equals(mimeTypeFromExt) || (ext != null && ext.equals(extFromMimeType))
                || extFromMimeType == null) {
            return displayName;
        } else {
            return displayName + "." + extFromMimeType;
        }
    }

    @Override
    public String createDocument(String parentDocumentId, String mimeType, String displayName)
            throws FileNotFoundException {
        if (!Document.MIME_TYPE_DIR.equals(mimeType)) {
            TestProviders.sTypes.add(mimeType);
            displayName = nameFor(mimeType, displayName);
        }
        final File file = new File(fileFor(parentDocumentId), displayName);
        if (Document.MIME_TYPE_DIR.equals(mimeType)) {
            if (!file.mkdir()) {
                throw new FileNotFoundException("Failed to mkdir " + file);
            }
        } else {
            try {
                if (!file.createNewFile()) {
                    throw new FileNotFoundException("Failed to touch " + file);
                }
            } catch (IOException e) {
                throw new FileNotFoundException("Failed to touch " + file + ": " + e);
            }
        }
        return parentDocumentId + "/" + displayName;
    }

    @Override
    public void deleteDocument(String documentId) throws FileNotFoundException {
        if (!fileFor(documentId).delete()) {
            throw new FileNotFoundException("Failed to delete " + documentId);
        }
    }

    @Override
    public ParcelFileDescriptor openDocument(String documentId, String mode,
            CancellationSignal signal) throws FileNotFoundException {
        return TestProviders.open(fileFor(documentId), mode);
    }
}

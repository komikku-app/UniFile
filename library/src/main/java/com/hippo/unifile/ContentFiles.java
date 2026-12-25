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

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Opens the file behind a content uri, with the modes of a content provider.
 * <p>
 * The modes are those of {@link ParcelFileDescriptor#parseMode(String)}.
 * Until Android 9 "w" truncated the file. From Android 10 on it does not, a
 * shorter content written over a longer one keeps the tail of the old one,
 * and only "wt" truncates. Every Android version this library runs on takes
 * "wt", so that is what a file is replaced with.
 */
final class ContentFiles {
    private ContentFiles() {}

    private static final String TAG = ContentFiles.class.getSimpleName();

    private static final String MODE_READ = "r";
    private static final String MODE_READ_WRITE = "rw";
    /** Write only. Whether it truncates is up to the provider and the Android version. */
    private static final String MODE_WRITE = "w";
    private static final String MODE_WRITE_TRUNCATE = "wt";
    private static final String MODE_WRITE_APPEND = "wa";

    /**
     * Opens a stream to write the file.
     *
     * @param append {@code false} to replace the content of the file,
     *               {@code true} to write after it
     * @param trick  {@code true} for a {@link TrickOutputStream}
     * @throws IOException with the failure of the provider as its cause
     */
    @NonNull
    static OutputStream openOutputStream(Context context, Uri uri, boolean append, boolean trick)
            throws IOException {
        if (append) {
            try {
                return open(context, uri, MODE_WRITE_APPEND, trick);
            } catch (Exception e) {
                throw new IOException("Can't open OutputStream", e);
            }
        }

        final Exception refused;
        try {
            return open(context, uri, MODE_WRITE_TRUNCATE, trick);
        } catch (SecurityException e) {
            // Another mode gets the same answer
            throw new IOException("Can't open OutputStream", e);
        } catch (Exception e) {
            refused = e;
        }

        // A provider that reads the mode by itself may not know "wt": the
        // documentation of ContentResolver.openOutputStream() did not list it
        // before Android 12. Ask such a provider for "w", as this library
        // did before, and truncate the file by hand.
        final OutputStream os;
        try {
            os = open(context, uri, MODE_WRITE, trick);
        } catch (Exception e) {
            final IOException failure = new IOException("Can't open OutputStream", e);
            failure.addSuppressed(refused);
            throw failure;
        }

        Log.w(TAG, "Mode \"wt\" failed, opened with \"w\": " + refused);
        if (os instanceof FileOutputStream) {
            try {
                truncate(((FileOutputStream) os).getFD());
            } catch (Exception e) {
                // The tail of the old content would stay after the new one
                IOUtils.closeQuietly(os);
                final IOException failure = new IOException("Can't replace the content", e);
                failure.addSuppressed(refused);
                throw failure;
            }
        }
        return os;
    }

    /**
     * Empties the file of the descriptor. On a pipe or a socket there is
     * nothing to empty, the provider gets the new content only.
     */
    private static void truncate(FileDescriptor fd) throws ErrnoException {
        final StructStat stat = Os.fstat(fd);
        if (OsConstants.S_ISREG(stat.st_mode) && stat.st_size > 0) {
            Os.ftruncate(fd, 0);
        }
    }

    @NonNull
    private static OutputStream open(Context context, Uri uri, String mode, boolean trick)
            throws IOException {
        final OutputStream os = trick
                ? TrickOutputStream.create(context, uri, mode)
                : context.getContentResolver().openOutputStream(uri, mode);
        if (os == null) {
            // The provider crashed
            throw new IOException("No OutputStream from " + uri.getAuthority());
        }
        return os;
    }

    /**
     * Opens a stream to read the file.
     *
     * @throws IOException with the failure of the provider as its cause
     */
    @NonNull
    static InputStream openInputStream(Context context, Uri uri) throws IOException {
        final InputStream is;
        try {
            is = context.getContentResolver().openInputStream(uri);
        } catch (Exception e) {
            throw new IOException("Can't open InputStream", e);
        }
        if (is == null) {
            throw new IOException("Can't open InputStream");
        }
        return is;
    }

    /**
     * Opens the file for random access. A file opened with "rw" keeps its content.
     *
     * @param mode a mode of {@link java.io.RandomAccessFile}: "r", "rw", "rws" or "rwd".
     *             A provider is asked for "rw" in place of "rws" and "rwd",
     *             the file is synced here.
     * @throws IllegalArgumentException if the mode is none of these, before
     *                                  anything is opened: to a provider "wt"
     *                                  and "rwt" mean to truncate the file
     * @throws IOException with the failure of the provider as its cause
     */
    @NonNull
    static UniRandomAccessFile openRandomAccessFile(Context context, Uri uri, String mode)
            throws IOException {
        final String providerMode = toProviderMode(mode);

        final ParcelFileDescriptor pfd;
        try {
            pfd = context.getContentResolver().openFileDescriptor(uri, providerMode);
        } catch (Exception e) {
            throw new IOException("Can't open ParcelFileDescriptor", e);
        }
        if (pfd == null) {
            throw new IOException("Can't open ParcelFileDescriptor");
        }

        return new FdRandomAccessFile(pfd, mode);
    }

    /**
     * Checks a mode of {@link java.io.RandomAccessFile} as it does.
     *
     * @return the mode to ask a provider for
     */
    @NonNull
    static String toProviderMode(String mode) {
        if ("r".equals(mode)) {
            return MODE_READ;
        } else if ("rw".equals(mode) || "rws".equals(mode) || "rwd".equals(mode)) {
            return MODE_READ_WRITE;
        } else {
            throw new IllegalArgumentException("Illegal mode \"" + mode
                    + "\" must be one of \"r\", \"rw\", \"rws\", or \"rwd\"");
        }
    }
}

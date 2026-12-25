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

import android.content.res.AssetFileDescriptor;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.Closeable;
import java.io.EOFException;
import java.io.FileDescriptor;
import java.io.IOException;

/**
 * A {@link UniRandomAccessFile} on the file descriptor a content provider or
 * the assets give out. It behaves as {@link RawRandomAccessFile} does on a
 * {@link java.io.RandomAccessFile}.
 * <p>
 * It works on the descriptor with {@link Os}. Putting the descriptor into a
 * RandomAccessFile takes reflection on fields and methods that apps can not
 * reach since Android 11.
 */
final class FdRandomAccessFile implements UniRandomAccessFile {

    private final Closeable mOwner;
    private final FileDescriptor mFd;
    /** Where the content starts in the file of the descriptor. */
    private final long mStart;
    /** The length of the content, or a negative value if it is the whole file. */
    private final long mLength;
    /** The mode it was opened with: "rws" and "rwd" put every change on the storage at once. */
    private final String mMode;

    /**
     * The whole file of the descriptor. Closes the descriptor when closed.
     *
     * @param mode a mode of {@link java.io.RandomAccessFile}
     */
    FdRandomAccessFile(ParcelFileDescriptor pfd, String mode) throws IOException {
        this(pfd, pfd.getFileDescriptor(), 0, -1, mode);
    }

    /**
     * The part of the file that the descriptor is for, as an asset in an apk.
     * Read only. Closes the descriptor when closed.
     * <p>
     * A descriptor that does not declare its length is for a whole file:
     * AssetFileDescriptor refuses to start such a one anywhere but at 0.
     */
    FdRandomAccessFile(AssetFileDescriptor afd) throws IOException {
        this(afd, afd.getFileDescriptor(), afd.getStartOffset(), afd.getDeclaredLength(), "r");
    }

    private FdRandomAccessFile(Closeable owner, FileDescriptor fd, long start, long length,
            String mode) throws IOException {
        mOwner = owner;
        mFd = fd;
        mStart = start;
        mLength = length;
        mMode = mode;

        try {
            if (fd == null) {
                throw new IOException("Can't get FileDescriptor");
            }
            // Fails here on a pipe or a socket, which have no position
            seek(0);
        } catch (IOException e) {
            IOUtils.closeQuietly(owner);
            throw e;
        }
    }

    private static IOException rethrow(ErrnoException e) {
        return new IOException(e.getMessage(), e);
    }

    /** Checks a range of an array as RandomAccessFile does, also where nothing is asked for. */
    private static void checkRange(byte[] b, int off, int len) {
        if (off < 0 || len < 0 || off > b.length - len) {
            throw new ArrayIndexOutOfBoundsException("length=" + b.length
                    + "; regionStart=" + off + "; regionLength=" + len);
        }
    }

    /**
     * Does after a change what the mode asks for. A provider knows "rw" only,
     * and RandomAccessFile syncs by hand on Android as well.
     */
    private void sync() throws IOException {
        try {
            if ("rws".equals(mMode)) {
                Os.fsync(mFd);
            } else if ("rwd".equals(mMode)) {
                Os.fdatasync(mFd);
            }
        } catch (ErrnoException e) {
            throw rethrow(e);
        }
    }

    @Override
    public void close() throws IOException {
        mOwner.close();
    }

    @Override
    public long getFilePointer() throws IOException {
        try {
            return Os.lseek(mFd, 0, OsConstants.SEEK_CUR) - mStart;
        } catch (ErrnoException e) {
            throw rethrow(e);
        }
    }

    @Override
    public void seek(long pos) throws IOException {
        if (pos < 0) {
            throw new IOException("offset < 0: " + pos);
        }
        try {
            Os.lseek(mFd, mStart + pos, OsConstants.SEEK_SET);
        } catch (ErrnoException e) {
            throw rethrow(e);
        }
    }

    @Override
    public int skipBytes(int n) throws IOException {
        if (n <= 0) {
            return 0;
        }
        final long pos = getFilePointer();
        final long newPos = Math.min(pos + n, length());
        if (newPos <= pos) {
            return 0;
        }
        seek(newPos);
        return (int) (newPos - pos);
    }

    @Override
    public long length() throws IOException {
        if (mLength >= 0) {
            return mLength;
        }
        try {
            return Os.fstat(mFd).st_size;
        } catch (ErrnoException e) {
            throw rethrow(e);
        }
    }

    @Override
    public void setLength(long newLength) throws IOException {
        if (newLength < 0) {
            throw new IllegalArgumentException("newLength < 0");
        }
        if (mLength >= 0) {
            throw new IOException("Read only");
        }
        try {
            Os.ftruncate(mFd, newLength);
        } catch (ErrnoException e) {
            throw rethrow(e);
        }
        if (getFilePointer() > newLength) {
            seek(newLength);
        }
        sync();
    }

    @Override
    public void read(byte[] b) throws IOException {
        read(b, 0, b.length);
    }

    @Override
    public void read(byte[] b, int off, int len) throws IOException {
        checkRange(b, off, len);
        int done = 0;
        while (done < len) {
            long count = len - done;
            if (mLength >= 0) {
                // Stay inside the content
                count = Math.min(count, mLength - getFilePointer());
            }

            final int n;
            try {
                n = count > 0 ? Os.read(mFd, b, off + done, (int) count) : 0;
            } catch (ErrnoException e) {
                throw rethrow(e);
            }
            if (n <= 0) {
                throw new EOFException("End of the file after " + done + " of " + len + " bytes");
            }
            done += n;
        }
    }

    @Override
    public void write(byte[] b) throws IOException {
        write(b, 0, b.length);
    }

    @Override
    public void write(byte[] b, int off, int len) throws IOException {
        checkRange(b, off, len);
        if (mLength >= 0) {
            throw new IOException("Read only");
        }
        try {
            while (len > 0) {
                final int n = Os.write(mFd, b, off, len);
                off += n;
                len -= n;
            }
        } catch (ErrnoException e) {
            throw rethrow(e);
        }
        sync();
    }
}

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

import static com.hippo.unifile.TestFiles.LONG;
import static com.hippo.unifile.TestFiles.SHORT;
import static com.hippo.unifile.TestFiles.assertContent;
import static com.hippo.unifile.TestFiles.concat;
import static com.hippo.unifile.TestFiles.write;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.provider.DocumentsContract;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/**
 * The same call gives the same file content on every kind of {@link UniFile}
 * that can be written: writing over a file replaces it, appending appends.
 * <p>
 * The content uris are served by the providers of the test app, which hand
 * the mode to the platform's ParcelFileDescriptor.parseMode(). From Android
 * 10 on that no longer truncates for "w".
 */
@RunWith(Parameterized.class)
public class OverwriteTest {

    enum Kind {
        RAW_FILE(RawFile.class),
        TREE_DOCUMENT(TreeDocumentFile.class),
        SINGLE_DOCUMENT(SingleDocumentFile.class),
        CONTENT_URI(MediaFile.class);

        final Class<? extends UniFile> type;

        Kind(Class<? extends UniFile> type) {
            this.type = type;
        }
    }

    private static final String NAME = "overwrite";

    @Parameterized.Parameters(name = "{0}")
    public static Object[] kinds() {
        return Kind.values();
    }

    @Parameterized.Parameter
    public Kind kind;

    private File mBacking;
    private UniFile mFile;

    static UniFile create(Context context, Kind kind, File backing) throws IOException {
        final String name = backing.getName();
        switch (kind) {
            case RAW_FILE:
                return UniFile.fromFile(backing);
            case TREE_DOCUMENT:
                final UniFile tree = UniFile.fromUri(context, DocumentsContract.buildTreeDocumentUri(
                        TestDocumentsProvider.AUTHORITY, TestDocumentsProvider.ROOT_ID));
                assertNotNull(tree);
                return tree.createFile(name);
            case SINGLE_DOCUMENT:
                assertTrue(backing.createNewFile());
                return UniFile.fromUri(context, DocumentsContract.buildDocumentUri(
                        TestDocumentsProvider.AUTHORITY, TestDocumentsProvider.ROOT_ID + "/" + name));
            case CONTENT_URI:
                assertTrue(backing.createNewFile());
                return UniFile.fromUri(context, TestFileProvider.uriFor(name));
            default:
                throw new AssertionError(kind);
        }
    }

    @Before
    public void setUp() throws IOException {
        final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        TestProviders.reset();
        mBacking = new File(TestProviders.dir(context), NAME);
        mBacking.delete();
        mFile = create(context, kind, mBacking);
        assertNotNull(mFile);
        assertEquals(kind.type, mFile.getClass());
    }

    @After
    public void tearDown() {
        TestProviders.reset();
        mBacking.delete();
    }

    @Test
    public void openOutputStream_replacesLongerContent() throws IOException {
        write(mFile, LONG);
        assertContent(LONG, mFile);

        write(mFile, SHORT);
        assertContent(SHORT, mFile);
    }

    @Test
    public void openOutputStreamNoAppend_replacesLongerContent() throws IOException {
        write(mFile, LONG, false);
        assertContent(LONG, mFile);

        write(mFile, SHORT, false);
        assertContent(SHORT, mFile);
    }

    @Test
    public void openOutputStreamAppend_appends() throws IOException {
        write(mFile, LONG);
        write(mFile, SHORT, true);
        assertContent(concat(LONG, SHORT), mFile);

        write(mFile, SHORT, true);
        assertContent(concat(concat(LONG, SHORT), SHORT), mFile);
    }

    @Test
    public void randomAccessFileReadWrite_keepsTheRest() throws IOException {
        final byte[] expected = LONG.clone();
        System.arraycopy(SHORT, 0, expected, 0, SHORT.length);

        for (String mode : new String[] { "rw", "rws", "rwd" }) {
            write(mFile, LONG);

            final UniRandomAccessFile raf = mFile.createRandomAccessFile(mode);
            try {
                assertEquals(LONG.length, raf.length());
                raf.write(SHORT);
            } finally {
                raf.close();
            }
            assertContent(expected, mFile);
        }
    }

    @Test
    public void randomAccessFileRead_fillsTheArrayOrThrows() throws IOException {
        write(mFile, concat(LONG, SHORT));

        final UniRandomAccessFile raf = mFile.createRandomAccessFile("r");
        try {
            final byte[] first = new byte[LONG.length];
            raf.read(first);
            assertArrayEquals(LONG, first);

            final byte[] rest = new byte[SHORT.length + 2];
            raf.read(rest, 1, SHORT.length);
            assertArrayEquals(concat(concat(new byte[1], SHORT), new byte[1]), rest);

            // Nothing is left, and nothing is asked for
            raf.read(new byte[0]);
            try {
                raf.read(new byte[1]);
                fail();
            } catch (EOFException expected) {
                // As documented
            }

            // Less is left than asked for
            raf.seek(LONG.length);
            try {
                raf.read(new byte[SHORT.length + 1]);
                fail();
            } catch (EOFException expected) {
                // As documented
            }
        } finally {
            raf.close();
        }
    }

    @Test
    public void randomAccessFile_rangeOutsideTheArrayChangesNothing() throws IOException {
        write(mFile, LONG);

        final int[][] ranges = {
                { -1, 1 }, { 0, -1 }, { 0, 11 }, { 5, 6 }, { 11, 0 }, { -1, 0 },
                { 1, Integer.MAX_VALUE }, { Integer.MAX_VALUE, 1 },
        };
        final UniRandomAccessFile raf = mFile.createRandomAccessFile("rw");
        try {
            for (int[] range : ranges) {
                final String message = Arrays.toString(range);
                try {
                    raf.read(new byte[10], range[0], range[1]);
                    fail("read " + message);
                } catch (IndexOutOfBoundsException expected) {
                    // The same as java.io.RandomAccessFile
                }
                try {
                    raf.write(SHORT, range[0], range[1]);
                    fail("write " + message);
                } catch (IndexOutOfBoundsException expected) {
                    // The same as java.io.RandomAccessFile
                }
                assertEquals(message, 0, raf.getFilePointer());
            }

            // The end of the array is still a range
            raf.read(new byte[10], 10, 0);
            raf.write(SHORT, 10, 0);
        } finally {
            raf.close();
        }
        assertContent(LONG, mFile);
    }

    @Test
    public void randomAccessFileSetLength_cutsAndExtends() throws IOException {
        for (String mode : new String[] { "rw", "rws", "rwd" }) {
            write(mFile, LONG);

            final UniRandomAccessFile raf = mFile.createRandomAccessFile(mode);
            try {
                raf.seek(LONG.length);
                raf.setLength(50);
                assertEquals(50, raf.length());
                assertEquals(50, raf.getFilePointer());
                raf.setLength(60);
                assertEquals(60, raf.length());
                assertEquals(50, raf.getFilePointer());
            } finally {
                raf.close();
            }
            assertContent(concat(Arrays.copyOf(LONG, 50), new byte[10]), mFile);
        }
    }

    @Test
    public void randomAccessFile_modeItDoesNotHaveChangesNothing() throws IOException {
        write(mFile, LONG);

        // RandomAccessFile has "r", "rw", "rws" and "rwd". The rest are
        // modes of a content provider, where "wt" and "rwt" truncate.
        for (String mode : new String[] { "w", "wt", "wa", "rwt", "" }) {
            try {
                mFile.createRandomAccessFile(mode).close();
                fail("mode \"" + mode + "\" was accepted");
            } catch (IllegalArgumentException expected) {
                // The same as java.io.RandomAccessFile
            }
            assertContent(LONG, mFile);
        }
    }
}

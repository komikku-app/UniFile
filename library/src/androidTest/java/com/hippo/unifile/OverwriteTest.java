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
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.provider.DocumentsContract;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.File;
import java.io.IOException;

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
}

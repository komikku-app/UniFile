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
import static org.junit.Assume.assumeNotNull;

import android.content.Context;
import android.net.Uri;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.io.IOException;

/**
 * The files of the shared storage as an app gets them from the user: a
 * folder picked with ACTION_OPEN_DOCUMENT_TREE and a file made with
 * ACTION_CREATE_DOCUMENT, both served by com.android.externalstorage.documents.
 * <p>
 * The test operates the system picker. Where it can not, because the picker
 * has other buttons or another language, the tests are skipped.
 */
public class ExternalStorageTest {

    private static Uri sTree;
    private static Uri sDocument;
    private static int sCount;

    private Context mContext;

    @BeforeClass
    public static void pick() throws Exception {
        Picker.makeFolder();
        sTree = Picker.pickFolder();
        if (sTree != null) {
            sDocument = Picker.pickNewFile("picked");
        }
    }

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assumeNotNull(sTree);
    }

    private UniFile newTreeFile() {
        final UniFile tree = UniFile.fromUri(mContext, sTree);
        assertNotNull(tree);
        assertEquals(TreeDocumentFile.class, tree.getClass());
        assertEquals(Picker.EXTERNAL_STORAGE, tree.getUri().getAuthority());

        final UniFile file = tree.createFile("tree-" + (sCount++));
        assertNotNull(file);
        assertEquals(TreeDocumentFile.class, file.getClass());
        return file;
    }

    private UniFile pickedFile() {
        assumeNotNull(sDocument);
        final UniFile file = UniFile.fromUri(mContext, sDocument);
        assertNotNull(file);
        assertEquals(SingleDocumentFile.class, file.getClass());
        assertEquals(Picker.EXTERNAL_STORAGE, file.getUri().getAuthority());
        return file;
    }

    private UniFile newRawFile() {
        final File file = new File(mContext.getCacheDir(), "raw-" + (sCount++));
        file.delete();
        return UniFile.fromFile(file);
    }

    private static void assertReplacesLongerContent(UniFile file) throws IOException {
        write(file, LONG);
        assertContent(LONG, file);
        write(file, SHORT);
        assertContent(SHORT, file);

        write(file, LONG, false);
        assertContent(LONG, file);
        write(file, SHORT, false);
        assertContent(SHORT, file);
    }

    private static void assertAppends(UniFile file) throws IOException {
        write(file, LONG);
        write(file, SHORT, true);
        assertContent(concat(LONG, SHORT), file);
    }

    private static void assertRandomAccessKeepsTheRest(UniFile file) throws IOException {
        write(file, LONG);
        final UniRandomAccessFile raf = file.createRandomAccessFile("rw");
        try {
            raf.write(SHORT);
        } finally {
            raf.close();
        }
        final byte[] expected = LONG.clone();
        System.arraycopy(SHORT, 0, expected, 0, SHORT.length);
        assertContent(expected, file);
    }

    @Test
    public void rawFile_replacesLongerContent() throws IOException {
        assertReplacesLongerContent(newRawFile());
    }

    @Test
    public void fileOfPickedFolder_replacesLongerContent() throws IOException {
        assertReplacesLongerContent(newTreeFile());
    }

    @Test
    public void pickedFile_replacesLongerContent() throws IOException {
        assertReplacesLongerContent(pickedFile());
    }

    @Test
    public void rawFile_appends() throws IOException {
        assertAppends(newRawFile());
    }

    @Test
    public void fileOfPickedFolder_appends() throws IOException {
        assertAppends(newTreeFile());
    }

    @Test
    public void pickedFile_appends() throws IOException {
        assertAppends(pickedFile());
    }

    @Test
    public void rawFile_randomAccessKeepsTheRest() throws IOException {
        assertRandomAccessKeepsTheRest(newRawFile());
    }

    @Test
    public void fileOfPickedFolder_randomAccessKeepsTheRest() throws IOException {
        assertRandomAccessKeepsTheRest(newTreeFile());
    }

    @Test
    public void pickedFile_randomAccessKeepsTheRest() throws IOException {
        assertRandomAccessKeepsTheRest(pickedFile());
    }

    @Test
    public void createFile_onAnExistingFileKeepsItForTheNextWrite() throws IOException {
        // What a caller does to write a file again: createFile(), then openOutputStream()
        final UniFile tree = UniFile.fromUri(mContext, sTree);
        assertNotNull(tree);

        UniFile file = tree.createFile("again.xml");
        assertNotNull(file);
        write(file, LONG);

        file = tree.createFile("again.xml");
        assertNotNull(file);
        assertEquals("again.xml", file.getName());
        write(file, SHORT);
        assertContent(SHORT, file);

        final UniFile[] files = tree.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(UniFile dir, String filename) {
                return filename.startsWith("again");
            }
        });
        assertNotNull(files);
        assertEquals(1, files.length);
        assertTrue(file.delete());
    }

    @Test
    public void createFile_keepsTheNameItIsGiven() {
        final UniFile tree = UniFile.fromUri(mContext, sTree);
        assertNotNull(tree);
        final UniFile raw = UniFile.fromFile(mContext.getCacheDir());
        assertNotNull(raw);

        for (String name : CreateFileTest.NAMES) {
            CreateFileTest.assertKeepsName(raw, "raw-" + name);
            CreateFileTest.assertKeepsName(tree, "named-" + name);
        }
    }
}

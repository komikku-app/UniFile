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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.provider.DocumentsContract;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.util.Arrays;

/**
 * {@link UniFile#createFile(String)} gives a file of the name it is asked
 * for, also where a documents provider adds the extension of the mime type.
 */
public class CreateFileTest {

    /** Extensions that are the one of their mime type, that are not, that come twice, and none. */
    static final String[] NAMES = {
            "a.jpg", "b.jpeg", "c.JPG", "d.htm", "e.html", "f.xml", "g.png", "h.tar.gz",
            "i.unknownextension", "j", ".nomedia", "k.jpg.jpg", "l.jpeg.jpg", "m.jpg.jpeg", "n.png.jpg",
    };

    /** Creates the file, finds it again and removes it. */
    static void assertKeepsName(UniFile dir, String name) {
        final UniFile file = dir.createFile(name);
        assertNotNull(name, file);
        assertEquals(name, file.getName());

        final UniFile found = dir.findFile(name);
        assertNotNull(name, found);
        assertEquals(name, found.getName());

        // Asked again it is the same file, not a second one
        final UniFile again = dir.createFile(name);
        assertNotNull(name, again);
        assertEquals(file.getUri(), again.getUri());

        assertTrue(name, file.delete());
    }

    private Context mContext;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        TestProviders.reset();
        final File[] files = TestProviders.dir(mContext).listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
    }

    @Test
    public void rawFile_keepsTheNameItIsGiven() {
        final UniFile dir = UniFile.fromFile(TestProviders.dir(mContext));
        assertNotNull(dir);
        for (String name : NAMES) {
            assertKeepsName(dir, name);
        }
    }

    @Test
    public void treeDocument_keepsTheNameItIsGiven() {
        final UniFile dir = UniFile.fromUri(mContext, DocumentsContract.buildTreeDocumentUri(
                TestDocumentsProvider.AUTHORITY, TestDocumentsProvider.ROOT_ID));
        assertNotNull(dir);
        assertEquals(TreeDocumentFile.class, dir.getClass());
        for (String name : NAMES) {
            assertKeepsName(dir, name);
        }
    }

    @Test
    public void treeDocument_hasTheTypeOfItsExtension() {
        final UniFile dir = UniFile.fromUri(mContext, DocumentsContract.buildTreeDocumentUri(
                TestDocumentsProvider.AUTHORITY, TestDocumentsProvider.ROOT_ID));
        assertNotNull(dir);

        for (String name : new String[] { "a.jpg", "b.jpeg", "c.JPG", "d.jpg.jpg" }) {
            assertNotNull(name, dir.createFile(name));
        }
        assertEquals(Arrays.asList("image/jpeg", "image/jpeg", "image/jpeg", "image/jpeg"),
                TestProviders.sTypes);

        TestProviders.sTypes.clear();
        for (String name : new String[] { "e.unknownextension", "f", ".nomedia" }) {
            assertNotNull(name, dir.createFile(name));
        }
        assertEquals(Arrays.asList("application/octet-stream", "application/octet-stream",
                "application/octet-stream"), TestProviders.sTypes);
    }
}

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
import static org.junit.Assert.fail;

import android.content.Context;
import android.system.ErrnoException;

import androidx.test.platform.app.InstrumentationRegistry;

import com.hippo.unifile.OverwriteTest.Kind;
import com.hippo.unifile.TestProviders.Policy;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Arrays;

/**
 * What the classes over a content uri do with the answer of the provider:
 * a provider that does not know the mode "wt", and a provider that fails.
 */
@RunWith(Parameterized.class)
public class ProviderAnswerTest {

    private static final String NAME = "answer";

    @Parameterized.Parameters(name = "{0}")
    public static Object[] kinds() {
        return new Object[] { Kind.TREE_DOCUMENT, Kind.SINGLE_DOCUMENT, Kind.CONTENT_URI };
    }

    @Parameterized.Parameter
    public Kind kind;

    private File mBacking;
    private UniFile mFile;

    @Before
    public void setUp() throws IOException {
        final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        TestProviders.reset();
        mBacking = new File(TestProviders.dir(context), NAME);
        mBacking.delete();
        mFile = OverwriteTest.create(context, kind, mBacking);
        assertNotNull(mFile);
        assertEquals(kind.type, mFile.getClass());
        write(mFile, LONG);
        TestProviders.sModes.clear();
    }

    @After
    public void tearDown() {
        TestProviders.reset();
        mBacking.delete();
    }

    @Test
    public void overwrite_asksToTruncate() throws IOException {
        write(mFile, SHORT);
        assertEquals(Arrays.asList("wt"), TestProviders.sModes);

        TestProviders.sModes.clear();
        write(mFile, SHORT, false);
        assertEquals(Arrays.asList("wt"), TestProviders.sModes);
    }

    @Test
    public void append_asksToAppend() throws IOException {
        write(mFile, SHORT, true);
        assertEquals(Arrays.asList("wa"), TestProviders.sModes);
    }

    private void assertOverwritesWithoutWt(Policy policy) throws IOException {
        TestProviders.sPolicy = policy;

        write(mFile, SHORT);
        assertEquals(Arrays.asList("wt", "w"), TestProviders.sModes);
        assertContent(SHORT, mFile);

        write(mFile, LONG, false);
        write(mFile, SHORT, false);
        assertContent(SHORT, mFile);

        TestProviders.sModes.clear();
        write(mFile, SHORT, true);
        assertEquals(Arrays.asList("wa"), TestProviders.sModes);
        assertContent(concat(SHORT, SHORT), mFile);
    }

    @Test
    public void providerRefusingWtAsBadMode_isAskedForW() throws IOException {
        assertOverwritesWithoutWt(Policy.REFUSE_WT_ILLEGAL_ARGUMENT);
    }

    @Test
    public void providerRefusingWtAsMissingFile_isAskedForW() throws IOException {
        assertOverwritesWithoutWt(Policy.REFUSE_WT_FILE_NOT_FOUND);
    }

    @Test
    public void providerRefusingWtAndNotTruncatingForW_isTruncatedByHand() throws IOException {
        assertOverwritesWithoutWt(Policy.REFUSE_WT_NEVER_TRUNCATE);
    }

    @Test
    public void providerWhoseFileCanNotBeTruncated_isAFailure() throws IOException {
        TestProviders.sPolicy = Policy.REFUSE_WT_NOT_TRUNCATABLE;

        try {
            mFile.openOutputStream().close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof ErrnoException);
        }
        assertEquals(Arrays.asList("wt", "w"), TestProviders.sModes);

        TestProviders.reset();
        assertContent(LONG, mFile);
    }

    @Test
    public void providerWithAPipe_hasNothingToTruncate() throws IOException {
        TestProviders.sPolicy = Policy.REFUSE_WT_PIPE;

        mFile.openOutputStream().close();
        assertEquals(Arrays.asList("wt", "w"), TestProviders.sModes);
    }

    @Test
    public void randomAccessFileOfASynchronousMode_syncsEveryChange() throws IOException {
        TestProviders.sPolicy = Policy.NOT_SYNCABLE;

        UniRandomAccessFile raf = mFile.createRandomAccessFile("rw");
        try {
            raf.write(SHORT);
        } finally {
            raf.close();
        }

        for (String mode : new String[] { "rws", "rwd" }) {
            raf = mFile.createRandomAccessFile(mode);
            try {
                raf.write(SHORT);
                fail("\"" + mode + "\" did not sync");
            } catch (IOException e) {
                assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof ErrnoException);
            } finally {
                raf.close();
            }
        }
        assertEquals(Arrays.asList("rw", "rw", "rw"), TestProviders.sModes);
    }

    @Test
    public void missingPermission_isTheCause() {
        TestProviders.sPolicy = Policy.SECURITY_EXCEPTION;

        try {
            mFile.openOutputStream().close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof SecurityException);
        }
        // Asking again with another mode gets the same answer
        assertEquals(Arrays.asList("wt"), TestProviders.sModes);

        try {
            mFile.openOutputStream(true).close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof SecurityException);
        }

        try {
            mFile.openInputStream().close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof SecurityException);
        }

        try {
            mFile.createRandomAccessFile("rw").close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof SecurityException);
        }
    }

    @Test
    public void failureOfTheProvider_isTheCause() {
        TestProviders.sPolicy = Policy.FILE_NOT_FOUND;

        try {
            mFile.openOutputStream().close();
            fail();
        } catch (IOException e) {
            final Throwable cause = e.getCause();
            assertTrue(String.valueOf(cause), cause instanceof FileNotFoundException);
            assertTrue(cause.getMessage(), cause.getMessage().contains("Missing file"));
        }
        assertEquals(Arrays.asList("wt", "w"), TestProviders.sModes);

        try {
            mFile.openOutputStream(true).close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof FileNotFoundException);
        }

        try {
            mFile.openInputStream().close();
            fail();
        } catch (IOException e) {
            assertTrue(String.valueOf(e.getCause()), e.getCause() instanceof FileNotFoundException);
        }
    }
}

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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

import android.content.Context;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

/**
 * Random access to an asset. The asset is a part of the apk, the name of
 * the test asset ends in .jpg to have it stored without compression.
 */
public class AssetFileTest {

    /** assets/random-access.jpg: the bytes 0 to 255, four times. */
    private static byte[] expected() {
        final byte[] bytes = new byte[1024];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    @Test
    public void randomAccessFile_readsTheAssetAndNothingElse() throws IOException {
        final Context context = InstrumentationRegistry.getInstrumentation().getContext();
        final UniFile file = UniFile.fromAsset(context.getAssets(), "random-access.jpg");
        assertNotNull(file);
        final byte[] expected = expected();

        final UniRandomAccessFile raf = file.createRandomAccessFile("r");
        try {
            assertEquals(expected.length, raf.length());
            assertEquals(0, raf.getFilePointer());

            final byte[] all = new byte[expected.length];
            raf.read(all);
            assertArrayEquals(expected, all);
            assertEquals(expected.length, raf.getFilePointer());

            raf.seek(1000);
            final byte[] tail = new byte[24];
            raf.read(tail);
            assertArrayEquals(Arrays.copyOfRange(expected, 1000, 1024), tail);

            // The apk goes on here, the asset does not
            raf.seek(1000);
            final byte[] more = new byte[100];
            try {
                raf.read(more);
                fail();
            } catch (EOFException expectedFailure) {
                assertEquals(expected.length, raf.getFilePointer());
                assertArrayEquals(new byte[76], Arrays.copyOfRange(more, 24, 100));
            }

            raf.seek(10);
            assertEquals(1014, raf.skipBytes(5000));

            try {
                raf.write(new byte[1]);
                fail();
            } catch (IOException expectedFailure) {
                // Read only
            }
        } finally {
            raf.close();
        }

        for (String mode : new String[] { "rw", "rws", "rwd" }) {
            try {
                file.createRandomAccessFile(mode).close();
                fail(mode);
            } catch (IOException expectedFailure) {
                // Read only
            }
        }
        for (String mode : new String[] { "w", "wt", "rwt", "" }) {
            try {
                file.createRandomAccessFile(mode).close();
                fail(mode);
            } catch (IllegalArgumentException expectedFailure) {
                // The same as every other UniFile
            }
        }
    }
}

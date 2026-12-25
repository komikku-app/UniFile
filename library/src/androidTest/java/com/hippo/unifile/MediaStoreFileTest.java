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
import static com.hippo.unifile.TestFiles.assertBytes;
import static com.hippo.unifile.TestFiles.concat;
import static com.hippo.unifile.TestFiles.write;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;

/**
 * A file of MediaStore, which UniFile wraps in {@link MediaFile}. Only the
 * bytes are compared: MediaStore fills the size of a row in when it scans.
 */
public class MediaStoreFileTest {

    private Context mContext;
    private Uri mUri;
    private UniFile mFile;

    @Before
    public void setUp() throws IOException {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();

        final ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, "unifile-test-" + System.nanoTime() + ".jpg");
        values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Below Android 10 the provider asks for the permission
            Picker.shell("pm grant " + mContext.getPackageName()
                    + " android.permission.WRITE_EXTERNAL_STORAGE");
        }
        mUri = mContext.getContentResolver().insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        assertNotNull(mUri);

        mFile = UniFile.fromUri(mContext, mUri);
        assertNotNull(mFile);
        assertEquals(MediaFile.class, mFile.getClass());
    }

    @After
    public void tearDown() {
        if (mUri != null) {
            mContext.getContentResolver().delete(mUri, null, null);
        }
    }

    @Test
    public void openOutputStream_replacesLongerContent() throws IOException {
        write(mFile, LONG);
        assertBytes(LONG, mFile);
        write(mFile, SHORT);
        assertBytes(SHORT, mFile);

        write(mFile, LONG, false);
        assertBytes(LONG, mFile);
        write(mFile, SHORT, false);
        assertBytes(SHORT, mFile);
    }

    @Test
    public void openOutputStreamAppend_appends() throws IOException {
        write(mFile, LONG);
        write(mFile, SHORT, true);
        assertBytes(concat(LONG, SHORT), mFile);
    }
}

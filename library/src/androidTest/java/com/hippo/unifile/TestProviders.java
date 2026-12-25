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
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What {@link TestDocumentsProvider} and {@link TestFileProvider} share:
 * the directory they serve, the modes they were asked for,
 * and how they answer a mode.
 */
final class TestProviders {
    private TestProviders() {}

    /** How a test provider answers the mode it is asked to open a file with. */
    enum Policy {
        /** What the platform does: {@link ParcelFileDescriptor#parseMode(String)}. */
        PLATFORM,
        /** A provider that parses modes by hand and does not know "wt". */
        REFUSE_WT_ILLEGAL_ARGUMENT,
        /** The same, but it answers with the exception a missing file gets. */
        REFUSE_WT_FILE_NOT_FOUND,
        /** A provider that knows "w" only and never truncates. */
        REFUSE_WT_NEVER_TRUNCATE,
        /** The same, and its descriptor can not be truncated either. */
        REFUSE_WT_NOT_TRUNCATABLE,
        /** A provider that takes the content through a pipe and does not know "wt". */
        REFUSE_WT_PIPE,
        /** A file that can be written but not synced: /dev/null. */
        NOT_SYNCABLE,
        /** The caller holds no permission. */
        SECURITY_EXCEPTION,
        /** Nothing can be opened. */
        FILE_NOT_FOUND
    }

    static volatile Policy sPolicy = Policy.PLATFORM;

    /** Every mode the providers were asked for, in order. */
    static final List<String> sModes = Collections.synchronizedList(new ArrayList<String>());

    /** The type of every document that was created, in order. */
    static final List<String> sTypes = Collections.synchronizedList(new ArrayList<String>());

    static void reset() {
        sPolicy = Policy.PLATFORM;
        sModes.clear();
        sTypes.clear();
    }

    static File dir(Context context) {
        File dir = new File(context.getCacheDir(), "unifile-test-providers");
        dir.mkdirs();
        return dir;
    }

    static ParcelFileDescriptor open(File file, String mode) throws FileNotFoundException {
        sModes.add(mode);

        final boolean truncating = mode.indexOf('t') != -1;
        switch (sPolicy) {
            case REFUSE_WT_ILLEGAL_ARGUMENT:
                if (truncating) {
                    throw new IllegalArgumentException("Bad mode: " + mode);
                }
                break;
            case REFUSE_WT_FILE_NOT_FOUND:
                if (truncating) {
                    throw new FileNotFoundException("Unsupported mode: " + mode);
                }
                break;
            case REFUSE_WT_NEVER_TRUNCATE:
                if (truncating) {
                    throw new UnsupportedOperationException("Unsupported mode: " + mode);
                }
                if ("w".equals(mode)) {
                    return ParcelFileDescriptor.open(file,
                            ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE);
                }
                break;
            case REFUSE_WT_NOT_TRUNCATABLE:
                if (truncating) {
                    throw new UnsupportedOperationException("Unsupported mode: " + mode);
                }
                // ftruncate() fails on a descriptor that is not open for writing
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            case REFUSE_WT_PIPE:
                if (truncating) {
                    throw new UnsupportedOperationException("Unsupported mode: " + mode);
                }
                try {
                    final ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                    pipe[0].close();
                    return pipe[1];
                } catch (IOException e) {
                    throw new FileNotFoundException("Failed to open a pipe: " + e);
                }
            case NOT_SYNCABLE:
                return ParcelFileDescriptor.open(new File("/dev/null"),
                        ParcelFileDescriptor.parseMode(mode));
            case SECURITY_EXCEPTION:
                throw new SecurityException("Permission Denial: opening " + file.getName());
            case FILE_NOT_FOUND:
                throw new FileNotFoundException("Missing file " + file.getName());
            case PLATFORM:
            default:
                break;
        }

        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
    }
}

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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/** Reads, writes and compares the content of a {@link UniFile}. */
final class TestFiles {
    private TestFiles() {}

    /** The longer content, written first. */
    static final byte[] LONG = bytes(100, 'a');
    /** The shorter content, written over {@link #LONG}. */
    static final byte[] SHORT = bytes(10, 'b');

    static byte[] bytes(int count, char value) {
        final byte[] bytes = new byte[count];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    static byte[] concat(byte[] first, byte[] second) {
        final byte[] bytes = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, bytes, first.length, second.length);
        return bytes;
    }

    /** Writes through {@link UniFile#openOutputStream()}. */
    static void write(UniFile file, byte[] content) throws IOException {
        final OutputStream os = file.openOutputStream();
        try {
            os.write(content);
        } finally {
            os.close();
        }
    }

    /** Writes through {@link UniFile#openOutputStream(boolean)}. */
    static void write(UniFile file, byte[] content, boolean append) throws IOException {
        final OutputStream os = file.openOutputStream(append);
        try {
            os.write(content);
        } finally {
            os.close();
        }
    }

    static byte[] read(UniFile file) throws IOException {
        final InputStream is = file.openInputStream();
        try {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[4096];
            int n;
            while ((n = is.read(buffer)) != -1) {
                bytes.write(buffer, 0, n);
            }
            return bytes.toByteArray();
        } finally {
            is.close();
        }
    }

    /** The file holds exactly {@code expected}. */
    static void assertBytes(byte[] expected, UniFile file) throws IOException {
        final byte[] actual = read(file);
        assertEquals("bytes in the file", expected.length, actual.length);
        assertArrayEquals(expected, actual);
    }

    /** The file holds exactly {@code expected}, and says so in its length. */
    static void assertContent(byte[] expected, UniFile file) throws IOException {
        assertBytes(expected, file);
        assertEquals("UniFile.length()", expected.length, file.length());
    }
}

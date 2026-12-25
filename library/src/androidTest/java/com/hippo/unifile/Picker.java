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

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Picks a folder or a new file of the shared storage with the system picker,
 * as a user does. The buttons are found by their English text.
 */
final class Picker {
    private Picker() {}

    static final String EXTERNAL_STORAGE = "com.android.externalstorage.documents";

    /** The folder of the shared storage the tests work in, below Documents. */
    static final String FOLDER = "unifile-test";

    private static final long TIMEOUT = 30000;

    private static final Pattern CONFIRM_TREE =
            Pattern.compile("use this folder|select|allow access to .*", Pattern.CASE_INSENSITIVE);
    private static final Pattern CONFIRM_FILE = Pattern.compile("save", Pattern.CASE_INSENSITIVE);
    private static final Pattern ALLOW = Pattern.compile("allow|ok", Pattern.CASE_INSENSITIVE);

    static String shell(String command) throws IOException {
        final ParcelFileDescriptor pfd = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().executeShellCommand(command);
        final InputStream is = new FileInputStream(pfd.getFileDescriptor());
        try {
            final StringBuilder output = new StringBuilder();
            final byte[] buffer = new byte[4096];
            int n;
            while ((n = is.read(buffer)) != -1) {
                output.append(new String(buffer, 0, n));
            }
            return output.toString();
        } finally {
            is.close();
            pfd.close();
        }
    }

    /** The folder of the tests as a document of the external storage provider. */
    static Uri folderDocument() {
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE, "primary:Documents/" + FOLDER);
    }

    /** Removes what an earlier run left and makes the empty folder. */
    static void makeFolder() throws IOException {
        shell("rm -rf /sdcard/Documents/" + FOLDER);
        shell("mkdir -p /sdcard/Documents/" + FOLDER);
    }

    /**
     * Picks the folder of the tests with ACTION_OPEN_DOCUMENT_TREE.
     *
     * @return the tree uri, or {@code null} if the picker could not be operated
     */
    static Uri pickFolder() throws Exception {
        final Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        picker.putExtra(DocumentsContract.EXTRA_INITIAL_URI, folderDocument());
        return pick(picker, CONFIRM_TREE, true);
    }

    /**
     * Makes a file in the folder of the tests with ACTION_CREATE_DOCUMENT.
     *
     * @return the document uri, or {@code null} if the picker could not be operated
     */
    static Uri pickNewFile(String name) throws Exception {
        final Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("application/octet-stream");
        picker.putExtra(Intent.EXTRA_TITLE, name);
        picker.putExtra(DocumentsContract.EXTRA_INITIAL_URI, folderDocument());
        return pick(picker, CONFIRM_FILE, false);
    }

    /** Waits for a view, and tells a slow emulator to wait for an app that is not responding. */
    private static UiObject2 waitFor(UiDevice device, BySelector selector) {
        final long end = SystemClock.uptimeMillis() + TIMEOUT;
        do {
            final UiObject2 object = device.wait(Until.findObject(selector), 2000);
            if (object != null) {
                return object;
            }
            final UiObject2 wait = device.findObject(By.res("android:id/aerr_wait"));
            if (wait != null) {
                wait.click();
            }
        } while (SystemClock.uptimeMillis() < end);
        return null;
    }

    /**
     * Clicks the button with the text. The picker of Android 11 reports its
     * bottom bar without bounds, so there is no point to tap.
     */
    private static void click(Pattern text) {
        final AccessibilityNodeInfo root = InstrumentationRegistry.getInstrumentation()
                .getUiAutomation().getRootInActiveWindow();
        final AccessibilityNodeInfo button = find(root, text);
        if (button != null) {
            button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, Pattern text) {
        if (node == null) {
            return null;
        }
        if (node.isClickable() && node.isEnabled() && node.getText() != null
                && text.matcher(node.getText()).matches()) {
            return node;
        }
        for (int i = 0, n = node.getChildCount(); i < n; i++) {
            final AccessibilityNodeInfo found = find(node.getChild(i), text);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Uri pick(Intent picker, Pattern confirm, boolean dialog) throws Exception {
        final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        final Context context = instrumentation.getTargetContext();
        final UiDevice device = UiDevice.getInstance(instrumentation);
        device.wakeUp();

        PickerActivity.sResult = null;
        PickerActivity.sLatch = new CountDownLatch(1);
        context.startActivity(new Intent(context, PickerActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(PickerActivity.EXTRA_PICKER_INTENT, picker));

        if (waitFor(device, By.text(confirm).clickable(true).enabled(true)) != null) {
            click(confirm);
            if (dialog && waitFor(device, By.text(ALLOW).clickable(true)) != null) {
                click(ALLOW);
            }
        }

        if (!PickerActivity.sLatch.await(TIMEOUT, TimeUnit.MILLISECONDS)) {
            // Leave the picker
            device.pressBack();
            device.pressBack();
            PickerActivity.sLatch.await(TIMEOUT / 3, TimeUnit.MILLISECONDS);
        }
        return PickerActivity.sResult;
    }
}

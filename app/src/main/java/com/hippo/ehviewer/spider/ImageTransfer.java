package com.hippo.ehviewer.spider;

import com.hippo.io.AbortableOutputStreamPipe;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class ImageTransfer {
    interface Destination {
        AbortableOutputStreamPipe open();
    }

    interface Progress {
        void onBytes(long received, int count);
    }

    private ImageTransfer() {}

    /** Throw for retryable input failures. A storage failure or interruption stops this page. */
    static boolean write(InputStream input, long length, Destination destination, Progress progress)
            throws IOException {
        if (Thread.currentThread().isInterrupted()) return false;
        byte[] buffer = new byte[8192];
        int count = input.read(buffer);
        if (count < 0) throw new IOException("Empty image");
        AbortableOutputStreamPipe pipe = destination.open();
        if (pipe == null) return false;
        boolean complete = false;
        try {
            OutputStream output;
            try {
                pipe.obtain();
                output = pipe.open();
            } catch (IOException e) {
                return false;
            }
            long received = 0;
            boolean binary = false;
            while (count >= 0) {
                if (Thread.currentThread().isInterrupted()) return false;
                if (!binary) {
                    for (int i = 0; i < count; i++) {
                        if ((buffer[i] & 0xff) > 126) {
                            binary = true;
                            break;
                        }
                    }
                }
                try {
                    output.write(buffer, 0, count);
                } catch (IOException e) {
                    return false;
                }
                received += count;
                progress.onBytes(received, count);
                count = input.read(buffer);
            }
            if (Thread.currentThread().isInterrupted()) return false;
            if (!binary || (length >= 0 && received != length)) throw new IOException("Invalid image data");
            try {
                output.flush();
            } catch (IOException e) {
                return false;
            }
            complete = true;
            return true;
        } finally {
            try {
                if (complete) pipe.close();
                else pipe.abort();
            } finally {
                pipe.release();
            }
        }
    }
}

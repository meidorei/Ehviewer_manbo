package com.hippo.io;

import com.hippo.streampipe.OutputStreamPipe;

/** Call abort instead of close to discard an incomplete page, then release the pipe. */
public interface AbortableOutputStreamPipe extends OutputStreamPipe {
    void abort();
}

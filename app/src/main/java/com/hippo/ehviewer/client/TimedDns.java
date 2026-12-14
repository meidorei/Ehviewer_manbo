package com.hippo.ehviewer.client;

import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import okhttp3.Dns;

/** A system lookup may outlive cancellation. Bound both the workers and the waiting queue. */
final class TimedDns {
    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(
            4, 4, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32), runnable -> {
                Thread thread = new Thread(runnable, "EhHosts-dns");
                thread.setDaemon(true);
                return thread;
            });

    static {
        EXECUTOR.allowCoreThreadTimeOut(true);
    }

    private TimedDns() {}

    static List<InetAddress> lookup(Dns dns, String host, long timeoutMillis) throws UnknownHostException {
        FutureTask<List<InetAddress>> request = new FutureTask<>(() -> dns.lookup(host));
        try {
            EXECUTOR.execute(request);
            return request.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            throw failure("DNS is busy", e);
        } catch (TimeoutException e) {
            throw failure("DNS lookup timed out", new SocketTimeoutException("DNS timeout"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failure("DNS lookup interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof UnknownHostException original) throw original;
            if (e.getCause() instanceof Error fatal) throw fatal;
            throw failure("DNS lookup failed", e.getCause());
        } finally {
            if (!request.isDone()) {
                request.cancel(true);
                EXECUTOR.remove(request);
            }
        }
    }

    private static UnknownHostException failure(String message, Throwable cause) {
        UnknownHostException error = new UnknownHostException(message);
        error.initCause(cause);
        return error;
    }
}

/*
 * Copyright 2016 Hippo Seven
 *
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

package com.hippo.ehviewer.spider;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.os.AsyncTask;
import android.os.Process;
import android.text.TextUtils;
import android.util.Log;
import android.util.SparseArray;
import android.webkit.MimeTypeMap;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import com.hippo.beerbelly.SimpleDiskCache;
import com.hippo.ehviewer.Analytics;
import com.hippo.ehviewer.EhApplication;
import com.hippo.ehviewer.GetText;
import com.hippo.ehviewer.R;
import com.hippo.ehviewer.Settings;
import com.hippo.ehviewer.client.EhEngine;
import com.hippo.ehviewer.client.EhImageRequest;
import com.hippo.ehviewer.client.EhRequestBuilder;
import com.hippo.ehviewer.client.EhUrl;
import com.hippo.ehviewer.client.data.GalleryInfo;
import com.hippo.ehviewer.client.data.PreviewSet;
import com.hippo.ehviewer.client.exception.ParseException;
import com.hippo.ehviewer.client.parser.GalleryDetailParser;
import com.hippo.ehviewer.client.parser.GalleryMultiPageViewerParser;
import com.hippo.ehviewer.client.parser.GalleryPageApiParser;
import com.hippo.ehviewer.client.parser.GalleryPageParser;
import com.hippo.ehviewer.client.parser.GalleryPageUrlParser;
import com.hippo.ehviewer.gallery.GalleryProvider2;
import com.hippo.lib.glgallery.GalleryPageView;
import com.hippo.lib.glgallery.GalleryProvider;
import com.hippo.lib.image.Image;
//import com.hippo.lib.image.Image1;
import com.hippo.streampipe.InputStreamPipe;
import com.hippo.streampipe.OutputStreamPipe;
import com.hippo.unifile.UniFile;
import com.hippo.util.ExceptionUtils;
import com.hippo.util.IoThreadPoolExecutor;
import com.hippo.lib.yorozuya.IOUtils;
import com.hippo.lib.yorozuya.MathUtils;
import com.hippo.lib.yorozuya.OSUtils;
import com.hippo.lib.yorozuya.StringUtils;
import com.hippo.lib.yorozuya.Utilities;
import com.hippo.lib.yorozuya.collect.SparseJLArray;
import com.hippo.lib.yorozuya.thread.PriorityThread;
import com.hippo.lib.yorozuya.thread.PriorityThreadFactory;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class SpiderQueen implements Runnable {

    public static final int MODE_READ = 0;
    public static final int MODE_DOWNLOAD = 1;
    public static final int STATE_NONE = 0;
    public static final int STATE_DOWNLOADING = 1;
    public static final int STATE_FINISHED = 2;
    public static final int STATE_FAILED = 3;
    public static final int DECODE_THREAD_NUM = 2;
    public static final String SPIDER_INFO_FILENAME = ".ehviewer";

    public static final String SPIDER_INFO_BACKUP_DIR = "backupDir";
    private static final String TAG = SpiderQueen.class.getSimpleName();
    private static final AtomicInteger sIdGenerator = new AtomicInteger();
    private static final boolean DEBUG_LOG = false;
    private static final String[] URL_509_SUFFIX_ARRAY = {
            "/509.gif",
            "/509s.gif"
    };
    private static final SparseJLArray<SpiderQueen> sQueenMap = new SparseJLArray<>();
    @NonNull
    private final OkHttpClient mHttpClient;
    @NonNull
    private final OkHttpClient mHttpImageClient;
    @NonNull
    private final SimpleDiskCache mSpiderInfoCache;
    @NonNull
    private final GalleryInfo mGalleryInfo;
    @NonNull
    private final SpiderDen mSpiderDen;
    private final Thread[] mDecodeThreadArray = new Thread[DECODE_THREAD_NUM];
    private final int[] mDecodeIndexArray = new int[DECODE_THREAD_NUM];
    private final Queue<Integer> mDecodeRequestQueue = new LinkedList<>();
    private final Object mWorkerLock = new Object();
    private final Object mPTokenLock = new Object();
    private final AtomicReference<SpiderInfo> mSpiderInfo = new AtomicReference<>();
    private final LinkedBlockingQueue<Integer> mRequestPTokenQueue = new LinkedBlockingQueue<>();
    private boolean mTriedMultiPageViewer; // Queen thread only
    private final Object mPageStateLock = new Object();
    // Store request page. The index may be invalid
    private final Queue<Integer> mRequestPageQueue = new LinkedList<>();
    // Store preload page. The index may be invalid
    private final Queue<Integer> mRequestPageQueue2 = new LinkedList<>();
    // Store force request page. The index may be invalid
    private final Queue<Integer> mForceRequestPageQueue = new LinkedList<>();
    private final AtomicInteger mDownloadedPages = new AtomicInteger(0);
    private final AtomicInteger mFinishedPages = new AtomicInteger(0);
    private final Object showKeyLock = new Object();
    // Store page error
    private final ConcurrentHashMap<Integer, String> mPageErrorMap = new ConcurrentHashMap<>();
    // Store page download percent
    private final ConcurrentHashMap<Integer, Float> mPagePercentMap = new ConcurrentHashMap<>();
    private final List<OnSpiderListener> mSpiderListeners = new ArrayList<>();
    private final int mWorkerMaxCount;
    private final int mPreloadNumber;
    private final int mDownloadDelay;
    private final Object mPageRequestLock = new Object();
    private long mNextPageRequestTime;
    private int mReadReference = 0;
    private int mDownloadReference = 0;
    // It mQueenThread is null, failed or stopped
    @Nullable
    private volatile Thread mQueenThread;
    private ThreadPoolExecutor mWorkerPoolExecutor;
    private int mWorkerCount;
    private volatile int[] mPageStateArray;
    // For download, when it go to mPageStateArray.size(), done
    private volatile int mDownloadPage = -1;
    private String mShowKey; // Guarded by showKeyLock

    private SpiderQueen(EhApplication application, @NonNull GalleryInfo galleryInfo) {
        mHttpClient = EhApplication.getOkHttpClient(application);
        mHttpImageClient = EhApplication.getImageOkHttpClient(application);
        mSpiderInfoCache = EhApplication.getSpiderInfoCache(application);
        mGalleryInfo = galleryInfo;
        mSpiderDen = new SpiderDen(mGalleryInfo);

        mWorkerMaxCount = MathUtils.clamp(Settings.getMultiThreadDownload(), 1, 10);
        mPreloadNumber = MathUtils.clamp(Settings.getPreloadImage(), 0, 100);

        for (int i = 0; i < DECODE_THREAD_NUM; i++) {
            mDecodeIndexArray[i] = GalleryPageView.INVALID_INDEX;
        }

        mWorkerPoolExecutor = new ThreadPoolExecutor(mWorkerMaxCount, mWorkerMaxCount,
                0, TimeUnit.SECONDS, new LinkedBlockingDeque<>(),
                new PriorityThreadFactory(SpiderWorker.class.getSimpleName(), Process.THREAD_PRIORITY_BACKGROUND));
        mDownloadDelay = Settings.getDownloadDelay();
    }

    @UiThread
    public static SpiderQueen obtainSpiderQueen(@NonNull Context context,
                                                @NonNull GalleryInfo galleryInfo, @Mode int mode) {
        OSUtils.checkMainLoop();

        SpiderQueen queen = sQueenMap.get(galleryInfo.gid);
        if (queen == null) {
            EhApplication application = (EhApplication) context.getApplicationContext();
            queen = new SpiderQueen(application, galleryInfo);
            sQueenMap.put(galleryInfo.gid, queen);
            // Set mode
            queen.setMode(mode);
            queen.start();
        } else {
            // Set mode
            queen.setMode(mode);
        }
        return queen;
    }

    /**
     * Reset the in-memory reading progress for an existing gallery reader.
     * The caller runs on the main thread, alongside the queen map lifecycle.
     */
    @UiThread
    public static void resetReadingProgress(long gid) {
        SpiderQueen queen = sQueenMap.get(gid);
        if (queen == null) {
            return;
        }
        SpiderInfo spiderInfo = queen.mSpiderInfo.get();
        if (spiderInfo != null) {
            spiderInfo.startPage = 0;
        }
    }

//    @UiThread
//    public static int findStartPage(@NonNull Context context, @NonNull GalleryInfo galleryInfo) {
//        Log.e("StartTime",System.currentTimeMillis()+"");
//        SpiderInfo fromDownload = SpiderInfo.getSpiderInfo(galleryInfo);
//        SpiderInfo fromCache = readSpiderInfoFromCache(context, galleryInfo.gid);
//
//        int startPage = 0;
//        if (isValidSpiderInfo(fromDownload, galleryInfo)) {
//            startPage = fromDownload.startPage;
//        }
//        if (isValidSpiderInfo(fromCache, galleryInfo)) {
//            startPage = Math.max(startPage, fromCache.startPage);
//        }
//        Log.e("EndTime",System.currentTimeMillis()+"");
//        return startPage;
//    }

    public static int findStartPage(@NonNull Context context, @NonNull GalleryInfo galleryInfo) {
        Log.e("StartTime",System.currentTimeMillis()+"");
        SpiderInfo spiderInfo = null;
        SimpleDiskCache msic;
        EhApplication application = (EhApplication) context.getApplicationContext();
        msic = EhApplication.getSpiderInfoCache(application);
        InputStreamPipe pipe = msic.getInputStreamPipe(Long.toString(galleryInfo.gid));
        if (null != pipe) {
            try {
                pipe.obtain();
                spiderInfo = SpiderInfo.read(pipe.open());
            } catch (IOException ignore) {
                // Ignore
//                Crashes.trackError(ignore);
            } finally {
                pipe.close();
                pipe.release();
            }
        }

        int startPage = 0;
        if (spiderInfo != null) {
            startPage = spiderInfo.startPage;
        }
        Log.e("EndTime",System.currentTimeMillis()+"");
        return startPage;
    }

    @Nullable
    private static SpiderInfo readSpiderInfoFromCache(@NonNull Context context, long gid) {
        EhApplication application = (EhApplication) context.getApplicationContext();
        SimpleDiskCache cache = EhApplication.getSpiderInfoCache(application);
        InputStreamPipe pipe = cache.getInputStreamPipe(Long.toString(gid));
        if (pipe == null) {
            return null;
        }
        try {
            pipe.obtain();
            return SpiderInfo.read(pipe.open());
        } catch (IOException ignore) {
            return null;
        } finally {
            pipe.close();
            pipe.release();
        }
    }

    private static boolean isValidSpiderInfo(@Nullable SpiderInfo spiderInfo,
            @NonNull GalleryInfo galleryInfo) {
        return spiderInfo != null && spiderInfo.gid == galleryInfo.gid
                && TextUtils.equals(spiderInfo.token, galleryInfo.token);
    }

    @UiThread
    public static void releaseSpiderQueen(@NonNull SpiderQueen queen, @Mode int mode) {
        OSUtils.checkMainLoop();

        // Clear mode
        queen.clearMode(mode);

        if (queen.mReadReference == 0 && queen.mDownloadReference == 0) {
            // Stop and remove if there is no reference
            queen.stop();
            sQueenMap.remove(queen.mGalleryInfo.gid);
        }
    }

    public static boolean contain(int[] array, int value) {
        for (int v : array) {
            if (v == value) {
                return true;
            }
        }
        return false;
    }

    public void addOnSpiderListener(OnSpiderListener listener) {
        synchronized (mSpiderListeners) {
            mSpiderListeners.add(listener);
        }
    }

    public void removeOnSpiderListener(OnSpiderListener listener) {
        synchronized (mSpiderListeners) {
            mSpiderListeners.remove(listener);
        }
    }

    private void notifyGetPages(int pages) {
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onGetPages(pages);
            }
        }
    }

    private void notifyGet509(int index) {
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onGet509(index);
            }
        }
    }

    private void notifyPageDownload(int index, long contentLength, long receivedSize, int bytesRead) {
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onPageDownload(index, contentLength, receivedSize, bytesRead);
            }
        }
    }

    private void notifyPageSuccess(int index) {
        int size = -1;
        int[] temp = mPageStateArray;
        if (temp != null) {
            size = temp.length;
        }
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onPageSuccess(index, mFinishedPages.get(), mDownloadedPages.get(), size);
            }
        }
    }

    private void notifyPageFailure(int index, String error) {
        int size = -1;
        int[] temp = mPageStateArray;
        if (temp != null) {
            size = temp.length;
        }
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onPageFailure(index, error, mFinishedPages.get(), mDownloadedPages.get(), size);
            }
        }
    }

    private void notifyFinish() {
        int size = -1;
        int[] temp = mPageStateArray;
        if (temp != null) {
            size = temp.length;
        }
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onFinish(mFinishedPages.get(), mDownloadedPages.get(), size);
            }
        }
    }

    private void notifyGetImageSuccess(int index, Image image) {
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onGetImageSuccess(index, image);
            }
        }
    }

    private void notifyGetImageFailure(int index, String error) {
        if (error == null) {
            error = GetText.getString(R.string.error_unknown);
        }
        synchronized (mSpiderListeners) {
            for (OnSpiderListener listener : mSpiderListeners) {
                listener.onGetImageFailure(index, error);
            }
        }
    }

    private void updateMode() {
        int mode;
        if (mDownloadReference > 0) {
            mode = MODE_DOWNLOAD;
        } else {
            mode = MODE_READ;
        }

        mSpiderDen.setMode(mode);

        // Update download page
        boolean intoDownloadMode = false;
        synchronized (mRequestPageQueue) {
            if (mode == MODE_DOWNLOAD) {
                if (mDownloadPage < 0) {
                    mDownloadPage = 0;
                    intoDownloadMode = true;
                }
            } else {
                mDownloadPage = -1;
            }
        }

        if (intoDownloadMode && mPageStateArray != null) {
            // Clear download state
            synchronized (mPageStateLock) {
                int[] temp = mPageStateArray;
                for (int i = 0, n = temp.length; i < n; i++) {
                    int oldState = temp[i];
                    if (STATE_DOWNLOADING != oldState) {
                        temp[i] = STATE_NONE;
                    }
                }
                mDownloadedPages.lazySet(0);
                mFinishedPages.lazySet(0);
                mPageErrorMap.clear();
                mPagePercentMap.clear();
            }
            // Ensure download workers
            ensureWorkers();
        }
    }

    private void setMode(@Mode int mode) {
        switch (mode) {
            case MODE_READ:
                mReadReference++;
                break;
            case MODE_DOWNLOAD:
                mDownloadReference++;
                break;
        }

        if (mDownloadReference > 1) {
            throw new IllegalStateException("mDownloadReference can't more than 0");
        }

        updateMode();
    }

    private void clearMode(@Mode int mode) {
        switch (mode) {
            case MODE_READ:
                mReadReference--;
                break;
            case MODE_DOWNLOAD:
                mDownloadReference--;
                break;
        }

        if (mReadReference < 0 || mDownloadReference < 0) {
            throw new IllegalStateException("Mode reference < 0");
        }

        updateMode();
    }

    private void start() {
        Thread queenThread = new PriorityThread(this, TAG + '-' + sIdGenerator.incrementAndGet(),
                Process.THREAD_PRIORITY_BACKGROUND);
        mQueenThread = queenThread;
        queenThread.start();
    }

    private void stop() {
        Thread queenThread = mQueenThread;
        if (queenThread != null) {
            queenThread.interrupt();
            mQueenThread = null;
        }
    }

    public int size() {
        if (mQueenThread == null) {
            return GalleryProvider.STATE_ERROR;
        } else if (mPageStateArray == null) {
            return GalleryProvider.STATE_WAIT;
        } else {
            return mPageStateArray.length;
        }
    }

    public String getError() {
        if (mQueenThread == null) {
            return "Error";
        } else {
            return null;
        }
    }

    public Object forceRequest(int index) {
        return request(index, true, true, false);
    }

    public Object request(int index) {
        return request(index, true, false, true);
    }

    private int getPageState(int index) {
        synchronized (mPageStateLock) {
            if (mPageStateArray != null && index >= 0 && index < mPageStateArray.length) {
                return mPageStateArray[index];
            } else {
                return STATE_NONE;
            }
        }
    }

    private void tryToEnsureWorkers() {
        boolean startWorkers = false;
        synchronized (mRequestPageQueue) {
            if (mPageStateArray != null &&
                    (!mForceRequestPageQueue.isEmpty() ||
                            !mRequestPageQueue.isEmpty() ||
                            !mRequestPageQueue2.isEmpty() ||
                            mDownloadPage >= 0 && mDownloadPage < mPageStateArray.length)) {
                startWorkers = true;
            }
        }

        if (startWorkers) {
            ensureWorkers();
        }
    }

    public void cancelRequest(int index) {
        if (mQueenThread == null) {
            return;
        }

        synchronized (mRequestPageQueue) {
            mRequestPageQueue.remove(index);
        }
        synchronized (mDecodeRequestQueue) {
            mDecodeRequestQueue.remove(index);
        }
    }

    /**
     * @return String for error<br>
     * Float for download percent<br>
     * null for wait
     */
    private Object request(int index, boolean ignoreError, boolean force, boolean addNeighbor) {
        if (mQueenThread == null) {
            return null;
        }

        // Get page state
        int state = getPageState(index);

        // Fix state for force
        if ((force && (state == STATE_FINISHED || state == STATE_FAILED)) ||
                (ignoreError && state == STATE_FAILED)) {
            // Update state to none at once
            updatePageState(index, STATE_NONE);
            state = STATE_NONE;
        }

        // Add to request
        synchronized (mRequestPageQueue) {
            if (state == STATE_NONE) {
                if (force) {
                    mForceRequestPageQueue.add(index);
                } else {
                    mRequestPageQueue.add(index);
                }
            }

            // Add next some pages to request queue
            if (addNeighbor) {
                mRequestPageQueue2.clear();
                int[] pageStateArray = mPageStateArray;
                if (pageStateArray != null) {
                    int count = Math.min(mPreloadNumber, pageStateArray.length - index - 1);
                    for (int i = index + 1; i <= index + count; i++) {
                        if (STATE_NONE == getPageState(i)) mRequestPageQueue2.add(i);
                    }
                }
            }
        }

        Object result;

        switch (state) {
            default:
            case STATE_NONE:
                result = null;
                break;
            case STATE_DOWNLOADING:
                result = mPagePercentMap.get(index);
                break;
            case STATE_FAILED:
                String error = mPageErrorMap.get(index);
                if (error == null) {
                    error = GetText.getString(R.string.error_unknown);
                }
                result = error;
                break;
            case STATE_FINISHED:
                synchronized (mDecodeRequestQueue) {
                    if (!contain(mDecodeIndexArray, index) && !mDecodeRequestQueue.contains(index)) {
                        mDecodeRequestQueue.add(index);
                        mDecodeRequestQueue.notify();
                    }
                }
                result = null;
                break;
        }

        tryToEnsureWorkers();

        return result;
    }

    private void ensureWorkers() {
        synchronized (mWorkerLock) {
            if (null == mWorkerPoolExecutor) {
                Log.e(TAG, "Try to start worker after stopped");
                return;
            }

            int[] pages = mPageStateArray;
            if (pages == null) return;
            int limit = Math.min(mWorkerMaxCount, pages.length);
            try {
                for (; mWorkerCount < limit; mWorkerCount++) {
                    mWorkerPoolExecutor.execute(new SpiderWorker());
                }
            } catch (OutOfMemoryError outOfMemoryError) {
                Analytics.recordException(outOfMemoryError);
                notifyFinish();
            }
        }
    }

    public boolean save(int index, @NonNull UniFile file) {
        int state = getPageState(index);
        if (STATE_FINISHED != state) {
            return false;
        }

        InputStreamPipe pipe = mSpiderDen.openInputStreamPipe(index);
        if (null == pipe) {
            return false;
        }

        OutputStream os = null;
        try {
            os = file.openOutputStream();
            pipe.obtain();
            IOUtils.copy(pipe.open(), os);
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            pipe.close();
            pipe.release();
            IOUtils.closeQuietly(os);
        }
    }

    @Nullable
    public UniFile save(int index, @NonNull UniFile dir, @NonNull String filename) {
        int state = getPageState(index);
        if (STATE_FINISHED != state) {
            return null;
        }

        InputStreamPipe pipe = mSpiderDen.openInputStreamPipe(index);
        if (null == pipe) {
            return null;
        }

        OutputStream os = null;
        try {
            pipe.obtain();

            // Get dst file
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(pipe.open(), null, options);
            pipe.close();
            String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(options.outMimeType);
            UniFile dst = dir.subFile(null != extension ? filename + "." + extension : filename);
            if (null == dst) {
                return null;
            }

            // Copy
            os = dst.openOutputStream();
            IOUtils.copy(pipe.open(), os);
            return dst;
        } catch (IOException e) {
            return null;
        } finally {
            pipe.close();
            pipe.release();
            IOUtils.closeQuietly(os);
        }
    }

    @Nullable
    public String getExtension(int index) {
        int state = getPageState(index);
        if (STATE_FINISHED != state) {
            return null;
        }

        InputStreamPipe pipe = mSpiderDen.openInputStreamPipe(index);
        if (null == pipe) {
            return null;
        }

        OutputStream os = null;
        try {
            pipe.obtain();

            // Get dst file
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(pipe.open(), null, options);
            pipe.close();

            return MimeTypeMap.getSingleton().getExtensionFromMimeType(options.outMimeType);
        } catch (IOException e) {
            return null;
        } finally {
            pipe.close();
            pipe.release();
            IOUtils.closeQuietly(os);
        }
    }

    public int getStartPage() {
        SpiderInfo spiderInfo = readSpiderInfoFromLocal();
        if (spiderInfo != null) {
            mSpiderInfo.lazySet(spiderInfo);
            return spiderInfo.startPage;
        } else {
            return 0;
        }
    }

    @SuppressLint("StaticFieldLeak")
    public void putStartPage(int page) {
        SpiderInfo spiderInfo = mSpiderInfo.get();
        if (spiderInfo == null) {
            spiderInfo = readSpiderInfoFromLocal();
            if (spiderInfo != null) {
                mSpiderInfo.lazySet(spiderInfo);
            }
        }
        if (spiderInfo != null) {
            spiderInfo.startPage = page;
            final SpiderInfo infoToWrite = spiderInfo;
            new AsyncTask<Void, Void, Void>() {
                @Override
                protected Void doInBackground(Void... params) {
                    writeSpiderInfoToLocal(infoToWrite);
                    return null;
                }
            }.executeOnExecutor(IoThreadPoolExecutor.Companion.getInstance());
        }
    }

    private synchronized SpiderInfo readSpiderInfoFromLocal() {
        SpiderInfo spiderInfo = mSpiderInfo.get();
        if (spiderInfo != null) {
            return spiderInfo;
        }

        SpiderInfo fromDownload = null;
        UniFile downloadDir = mSpiderDen.getDownloadDir();
        if (downloadDir != null) {
            UniFile file = downloadDir.findFile(SPIDER_INFO_FILENAME);
            SpiderInfo read = SpiderInfo.read(file);
            if (isValidSpiderInfo(read, mGalleryInfo)) {
                fromDownload = read;
            }
        }

        SpiderInfo fromCache = readSpiderInfoFromCache(mGalleryInfo.gid);
        if (!isValidSpiderInfo(fromCache, mGalleryInfo)) {
            fromCache = null;
        }

        if (fromDownload == null) {
            return fromCache;
        }
        if (fromCache == null) {
            return fromDownload;
        }
        fromDownload.startPage = Math.max(fromDownload.startPage, fromCache.startPage);
        return fromDownload;
    }

    @Nullable
    private SpiderInfo readSpiderInfoFromCache(long gid) {
        InputStreamPipe pipe = mSpiderInfoCache.getInputStreamPipe(Long.toString(gid));
        if (pipe == null) {
            return null;
        }
        try {
            pipe.obtain();
            return SpiderInfo.read(pipe.open());
        } catch (IOException e) {
            return null;
        } finally {
            pipe.close();
            pipe.release();
        }
    }

    private void readPreviews(String body, int index, SpiderInfo spiderInfo) throws ParseException {
        spiderInfo.pages = GalleryDetailParser.parsePages(body);
        spiderInfo.previewPages = GalleryDetailParser.parsePreviewPages(body);
        PreviewSet previewSet = GalleryDetailParser.parsePreviewSet(body);

        if (previewSet.size() > 0) {
            if (index == 0) {
                spiderInfo.previewPerPage = previewSet.size();
            } else {
                spiderInfo.previewPerPage = previewSet.getPosition(0) / index;
            }
        }

        for (int i = 0, n = previewSet.size(); i < n; i++) {
            GalleryPageUrlParser.Result result = GalleryPageUrlParser.parse(previewSet.getPageUrlAt(i));
            if (result != null && result.gid == spiderInfo.gid && result.page < spiderInfo.pages) {
                synchronized (mPTokenLock) {
                    spiderInfo.pTokenMap.put(result.page, result.pToken);
                }
            }
        }
    }

    private OkHttpClient downloadClient(OkHttpClient base) {
        return ImageDownloadTimeout.clientFor(base, Settings.getEffectiveDownloadTimeout());
    }

    private String fetchGalleryHtml(Request request) throws IOException {
        try (Response response = downloadClient(mHttpClient).newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("Gallery HTTP " + response.code());
            }
            return response.body().string();
        }
    }

    private SpiderInfo readSpiderInfoFromInternet() {
        try {
            SpiderInfo spiderInfo = new SpiderInfo();
            spiderInfo.gid = mGalleryInfo.gid;
            spiderInfo.token = mGalleryInfo.token;

            Request request = new EhRequestBuilder(EhUrl.getGalleryDetailUrl(
                    mGalleryInfo.gid, mGalleryInfo.token, 0, false), EhUrl.getReferer()).build();
            String body = fetchGalleryHtml(request);

            spiderInfo.pages = GalleryDetailParser.parsePages(body);
            spiderInfo.pTokenMap = new SparseArray<>(spiderInfo.pages);
            readPreviews(body, 0, spiderInfo);
            return spiderInfo;
        } catch (Throwable e) {
            ExceptionUtils.throwIfFatal(e);
            Analytics.recordException(e);
            return null;
        }
    }

    private String getPTokenFromInternet(int index) {
        SpiderInfo spiderInfo = mSpiderInfo.get();
        if (spiderInfo == null) {
            return null;
        }

        // Check previewIndex
        int previewIndex;
        if (spiderInfo.previewPerPage > 0) {
            previewIndex = index / spiderInfo.previewPerPage;
        } else {
            previewIndex = 0;
        }
        if (spiderInfo.previewPages > 0) {
            previewIndex = Math.min(previewIndex, spiderInfo.previewPages - 1);
        }

        try {
            String url = EhUrl.getGalleryDetailUrl(
                    mGalleryInfo.gid, mGalleryInfo.token, previewIndex, false);
            String referer = EhUrl.getReferer();
            Request request = new EhRequestBuilder(url, referer).build();
            String body = fetchGalleryHtml(request);
            readPreviews(body, previewIndex, spiderInfo);

            // Save to local
            writeSpiderInfoToLocal(spiderInfo);

            String pToken;
            synchronized (mPTokenLock) {
                pToken = spiderInfo.pTokenMap.get(index);
            }
            return pToken;
        } catch (Throwable e) {
            ExceptionUtils.throwIfFatal(e);
            return null;
        }
    }

    private String getPTokenFromMultiPageViewer(int index, SpiderInfo info) {
        if (mTriedMultiPageViewer || Thread.currentThread().isInterrupted()) return null;
        mTriedMultiPageViewer = true;
        try {
            String url = EhUrl.getGalleryMultiPageViewerUrl(info.gid, info.token);
            String referer = EhUrl.getGalleryDetailUrl(info.gid, info.token);
            String body = fetchGalleryHtml(new EhRequestBuilder(url, referer).build());
            List<String> tokens = GalleryMultiPageViewerParser.parsePToken(body);
            String result;
            synchronized (mPTokenLock) {
                for (int i = 0, n = Math.min(info.pages, tokens.size()); i < n; i++) {
                    String old = info.pTokenMap.get(i);
                    String token = tokens.get(i);
                    if (token != null && (old == null || SpiderInfo.TOKEN_FAILED.equals(old))) {
                        info.pTokenMap.put(i, token);
                    }
                }
                result = info.pTokenMap.get(index);
            }
            writeSpiderInfoToLocal(info);
            return result;
        } catch (IOException | ParseException e) {
            // MPV is optional. A normal preview request may still succeed.
            return null;
        }
    }

    private synchronized void writeSpiderInfoToLocal(@NonNull SpiderInfo spiderInfo) {
        // Sync reading progress into an existing download folder; does not create one.
        UniFile downloadDir = mSpiderDen.getDownloadDir();
        if (downloadDir != null) {
            UniFile file = downloadDir.createFile(SPIDER_INFO_FILENAME);
            try {
                spiderInfo.write(file.openOutputStream());
            } catch (Throwable e) {
                ExceptionUtils.throwIfFatal(e);
                // Ignore
            }
        }

        // Write to cache
        OutputStreamPipe pipe = mSpiderInfoCache.getOutputStreamPipe(Long.toString(mGalleryInfo.gid));
        try {
            pipe.obtain();
            spiderInfo.write(pipe.open());
        } catch (IOException e) {
            // Ignore
        } finally {
            pipe.close();
            pipe.release();
        }
    }

    private void runInternal() {
        // Read spider info
        SpiderInfo spiderInfo = readSpiderInfoFromLocal();

        // Check interrupted
        if (Thread.currentThread().isInterrupted()) {
            return;
        }

        // Spider info from internet
        if (spiderInfo == null) {
            spiderInfo = readSpiderInfoFromInternet();
        }

        // Error! Can't get spiderInfo
        if (spiderInfo == null) {
            return;
        }
        mSpiderInfo.lazySet(spiderInfo);

        // Check interrupted
        if (Thread.currentThread().isInterrupted()) {
            return;
        }

        // Write spider info to file
        writeSpiderInfoToLocal(spiderInfo);

        // Check interrupted
        if (Thread.currentThread().isInterrupted()) {
            return;
        }

        // Setup page state
        synchronized (mPageStateLock) {
            mPageStateArray = new int[spiderInfo.pages];
        }

        // Notify get pages
        notifyGetPages(spiderInfo.pages);

        // Ensure worker
        tryToEnsureWorkers();

        // Start decoder
        for (int i = 0; i < DECODE_THREAD_NUM; i++) {
            Thread decoderThread = new PriorityThread(new SpiderDecoder(i),
                    "SpiderDecoder-" + i, Process.THREAD_PRIORITY_DEFAULT);
            mDecodeThreadArray[i] = decoderThread;
            decoderThread.start();
        }

        // handle pToken request
        while (!Thread.currentThread().isInterrupted()) {
            int index;
            try {
                index = mRequestPTokenQueue.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            synchronized (mPTokenLock) {
                if (spiderInfo.pTokenMap.get(index) != null) {
                    mPTokenLock.notifyAll();
                    continue;
                }
            }

            String token = getPTokenFromInternet(index);
            if (token == null) token = getPTokenFromMultiPageViewer(index, spiderInfo);
            // A changed number of previews per page can change the target page.
            if (token == null && !Thread.currentThread().isInterrupted()) token = getPTokenFromInternet(index);
            synchronized (mPTokenLock) {
                if (token == null) spiderInfo.pTokenMap.put(index, SpiderInfo.TOKEN_FAILED);
                mPTokenLock.notifyAll();
            }
        }
    }

    private String awaitPToken(SpiderInfo info, int index, boolean force) throws InterruptedException {
        synchronized (mPTokenLock) {
            String token = info.pTokenMap.get(index);
            if (force && SpiderInfo.TOKEN_FAILED.equals(token)) {
                info.pTokenMap.remove(index);
                token = null;
            }
            if (token == null) {
                mRequestPTokenQueue.add(index);
                do {
                    mPTokenLock.wait();
                    token = info.pTokenMap.get(index);
                } while (token == null);
            }
            return token;
        }
    }

    @Override
    public void run() {
        if (DEBUG_LOG) {
            Log.i(TAG, Thread.currentThread().getName() + ": start");
        }

        runInternal();

        // Set mQueenThread null
        mQueenThread = null;

        // Interrupt decoder
        for (Thread decoderThread : mDecodeThreadArray) {
            if (decoderThread != null) {
                decoderThread.interrupt();
            }
        }

        // Interrupt all workers
        synchronized (mWorkerLock) {
            mWorkerPoolExecutor.shutdownNow();
            mWorkerPoolExecutor = null;
        }
        notifyFinish();

        if (DEBUG_LOG) {
            Log.i(TAG, Thread.currentThread().getName() + ": end");
        }
    }

    private void updatePageState(int index, @State int state) {
        updatePageState(index, state, null);
    }

    private boolean isStateDone(int state) {
        return state == STATE_FINISHED || state == STATE_FAILED;
    }

    private void updatePageState(int index, @State int state, String error) {
        int oldState;
        synchronized (mPageStateLock) {
            oldState = mPageStateArray[index];
            mPageStateArray[index] = state;

            if (!isStateDone(oldState) && isStateDone(state)) {
                mDownloadedPages.incrementAndGet();
            } else if (isStateDone(oldState) && !isStateDone(state)) {
                mDownloadedPages.decrementAndGet();
            }
            if (oldState != STATE_FINISHED && state == STATE_FINISHED) {
                mFinishedPages.incrementAndGet();
            } else if (oldState == STATE_FINISHED && state != STATE_FINISHED) {
                mFinishedPages.decrementAndGet();
            }

            // Clear
            if (state == STATE_DOWNLOADING) {
                mPageErrorMap.remove(index);
            } else if (state == STATE_FINISHED || state == STATE_FAILED) {
                mPagePercentMap.remove(index);
            }

            // Get default error
            if (state == STATE_FAILED) {
                if (error == null) {
                    error = GetText.getString(R.string.error_unknown);
                }
                mPageErrorMap.put(index, error);
            }
        }

        // Notify listeners
        if (state == STATE_FAILED) {
            notifyPageFailure(index, error);
        } else if (state == STATE_FINISHED) {
            notifyPageSuccess(index);
        }
    }

    @IntDef({MODE_READ, MODE_DOWNLOAD})
    @Retention(RetentionPolicy.SOURCE)
    public @interface Mode {
    }

    @IntDef({STATE_NONE, STATE_DOWNLOADING, STATE_FINISHED, STATE_FAILED})
    @Retention(RetentionPolicy.SOURCE)
    public @interface State {
    }

    public interface OnSpiderListener {

        void onGetPages(int pages);

        void onGet509(int index);

        /**
         * @param contentLength -1 for unknown
         */
        void onPageDownload(int index, long contentLength, long receivedSize, int bytesRead);

        void onPageSuccess(int index, int finished, int downloaded, int total);

        void onPageFailure(int index, String error, int finished, int downloaded, int total);

        /**
         * All workers end
         */
        void onFinish(int finished, int downloaded, int total);

        void onGetImageSuccess(int index, Image image);

        void onGetImageFailure(int index, String error);
    }

    private class SpiderWorker implements Runnable {
        private final long mGid;

        public SpiderWorker() {
            mGid = mGalleryInfo.gid;
        }

        private void waitBeforePageRequest() throws InterruptedException {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (mDownloadDelay <= 0) return;
            // Serialize just the start times of HTML and showpage requests, not image transfers.
            synchronized (mPageRequestLock) {
                long delay = mNextPageRequestTime - android.os.SystemClock.elapsedRealtime();
                if (delay > 0) Thread.sleep(delay);
                mNextPageRequestTime = android.os.SystemClock.elapsedRealtime() + mDownloadDelay;
            }
        }

        private GalleryPageParser.Result fetchPage(int index, String pToken, String previousPToken,
                                                   String pageUrl, String reloadKey) throws Throwable {
            String key;
            synchronized (showKeyLock) {
                key = mShowKey;
                if (key == null || reloadKey != null) {
                    // Only a source change uses nl. Expired show keys use a plain HTML request.
                    if (reloadKey != null) {
                        pageUrl = HttpUrl.get(pageUrl).newBuilder().setQueryParameter("nl", reloadKey).build().toString();
                    }
                    return fetchHtmlPage(pageUrl);
                }
            }
            try {
                waitBeforePageRequest();
                GalleryPageApiParser.Result api = EhEngine.getGalleryPageApi(null,
                        downloadClient(mHttpClient), mGid, index, pToken, key, previousPToken);
                GalleryPageParser.Result page = new GalleryPageParser.Result();
                page.imageUrl = api.imageUrl != null ? api.imageUrl : api.otherImageUrl;
                page.originImageUrl = api.originImageUrl;
                page.skipHathKey = api.skipHathKey;
                return page;
            } catch (ParseException e) {
                if (!"Key mismatch".equals(e.getMessage())) throw e;
                synchronized (showKeyLock) {
                    if (key.equals(mShowKey)) mShowKey = null;
                    return fetchHtmlPage(pageUrl);
                }
            }
        }

        private GalleryPageParser.Result fetchHtmlPage(String pageUrl) throws Throwable {
            waitBeforePageRequest();
            GalleryPageParser.Result page = EhEngine.getGalleryPage(null,
                    downloadClient(mHttpClient), pageUrl, mGid, mGalleryInfo.token);
            mShowKey = page.showKey;
            return page;
        }

        private HttpUrl resolveOriginal(GalleryPageParser.Result page, String referer) throws IOException {
            HttpUrl url = HttpUrl.parse(page.originImageUrl);
            if (url == null || !EhImageRequest.isImageHost(url.host())) return null;
            if (!TextUtils.isEmpty(page.skipHathKey)) {
                url = url.newBuilder().setQueryParameter("nl", page.skipHathKey).build();
            }
            Request request = new EhRequestBuilder(url.toString(), referer).build();
            try (Response response = downloadClient(mHttpImageClient).newCall(request).execute()) {
                String location = response.header("Location");
                return location == null ? null : url.resolve(location);
            }
        }

        // false stops the worker. A retry of the same URL never requests a new page or original.
        private boolean downloadImage(int index, String pToken, String previousPToken) {
            String referer = EhUrl.getPageUrl(mGid, index, pToken);
            ImageDownloadRetry retry = new ImageDownloadRetry();
            HttpUrl target = null;
            String reloadKey = null;
            String error = GetText.getString(R.string.error_cant_get_image);
            while (!Thread.currentThread().isInterrupted()) {
                boolean timedOut = false;
                if (target == null) {
                    GalleryPageParser.Result page;
                    try {
                        page = fetchPage(index, pToken, previousPToken, referer, reloadKey);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (Throwable e) {
                        ExceptionUtils.throwIfFatal(e);
                        error = ExceptionUtils.getReadableString(e);
                        break;
                    }
                    if (Thread.currentThread().isInterrupted()) break;
                    if (StringUtils.endsWith(page.imageUrl, URL_509_SUFFIX_ARRAY)) {
                        notifyGet509(index);
                        error = GetText.getString(R.string.error_509);
                        break;
                    }
                    reloadKey = page.skipHathKey;
                    if (Settings.getDownloadOriginImage() && !TextUtils.isEmpty(page.originImageUrl)) {
                        try {
                            target = resolveOriginal(page, referer);
                            if (target == null) {
                                error = GetText.getString(R.string.error_cant_get_image);
                                break;
                            }
                        } catch (IOException e) {
                            error = GetText.getString(R.string.error_socket);
                            timedOut = ImageDownloadRetry.isTimeout(e);
                            if (!timedOut) break;
                        }
                    } else {
                        target = page.imageUrl == null ? null : HttpUrl.parse(page.imageUrl);
                        if (target == null) break;
                    }
                }

                if (target != null) {
                    if (!EhImageRequest.isImageHost(target.host())) {
                        error = GetText.getString(R.string.error_unexpected_image_host);
                        break;
                    }
                    Request request = new EhRequestBuilder(target.toString(), referer)
                            .removeHeader("Host").build();
                    try (Response response = downloadClient(mHttpClient).newCall(request).execute()) {
                        if (!EhImageRequest.matches(target, response)) {
                            error = GetText.getString(R.string.error_unexpected_image_host);
                            break;
                        }
                        if (response.code() == 509 || StringUtils.endsWith(
                                response.request().url().encodedPath(), URL_509_SUFFIX_ARRAY)) {
                            notifyGet509(index);
                            error = GetText.getString(R.string.error_509);
                            break;
                        }
                        ResponseBody body = response.body();
                        if (!response.isSuccessful()) {
                            error = "HTTP " + response.code();
                        } else if (body == null || !EhImageRequest.acceptsDownload(body.contentType())) {
                            error = GetText.getString(R.string.error_reading_failed);
                        } else if (!saveImage(index, body)) {
                            error = GetText.getString(R.string.error_write_failed);
                            break;
                        } else {
                            updatePageState(index, STATE_FINISHED);
                            return true;
                        }
                    } catch (IOException | NoSuchElementException e) {
                        error = GetText.getString(R.string.error_socket);
                        timedOut = ImageDownloadRetry.isTimeout(e);
                    }
                }

                if (Thread.currentThread().isInterrupted()) break;
                ImageDownloadRetry.Action action = retry.next(reloadKey, timedOut);
                if (action == ImageDownloadRetry.Action.FAIL) break;
                if (action == ImageDownloadRetry.Action.RELOAD_SOURCE) target = null;
                mPagePercentMap.remove(index);
            }

            boolean interrupted = Thread.currentThread().isInterrupted();
            updatePageState(index, STATE_FAILED, interrupted ? "Interrupted" : error);
            return !interrupted;
        }

        /** Retry incomplete network data, but stop immediately when storage cannot be written. */
        private boolean saveImage(int index, ResponseBody body) throws IOException {
            String extension = null;
            MediaType mediaType = body.contentType();
            if (mediaType != null) {
                extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mediaType.type() + "/" + mediaType.subtype());
                if (extension != null && !extension.startsWith(".")) extension = "." + extension;
            }
            if (!Utilities.contain(GalleryProvider2.SUPPORT_IMAGE_EXTENSIONS, extension)) {
                extension = GalleryProvider2.SUPPORT_IMAGE_EXTENSIONS[0];
            }
            String fileExtension = extension;
            long length = body.contentLength();
            return ImageTransfer.write(body.byteStream(), length,
                    () -> mSpiderDen.openOutputStreamPipe(index, fileExtension),
                    (received, count) -> {
                        if (length > 0) mPagePercentMap.put(index, (float) received / length);
                        notifyPageDownload(index, length, received, count);
                    });
        }

        // false for stop
        private boolean runInternal() {
            SpiderInfo spiderInfo = mSpiderInfo.get();
            if (spiderInfo == null) {
                return false;
            }

            int size = mPageStateArray.length;

            // Get request index
            int index;
            // From force request
            boolean force = false;
            synchronized (mRequestPageQueue) {
                if (!mForceRequestPageQueue.isEmpty()) {
                    index = mForceRequestPageQueue.remove();
                    force = true;
                } else if (!mRequestPageQueue.isEmpty()) {
                    index = mRequestPageQueue.remove();
                } else if (!mRequestPageQueue2.isEmpty()) {
                    index = mRequestPageQueue2.remove();
                } else if (mDownloadPage >= 0 && mDownloadPage < size) {
                    index = mDownloadPage;
                    mDownloadPage++;
                } else {
                    // No index any more, stop
                    return false;
                }

                // Check out of range
                if (index < 0 || index >= size) {
                    // Invalid index
                    return true;
                }
            }

            synchronized (mPageStateLock) {
                // Check the page state
                int state = mPageStateArray[index];
                if (state == STATE_DOWNLOADING || (!force && (state == STATE_FINISHED || state == STATE_FAILED))) {
                    return true;
                }

                // Set state downloading
                updatePageState(index, STATE_DOWNLOADING);
            }

            // Check exist for not force request
            if (!force && mSpiderDen.contain(index)) {
                updatePageState(index, STATE_FINISHED);
                return true;
            }

            try {
                String pToken = awaitPToken(spiderInfo, index, force);
                if (SpiderInfo.TOKEN_FAILED.equals(pToken)) {
                    updatePageState(index, STATE_FAILED, GetText.getString(R.string.error_get_ptoken_error));
                    return true;
                }
                String previous = index > 0 ? awaitPToken(spiderInfo, index - 1, false) : null;
                return downloadImage(index, pToken, SpiderInfo.TOKEN_FAILED.equals(previous) ? null : previous);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                updatePageState(index, STATE_FAILED, "Interrupted");
                return false;
            }
        }

        @Override
        @SuppressWarnings("StatementWithEmptyBody")
        public void run() {
            if (DEBUG_LOG) {
                Log.i(TAG, Thread.currentThread().getName() + ": start");
            }

            mSpiderDen.prepareDownloadStorage();

            while (mSpiderDen.isReady() && !Thread.currentThread().isInterrupted() && runInternal())
                ;

            boolean finish;
            // Clear in spider worker array
            synchronized (mWorkerLock) {
                mWorkerCount--;
                if (mWorkerCount < 0) {
                    Log.e(TAG, "WTF, mWorkerCount < 0, not thread safe or something wrong");
                    mWorkerCount = 0;
                }
                finish = mWorkerCount <= 0;
            }

            if (finish) {
                notifyFinish();
            }
            if (DEBUG_LOG) {
                Log.i(TAG, Thread.currentThread().getName() + ": end");
            }
        }

    }

    private class SpiderDecoder implements Runnable {

        private final int mThreadIndex;

        public SpiderDecoder(int index) {
            mThreadIndex = index;
        }

        private void resetDecodeIndex() {
            synchronized (mDecodeRequestQueue) {
                mDecodeIndexArray[mThreadIndex] = GalleryPageView.INVALID_INDEX;
            }
        }

        @Override
        public void run() {
            if (DEBUG_LOG) {
                Log.i(TAG, Thread.currentThread().getName() + ": start");
            }

            while (!Thread.currentThread().isInterrupted()) {
                int index;
                synchronized (mDecodeRequestQueue) {
                    if (mDecodeRequestQueue.isEmpty()) {
                        try {
                            mDecodeRequestQueue.wait();
                        } catch (InterruptedException e) {
                            // Interrupted
                            break;
                        }
                        continue;
                    }
                    index = mDecodeRequestQueue.remove();
                    mDecodeIndexArray[mThreadIndex] = index;
                }

                // Check index valid
                if (index < 0 || index >= mPageStateArray.length) {
                    resetDecodeIndex();
                    notifyGetImageFailure(index, GetText.getString(R.string.error_out_of_range));
                    continue;
                }

                InputStreamPipe pipe = mSpiderDen.openInputStreamPipe(index);
                if (pipe == null) {
                    resetDecodeIndex();
                    // Can't find the file, it might be removed from cache,
                    // Reset it state and request it
                    updatePageState(index, STATE_NONE, null);
                    request(index, false, false, false);
                    continue;
                }

                Image image = null;
                String error = GetText.getString(R.string.error_decoding_failed);
                try {
                    pipe.obtain();
                    image = Image.decode((FileInputStream) pipe.open(), false);
                } catch (IOException e) {
                    error = GetText.getString(R.string.error_reading_failed);
                } finally {
                    pipe.close();
                    pipe.release();
                }

                // Notify
                if (image != null) {
                    notifyGetImageSuccess(index, image);
                } else {
                    notifyGetImageFailure(index, error);
                }

                resetDecodeIndex();
            }

            if (DEBUG_LOG) {
                Log.i(TAG, Thread.currentThread().getName() + ": end");
            }
        }
    }
}

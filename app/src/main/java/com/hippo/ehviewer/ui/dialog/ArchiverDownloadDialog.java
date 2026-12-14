package com.hippo.ehviewer.ui.dialog;

import static com.hippo.ehviewer.ui.scene.BaseScene.LENGTH_LONG;
import static com.hippo.ehviewer.ui.scene.BaseScene.LENGTH_SHORT;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.net.Uri;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.hippo.ehviewer.EhApplication;
import com.hippo.ehviewer.R;
import com.hippo.ehviewer.client.EhClient;
import com.hippo.ehviewer.client.EhRequest;
import com.hippo.ehviewer.client.data.ArchiverData;
import com.hippo.ehviewer.client.data.GalleryDetail;
import com.hippo.ehviewer.client.exception.NoHAtHClientException;
import com.hippo.ehviewer.download.ArchiverDownloadCompleter;
import com.hippo.ehviewer.download.ArchiverDownloader;
import com.hippo.ehviewer.ui.MainActivity;
import com.hippo.ehviewer.ui.scene.EhCallback;
import com.hippo.ehviewer.ui.scene.gallery.detail.GalleryDetailScene;
import com.hippo.ehviewer.widget.LimitsCountView;
import com.hippo.scene.SceneFragment;

public class ArchiverDownloadDialog implements
        DialogInterface.OnDismissListener, EhClient.Callback<ArchiverData> {
    final private GalleryDetail galleryDetail;
    final private Context context;
    final private GalleryDetailScene detailScene;
    private Dialog dialog;
    private TextView galleryName;
    private TextView currentFunds;
    private LimitsCountView limits;
    private EhRequest optionsRequest;
    private final LimitsCountView.GpCallback gpCallback = this::showTotalGp;
    private TextView originalCost;
    private TextView originalSize;
    private TextView resampleCost;
    private TextView resampleSize;
    private Button resampleDownload;
    private Button originalDownload;
    private ProgressBar progressBar;
    private LinearLayout body;
    private ArchiverData data = new ArchiverData();

    public ArchiverDownloadDialog(GalleryDetail galleryDetail, GalleryDetailScene detailScene) {
        this.galleryDetail = galleryDetail;
        this.detailScene = detailScene;
        this.context = detailScene.getEHContext();
    }

    public void showDialog() {
        dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.dialog_archiver_title)
                .setView(R.layout.dialog_archiver)
                .setOnDismissListener(this)
                .show();

        galleryName = dialog.findViewById(R.id.dialog_archiver_gallery_name);
        galleryName.setText(galleryDetail.title);
        currentFunds = dialog.findViewById(R.id.dialog_archiver_current_funds);
        originalCost = dialog.findViewById(R.id.dialog_archiver_original_cost);
        originalSize = dialog.findViewById(R.id.dialog_archiver_original_size);
        resampleCost = dialog.findViewById(R.id.dialog_archiver_resample_cost);
        resampleSize = dialog.findViewById(R.id.dialog_archiver_resample_size);
        resampleDownload = dialog.findViewById(R.id.dialog_archiver_resample_download);
        originalDownload = dialog.findViewById(R.id.dialog_archiver_original_download);
        progressBar = dialog.findViewById(R.id.dialog_archiver_progress);
        body = dialog.findViewById(R.id.dialog_archiver_body);
        resampleDownload.setOnClickListener(this::onArchiverDownload);
        originalDownload.setOnClickListener(this::onArchiverDownload);
        optionsRequest = new EhRequest().setMethod(EhClient.METHOD_ARCHIVER)
                .setArgs(galleryDetail.archiveUrl, galleryDetail.gid, galleryDetail.token)
                .setCallback(this);

        EhApplication.getEhClient(context).execute(optionsRequest);
    }

    private void onArchiverDownload(View view) {
        try {
            String url = null;
            String dltype = null;
            String dlcheck = null;
            if (view == originalDownload) {
                url = data.originalUrl;
                dltype = "org";
                dlcheck = "Download Original Archive";
            } else if (view == resampleDownload) {
                url = data.resampleUrl;
                dltype = "res";
                dlcheck = "Download Resample Archive";
            }

            if (url == null) {
                return;
            }
            MainActivity activity = detailScene.getActivity2();

            if (null != context && null != activity && galleryDetail != null) {
                EhRequest request = new EhRequest();
                request.setMethod(EhClient.METHOD_DOWNLOAD_ARCHIVER);
                request.setArgs(url, galleryDetail.archiveUrl, dltype, dlcheck);
                request.setCallback(new DownloadArchiverListener(context, activity.getStageId(), detailScene.getTag(), this));
                EhApplication.getEhClient(context).execute(request);
            }

        } finally {
            progressBar.setVisibility(View.VISIBLE);
            body.setVisibility(View.INVISIBLE);
        }
    }

    @Override
    public void onDismiss(DialogInterface dialog) {
        // Only the options and sidebar callbacks belong to this dialog.
        if (optionsRequest != null) optionsRequest.cancel();
        if (limits != null) limits.removeGpCallback(gpCallback);
    }

    @Override
    public void onSuccess(ArchiverData result) {
        if (!dialog.isShowing()) return;
        if (TextUtils.isEmpty(result.originalUrl) && TextUtils.isEmpty(result.resampleUrl)) {
            showOptionsFailure();
            return;
        }
        data = result;
        if (!TextUtils.isEmpty(data.galleryName)) galleryName.setText(data.galleryName);
        if (!TextUtils.isEmpty(data.funds)) {
            currentFunds.setText(context.getString(R.string.archiver_dialog_current_funds) + " " + data.funds);
            currentFunds.setVisibility(View.VISIBLE);
        } else {
            MainActivity activity = detailScene.getActivity2();
            limits = activity == null ? null : activity.findViewById(R.id.limits_count_view);
            if (limits != null) limits.loadTotalGp(gpCallback);
        }

        bindOption(originalDownload, originalCost, originalSize, data.originalUrl, data.originalCost, data.originalSize);
        bindOption(resampleDownload, resampleCost, resampleSize, data.resampleUrl, data.resampleCost, data.resampleSize);
        progressBar.setVisibility(View.GONE);
        body.setVisibility(View.VISIBLE);
    }

    private void showTotalGp(long gp) {
        if (dialog.isShowing()) {
            currentFunds.setText(context.getString(R.string.archiver_dialog_total_gp, gp));
            currentFunds.setVisibility(View.VISIBLE);
        }
    }

    private void bindOption(Button button, TextView cost, TextView size, String url, String price, String bytes) {
        button.setEnabled(!TextUtils.isEmpty(url));
        cost.setText(TextUtils.isEmpty(price) ? "" : context.getString(R.string.archiver_dialog_cost, price));
        size.setText(TextUtils.isEmpty(bytes) ? "" : context.getString(R.string.archiver_dialog_size, bytes));
    }

    private void showOptionsFailure() {
        if (dialog.isShowing()) {
            dialog.dismiss();
            Toast.makeText(context, R.string.download_archive_failure, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onFailure(Exception e) {
        showOptionsFailure();
    }

    @Override
    public void onCancel() {
    }

    private class DownloadArchiverListener extends EhCallback<GalleryDetailScene, String> {
        final Context context;

        public DownloadArchiverListener(Context context, int stageId, String sceneTag, ArchiverDownloadDialog archiverDownloadDialog) {
            super(context, stageId, sceneTag);
            this.context = context;
        }

        @Override
        public void onSuccess(String downloadUrl) {
            if (dialog != null && !dialog.isShowing()) {
                return;
            }

            if (downloadUrl == null || downloadUrl.trim().isEmpty()) {
                Toast.makeText(context, R.string.download_state_failed, Toast.LENGTH_LONG).show();
                return;
            }

            progressBar.setVisibility(View.INVISIBLE);
            body.setVisibility(View.VISIBLE);
            dialog.dismiss();
            showTip(R.string.download_archive_started, LENGTH_SHORT);
            String fileName = ArchiverDownloadCompleter.createFileName(galleryDetail.title, galleryDetail.gid);
            if (fileName.isEmpty()) {
                Toast.makeText(context, R.string.download_state_failed, Toast.LENGTH_LONG).show();
                return;
            }

            Uri downloadUri = Uri.parse(downloadUrl);
            String scheme = downloadUri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                Toast.makeText(context, R.string.download_state_failed, Toast.LENGTH_LONG).show();
                return;
            }

            ArchiverDownloader downloader = ArchiverDownloader.getInstance(context);
            if (downloader == null) {
                Toast.makeText(context, R.string.download_state_failed, Toast.LENGTH_LONG).show();
                return;
            }

            downloader.start(context, galleryDetail, downloadUrl, fileName);
            detailScene.bindArchiverProgress(galleryDetail);
        }

        @Override
        public void onFailure(Exception e) {
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
            if (e instanceof NoHAtHClientException) {
                showTip(R.string.download_h_h_failure_no_hath, LENGTH_LONG);
            } else {
                showTip(R.string.download_archive_failure, LENGTH_LONG);
            }
        }

        @Override
        public void onCancel() {
        }

        @Override
        public boolean isInstance(SceneFragment scene) {
            return scene instanceof GalleryDetailScene;
        }
    }
}

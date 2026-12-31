package com.hippo.ehviewer.client.data;

import android.content.Context;

import com.hippo.ehviewer.R;

public class HomeDetail {

    private long used = 0L;
    private long total = 0L;
    // Missing quota markup is not an explicit zero-cost result.
    private long resetCost = -1L;
    private long fromGalleryVisits = -1L;
    private long fromTorrentCompletions = -1L;
    private long fromArchiveDownloads = -1L;
    private long fromHentaiAtHome = -1L;
    private long currentModerationPower = 0L;

    public HomeDetail() {

    }

    public long getUsed() {
        return used;
    }

    public void setUsed(long used) {
        this.used = used;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public String getResetCost() {
        return withGp(resetCost);
    }

    public long resetCost() {
        return resetCost;
    }


    public void setResetCost(long resetCost) {
        this.resetCost = resetCost;
    }

    /** GP earned from the four sidebar sources. The home page does not report remaining funds. */
    public long getTotalGpGained() {
        if (fromGalleryVisits < 0 || fromTorrentCompletions < 0 ||
                fromArchiveDownloads < 0 || fromHentaiAtHome < 0) {
            return -1;
        }
        return fromGalleryVisits + fromTorrentCompletions + fromArchiveDownloads + fromHentaiAtHome;
    }

    public String getFromGalleryVisits() {
        return withGp(fromGalleryVisits);
    }

    public void setFromGalleryVisits(long fromGalleryVisits) {
        this.fromGalleryVisits = fromGalleryVisits;
    }

    public String getFromTorrentCompletions() {
        return withGp(fromTorrentCompletions);
    }

    public void setFromTorrentCompletions(long fromTorrentCompletions) {
        this.fromTorrentCompletions = fromTorrentCompletions;
    }

    public String getFromArchiveDownloads() {
        return withGp(fromArchiveDownloads);
    }

    public void setFromArchiveDownloads(long fromArchiveDownloads) {
        this.fromArchiveDownloads = fromArchiveDownloads;
    }

    public String getFromHentaiAtHome() {
        return withGp(fromHentaiAtHome);
    }

    public void setFromHentaiAtHome(long fromHentaiAtHome) {
        this.fromHentaiAtHome = fromHentaiAtHome;
    }

    public String getCurrentModerationPower() {
        return Long.toString(currentModerationPower);
    }

    public void setCurrentModerationPower(long currentModerationPower) {
        this.currentModerationPower = currentModerationPower;
    }

    public String getImageLimits(Context context) {
        if (total==0L){
            return context.getString(R.string.ip_base_limits);
        }
        return used + "/" + total;
    }

    private String withGp(long l) {
        return l < 0 ? "—" : l + " Gp";
    }
}

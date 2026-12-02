package com.hippo.ehviewer.subscription;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.hippo.ehviewer.client.data.GalleryInfo;

/** The small, version-independent gallery snapshot used by current local updates. */
final class LocalFollowUpdateCodec {
    private LocalFollowUpdateCodec() {}

    static String encodeGallery(GalleryInfo gallery) {
        JSONObject json = new JSONObject(true);
        json.put("gid", gallery.gid);
        json.put("token", gallery.token);
        json.put("title", gallery.title);
        json.put("titleJpn", gallery.titleJpn);
        json.put("thumb", gallery.thumb);
        json.put("category", gallery.category);
        json.put("posted", gallery.posted);
        json.put("postedTimestamp", gallery.postedTimestamp);
        json.put("postedTimestampPrecision", gallery.postedTimestampPrecision.name());
        json.put("uploader", gallery.uploader);
        json.put("rating", gallery.rating);
        json.put("rated", gallery.rated);
        json.put("simpleLanguage", gallery.simpleLanguage);
        json.put("pages", gallery.pages);
        json.put("thumbWidth", gallery.thumbWidth);
        json.put("thumbHeight", gallery.thumbHeight);
        return JSON.toJSONString(json);
    }

    static GalleryInfo decodeGallery(String snapshot) {
        JSONObject json = JSON.parseObject(snapshot);
        if (json == null) throw new IllegalArgumentException("Missing follow update snapshot");
        GalleryInfo gallery = new GalleryInfo();
        gallery.gid = json.getLongValue("gid");
        gallery.token = json.getString("token");
        gallery.title = json.getString("title");
        gallery.titleJpn = json.getString("titleJpn");
        gallery.thumb = json.getString("thumb");
        gallery.category = json.getIntValue("category");
        gallery.posted = json.getString("posted");
        gallery.postedTimestamp = json.getLongValue("postedTimestamp");
        // This history is populated exclusively by successful API-backed update scans.
        gallery.postedTimestampPrecision = json.containsKey("postedTimestampPrecision")
                ? GalleryInfo.parsePrecision(json.getString("postedTimestampPrecision"))
                : FeedBoundary.Precision.SECOND;
        gallery.uploader = json.getString("uploader");
        gallery.rating = json.getFloatValue("rating");
        gallery.rated = json.getBooleanValue("rated");
        gallery.simpleLanguage = json.getString("simpleLanguage");
        gallery.pages = json.getIntValue("pages");
        gallery.thumbWidth = json.getIntValue("thumbWidth");
        gallery.thumbHeight = json.getIntValue("thumbHeight");
        return gallery;
    }
}

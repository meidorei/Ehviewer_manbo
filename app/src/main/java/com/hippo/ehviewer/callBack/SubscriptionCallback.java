package com.hippo.ehviewer.callBack;

import com.hippo.ehviewer.client.data.userTag.UserTagList;

public interface SubscriptionCallback {
    void onSubscriptionItemClick(String name, boolean hadUpdateBadge);

    void onSubscriptionRefresh();

    String getAddTagName(UserTagList userTagList);
}

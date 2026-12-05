package com.hippo.ehviewer.subscription;

public final class CheckpointKey {
    public final String accountKey;
    public final String sourceType;
    public final String sourceKey;
    public final String querySignature;

    // A scan carries the enrollment it started with. This does not change the persisted key.
    final Long followGeneration;

    public CheckpointKey(String accountKey, String sourceType, String sourceKey, String querySignature) {
        this(accountKey, sourceType, sourceKey, querySignature, null);
    }

    CheckpointKey(String accountKey, String sourceType, String sourceKey, String querySignature,
                  Long followGeneration) {
        this.followGeneration = followGeneration;
        this.accountKey = accountKey;
        this.sourceType = sourceType;
        this.sourceKey = sourceKey;
        this.querySignature = querySignature;
    }
}

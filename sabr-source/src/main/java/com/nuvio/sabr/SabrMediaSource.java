package com.nuvio.sabr;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.source.BaseMediaSource;
import androidx.media3.exoplayer.source.MediaPeriod;
import androidx.media3.exoplayer.source.SinglePeriodTimeline;
import androidx.media3.exoplayer.upstream.Allocator;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;

import com.nuvio.sabr.manifest.SabrManifest;

/**
 * Plays a video whose streams YouTube serves by SABR (server adaptive bitrate): each piece of media is asked for with a request that
 * says what the player has and wants. The manifest is known from the start (see SabrManifestParser), nothing is loaded for it.
 */
@UnstableApi
public final class SabrMediaSource extends BaseMediaSource {
    private final MediaItem mediaItem;
    private final SabrManifest manifest;
    private final DataSource.Factory dataSourceFactory;
    private final LoadErrorHandlingPolicy loadErrorHandlingPolicy;
    @Nullable private TransferListener transferListener;

    public SabrMediaSource(MediaItem mediaItem, SabrManifest manifest, DataSource.Factory dataSourceFactory,
                           LoadErrorHandlingPolicy loadErrorHandlingPolicy) {
        this.mediaItem = mediaItem;
        this.manifest = manifest;
        this.dataSourceFactory = dataSourceFactory;
        this.loadErrorHandlingPolicy = loadErrorHandlingPolicy;
    }

    @Override
    public MediaItem getMediaItem() {
        return mediaItem;
    }

    @Override
    protected void prepareSourceInternal(@Nullable TransferListener mediaTransferListener) {
        transferListener = mediaTransferListener;
        Timeline timeline = new SinglePeriodTimeline(manifest.getDurationUs(), /* isSeekable= */ true, /* isDynamic= */ false,
                /* useLiveConfiguration= */ false, manifest, mediaItem);
        refreshSourceInfo(timeline);
    }

    @Override
    public void maybeThrowSourceInfoRefreshError() {
        // Nothing is loaded for it
    }

    @Override
    public MediaPeriod createPeriod(MediaPeriodId id, Allocator allocator, long startPositionUs) {
        return new SabrMediaPeriod(manifest, dataSourceFactory, transferListener, loadErrorHandlingPolicy, createEventDispatcher(id),
                createDrmEventDispatcher(id), allocator);
    }

    @Override
    public void releasePeriod(MediaPeriod mediaPeriod) {
        ((SabrMediaPeriod) mediaPeriod).release();
    }

    @Override
    protected void releaseSourceInternal() {
        // The manifest stays: a source is prepared again after an error
    }
}

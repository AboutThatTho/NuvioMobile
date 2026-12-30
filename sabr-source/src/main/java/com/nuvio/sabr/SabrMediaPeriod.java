package com.nuvio.sabr;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.util.NullableType;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.LoadingInfo;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.drm.DrmSessionEventListener;
import androidx.media3.exoplayer.drm.DrmSessionManager;
import androidx.media3.exoplayer.source.CompositeSequenceableLoaderFactory;
import androidx.media3.exoplayer.source.DefaultCompositeSequenceableLoaderFactory;
import androidx.media3.exoplayer.source.MediaPeriod;
import androidx.media3.exoplayer.source.MediaSourceEventListener;
import androidx.media3.exoplayer.source.SampleStream;
import androidx.media3.exoplayer.source.SequenceableLoader;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.source.chunk.ChunkSampleStream;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.Allocator;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;

import com.nuvio.sabr.manifest.AdaptationSet;
import com.nuvio.sabr.manifest.SabrManifest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A SABR {@link MediaPeriod}: a track group for each adaptation set, a chunk stream for each selected track. */
/* package */ final class SabrMediaPeriod implements MediaPeriod, SequenceableLoader.Callback<ChunkSampleStream<DefaultSabrChunkSource>> {
    private final SabrManifest manifest;
    private final DataSource.Factory dataSourceFactory;
    @Nullable private final TransferListener transferListener;
    private final LoadErrorHandlingPolicy loadErrorHandlingPolicy;
    private final MediaSourceEventListener.EventDispatcher eventDispatcher;
    private final DrmSessionEventListener.EventDispatcher drmEventDispatcher;
    private final Allocator allocator;
    private final TrackGroupArray trackGroups;
    private final CompositeSequenceableLoaderFactory loaderFactory = new DefaultCompositeSequenceableLoaderFactory();
    private List<ChunkSampleStream<DefaultSabrChunkSource>> sampleStreams = new ArrayList<>();
    private SequenceableLoader compositeLoader = loaderFactory.empty();
    @Nullable private Callback callback;
    /** Null until the first tracks are selected: a later selection goes on where the player is. */
    @Nullable private SabrStart start;

    SabrMediaPeriod(SabrManifest manifest, DataSource.Factory dataSourceFactory, @Nullable TransferListener transferListener,
                    LoadErrorHandlingPolicy loadErrorHandlingPolicy, MediaSourceEventListener.EventDispatcher eventDispatcher,
                    DrmSessionEventListener.EventDispatcher drmEventDispatcher, Allocator allocator) {
        this.manifest = manifest;
        this.dataSourceFactory = dataSourceFactory;
        this.transferListener = transferListener;
        this.loadErrorHandlingPolicy = loadErrorHandlingPolicy;
        this.eventDispatcher = eventDispatcher;
        this.drmEventDispatcher = drmEventDispatcher;
        this.allocator = allocator;
        this.trackGroups = createTrackGroups(manifest);
    }

    private static TrackGroupArray createTrackGroups(SabrManifest manifest) {
        TrackGroup[] groups = new TrackGroup[manifest.adaptationSets.size()];

        for (int i = 0; i < groups.length; i++) {
            AdaptationSet adaptationSet = manifest.adaptationSets.get(i);
            Format[] formats = new Format[adaptationSet.representations.size()];

            for (int j = 0; j < formats.length; j++) {
                formats[j] = adaptationSet.representations.get(j).format;
            }

            groups[i] = new TrackGroup(String.valueOf(i), formats);
        }

        return new TrackGroupArray(groups);
    }

    void release() {
        for (ChunkSampleStream<DefaultSabrChunkSource> sampleStream : sampleStreams) {
            sampleStream.release();
        }

        callback = null;
    }

    @Override
    public void prepare(Callback callback, long positionUs) {
        this.callback = callback;
        callback.onPrepared(this);
    }

    @Override
    public void maybeThrowPrepareError() {
        // Nothing is loaded to prepare
    }

    @Override
    public TrackGroupArray getTrackGroups() {
        return trackGroups;
    }

    @Override
    public long selectTracks(@NullableType ExoTrackSelection[] selections, boolean[] mayRetainStreamFlags,
                             @NullableType SampleStream[] streams, boolean[] streamResetFlags, long positionUs) {
        List<ChunkSampleStream<DefaultSabrChunkSource>> selectedStreams = new ArrayList<>();

        // The streams let go first: a track's new one has the same SABR stream (see SabrManifest#getSabrStream)
        for (int i = 0; i < selections.length; i++) {
            if (streams[i] == null) {
                continue;
            }

            ChunkSampleStream<DefaultSabrChunkSource> stream = castStream(streams[i]);

            if (selections[i] == null || !mayRetainStreamFlags[i]) {
                stream.release();
                streams[i] = null;
            } else {
                stream.getChunkSource().updateTrackSelection(selections[i]);
                selectedStreams.add(stream);
            }
        }

        if (start == null) {
            start = new SabrStart(hasPicture(selections) ? positionUs : 0);
        } else {
            start.selectAgain(hasPicture(selections), positionUs);
        }

        for (int i = 0; i < selections.length; i++) {
            if (streams[i] == null && selections[i] != null) {
                boolean isEarly = start.isOpen() && typeOf(selections[i]) == C.TRACK_TYPE_AUDIO;
                ChunkSampleStream<DefaultSabrChunkSource> stream = createStream(selections[i], isEarly ? start.soundFromUs() : positionUs);
                streams[i] = stream;
                streamResetFlags[i] = true;
                selectedStreams.add(stream);
            }
        }

        sampleStreams = selectedStreams;
        List<List<Integer>> trackTypes = new ArrayList<>();

        for (ChunkSampleStream<DefaultSabrChunkSource> stream : selectedStreams) {
            trackTypes.add(Collections.singletonList(stream.primaryTrackType));
        }

        compositeLoader = loaderFactory.create(selectedStreams, trackTypes);

        return positionUs;
    }

    private boolean hasPicture(@NullableType ExoTrackSelection[] selections) {
        for (ExoTrackSelection selection : selections) {
            if (selection != null && typeOf(selection) == C.TRACK_TYPE_VIDEO) {
                return true;
            }
        }

        return false;
    }

    private int typeOf(ExoTrackSelection selection) {
        return manifest.adaptationSets.get(trackGroups.indexOf(selection.getTrackGroup())).type;
    }

    @SuppressWarnings("unchecked")
    private static ChunkSampleStream<DefaultSabrChunkSource> castStream(SampleStream stream) {
        return (ChunkSampleStream<DefaultSabrChunkSource>) stream;
    }

    private ChunkSampleStream<DefaultSabrChunkSource> createStream(ExoTrackSelection selection, long positionUs) {
        AdaptationSet adaptationSet = manifest.adaptationSets.get(trackGroups.indexOf(selection.getTrackGroup()));
        DataSource dataSource = dataSourceFactory.createDataSource();

        if (transferListener != null) {
            dataSource.addTransferListener(transferListener);
        }

        return new ChunkSampleStream<>(
                adaptationSet.type,
                /* embeddedTrackTypes= */ null,
                /* embeddedTrackFormats= */ null,
                new DefaultSabrChunkSource(manifest, adaptationSet, selection, dataSource),
                this,
                allocator,
                positionUs,
                DrmSessionManager.DRM_UNSUPPORTED,
                drmEventDispatcher,
                loadErrorHandlingPolicy,
                eventDispatcher,
                /* canReportInitialDiscontinuity= */ false,
                /* downloadExecutor= */ null);
    }

    @Override
    public void discardBuffer(long positionUs, boolean toKeyframe) {
        if (start != null && start.isOpen()) {
            return; // the player may still go back to the first picture
        }

        for (ChunkSampleStream<DefaultSabrChunkSource> sampleStream : sampleStreams) {
            sampleStream.discardBuffer(positionUs, toKeyframe);
        }
    }

    @Override
    public void reevaluateBuffer(long positionUs) {
        compositeLoader.reevaluateBuffer(positionUs);
    }

    @Override
    public boolean continueLoading(LoadingInfo loadingInfo) {
        return compositeLoader.continueLoading(loadingInfo);
    }

    @Override
    public boolean isLoading() {
        return compositeLoader.isLoading();
    }

    @Override
    public long getNextLoadPositionUs() {
        return compositeLoader.getNextLoadPositionUs();
    }

    @Override
    public long readDiscontinuity() {
        if (start == null || !start.isOpen()) {
            return C.TIME_UNSET;
        }

        long startUs = C.TIME_UNSET;

        for (ChunkSampleStream<DefaultSabrChunkSource> sampleStream : sampleStreams) {
            if (sampleStream.primaryTrackType == C.TRACK_TYPE_VIDEO) {
                startUs = start.decide(sampleStream.getChunkSource().getFirstSampleTimeUs());
            }
        }

        if (startUs != C.TIME_UNSET) {
            for (ChunkSampleStream<DefaultSabrChunkSource> sampleStream : sampleStreams) {
                // Back to the start in what is queued. Sound that hasn't come that far has nothing to go back to, and would be asked
                // for again: the player leaves out what is before the start.
                if (sampleStream.primaryTrackType == C.TRACK_TYPE_VIDEO || sampleStream.getBufferedPositionUs() > startUs) {
                    sampleStream.seekToUs(startUs);
                }
            }
        }

        return startUs;
    }

    @Override
    public long getBufferedPositionUs() {
        return compositeLoader.getBufferedPositionUs();
    }

    @Override
    public long seekToUs(long positionUs) {
        if (start != null) {
            start.cancel();
        }

        for (ChunkSampleStream<DefaultSabrChunkSource> sampleStream : sampleStreams) {
            sampleStream.seekToUs(positionUs);
        }

        return positionUs;
    }

    @Override
    public long getAdjustedSeekPositionUs(long positionUs, SeekParameters seekParameters) {
        for (ChunkSampleStream<DefaultSabrChunkSource> sampleStream : sampleStreams) {
            if (sampleStream.primaryTrackType == C.TRACK_TYPE_VIDEO) {
                return sampleStream.getAdjustedSeekPositionUs(positionUs, seekParameters);
            }
        }

        return positionUs;
    }

    @Override
    public void onContinueLoadingRequested(ChunkSampleStream<DefaultSabrChunkSource> source) {
        if (callback != null) {
            callback.onContinueLoadingRequested(this);
        }
    }
}

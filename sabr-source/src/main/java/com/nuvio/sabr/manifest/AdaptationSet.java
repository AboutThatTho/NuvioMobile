package com.nuvio.sabr.manifest;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Represents a set of interchangeable encoded versions of a media content component.
 */
public final class AdaptationSet {
    /**
     * The type of the adaptation set. One of the {@link androidx.media3.common.C}
     * {@code TRACK_TYPE_*} constants.
     */
    public final int type;

    /**
     * As the player response names it, e.g. "en-US (original)": null when it doesn't
     */
    @Nullable
    public final String language;

    /**
     * {@link Representation}s in the adaptation set.
     */
    public final List<Representation> representations;

    public AdaptationSet(int type, @Nullable String language, List<Representation> representations) {
        this.type = type;
        this.language = language;
        this.representations = Collections.unmodifiableList(representations);
    }
}

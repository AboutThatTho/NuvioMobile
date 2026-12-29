package com.nuvio.sabr.manifest;

import androidx.media3.common.Format;

/**
 * A SABR representation. Its media comes from the manifest's one URL, asked for by the format's id: it has no URL or index of its own.
 */
public final class Representation {
    public final Format format;
    /**
     * Whether its initialization data is asked for on its own, before its media
     */
    public final boolean hasInitialization;

    public Representation(Format format, boolean hasInitialization) {
        this.format = format;
        this.hasInitialization = hasInitialization;
    }

    public Representation copyWithFormat(Format format) {
        return new Representation(format, hasInitialization);
    }
}

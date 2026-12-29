package com.nuvio.sabr.parser.models;

import androidx.annotation.Nullable;

import androidx.media3.common.Format;
import com.nuvio.sabr.protos.misc.FormatId;
import com.liskovsoft.sharedutils.helpers.Helpers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class FormatSelector {
    public final String displayName;
    public final List<FormatId> formatIds = new ArrayList<>();
    public final List<Format> formats = new ArrayList<>();
    public final boolean discardMedia;

    public FormatSelector(String displayName, boolean discardMedia) {
        this(displayName, discardMedia, (FormatId[]) null);
    }

    public FormatSelector(String displayName, boolean discardMedia, FormatId... formatIds) {
        this.displayName = displayName;
        this.discardMedia = discardMedia;

        if (formatIds != null) {
            this.formatIds.addAll(Arrays.asList(formatIds));
        }
    }

    public FormatSelector(String displayName, boolean discardMedia, Format... formats) {
        this.displayName = displayName;
        this.discardMedia = discardMedia;

        if (formats != null) {
            for (Format format : formats) {
                this.formatIds.add(createFormatId(format));
            }
            this.formats.addAll(Arrays.asList(formats));
        }
    }

    public String getMimePrefix() {
        return null;
    }

    public boolean match(FormatId formatId, String mimeType) {
        return formatIds.contains(formatId)
                || (formatIds.isEmpty() && getMimePrefix() != null && mimeType != null && mimeType.toLowerCase().startsWith(getMimePrefix()))
                || Helpers.findFirst(formatIds, fmt -> fmt.hasItag() && formatId.hasItag() && fmt.getItag() == formatId.getItag()) != null;
    }

    public boolean isDiscardMedia() {
        return discardMedia;
    }

    public @Nullable Format getSelectedFormat() {
        return !formats.isEmpty() ? formats.get(0) : null;
    }

    public @Nullable FormatId getSelectedFormatId() {
        return !formatIds.isEmpty() ? formatIds.get(0) : null;
    }

    private static FormatId createFormatId(Format format) {
        SabrFormatMetadata metadata = SabrFormatMetadata.of(format);
        FormatId.Builder builder = FormatId.newBuilder()
                .setItag(metadata != null ? metadata.itag : Helpers.parseInt(format.id));

        if (metadata != null) {
            // Not given, it's left out: protobuf's 0 default is what GoogleVideo uses when YouTube does not provide it
            if (metadata.lastModified > 0) {
                builder.setLastModified(metadata.lastModified);
            }

            if (metadata.xTags != null && !metadata.xTags.isEmpty()) {
                builder.setXtags(metadata.xTags);
            }
        }

        return builder.build();
    }
}

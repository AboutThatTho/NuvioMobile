package com.nuvio.sabr.parser.parts;

import com.nuvio.sabr.parser.models.FormatSelector;
import com.nuvio.sabr.protos.misc.FormatId;

public class FormatInitializedSabrPart implements SabrPart {
    public final FormatId formatId;
    public final FormatSelector formatSelector;
    public final long endTimeMs;

    public FormatInitializedSabrPart(FormatId formatId, FormatSelector formatSelector, long endTimeMs) {
        this.formatId = formatId;
        this.formatSelector = formatSelector;
        this.endTimeMs = endTimeMs;
    }
}

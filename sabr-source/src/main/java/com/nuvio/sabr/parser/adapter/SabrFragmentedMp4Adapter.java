package com.nuvio.sabr.parser.adapter;

import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.mp4.FragmentedMp4Extractor;
import androidx.media3.extractor.text.SubtitleParser;

import com.liskovsoft.sharedutils.mylogger.Log;
import com.nuvio.sabr.parser.SabrStream;
import com.nuvio.sabr.parser.misc.SabrExtractorInput;

import java.io.IOException;

/**
 * Reads the MP4 media out of a SABR response
 */
public final class SabrFragmentedMp4Adapter extends FragmentedMp4Extractor {
    private static final String TAG = SabrFragmentedMp4Adapter.class.getSimpleName();
    private final SabrStream sabrStream;
    private final SabrExtractorInput extractorInput;

    public SabrFragmentedMp4Adapter(SabrStream sabrStream) {
        super(SubtitleParser.Factory.UNSUPPORTED);
        this.sabrStream = sabrStream;
        this.extractorInput = new SabrExtractorInput(sabrStream);
    }

    @Override
    public int read(ExtractorInput input, PositionHolder seekPosition) throws IOException {
        int result = RESULT_END_OF_INPUT;

        try {
            extractorInput.init(input);
            int read = super.read(extractorInput, seekPosition);
            // A live stream's init response that gave a sample: its formats came, the rest isn't read (see
            // SabrExtractorInput#endInitResponseAtSample). Kept apart till that returns: a backoff it throws leaves the result
            // unset, so the input is disposed below.
            result = read == RESULT_CONTINUE && extractorInput.endInitResponseAtSample() ? RESULT_END_OF_INPUT : read;
        } catch (IOException | IllegalStateException e) {
            IOException connectionError = SabrStream.getConnectionError(e);

            if (connectionError == null) {
                throw e;
            }

            // FIX: a retry would resume the response at a byte offset, which a SABR request can't do ("Unknown part
            // encountered"), and fail the playback. The chunk ends with the media it has instead: the next request
            // gets the segment again, and SabrSampleDeduplicator drops what is already queued.
            Log.e(TAG, "The response broke off: %s", e.getMessage());
            sabrStream.setResponseError(connectionError);
        } finally {
            if (result != RESULT_CONTINUE) {
                extractorInput.dispose();
            }
        }

        return result;
    }
}

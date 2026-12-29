package com.nuvio.sabr.parser.adapter;

import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.mkv.MatroskaExtractor;
import androidx.media3.extractor.text.SubtitleParser;

import com.liskovsoft.sharedutils.mylogger.Log;
import com.nuvio.sabr.parser.SabrStream;
import com.nuvio.sabr.parser.exceptions.BrokenResponseError;
import com.nuvio.sabr.parser.exceptions.SabrStreamError;
import com.nuvio.sabr.parser.misc.SabrExtractorInput;

import java.io.IOException;

/**
 * Reads the WebM media out of a SABR response
 */
public final class SabrMatroskaAdapter implements Extractor {
    private static final String TAG = SabrMatroskaAdapter.class.getSimpleName();
    private final MatroskaExtractor extractor =
            new MatroskaExtractor(SubtitleParser.Factory.UNSUPPORTED, MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES);
    private final SabrStream sabrStream;
    private final SabrExtractorInput extractorInput;

    public SabrMatroskaAdapter(SabrStream sabrStream) {
        this.sabrStream = sabrStream;
        this.extractorInput = new SabrExtractorInput(sabrStream, true); // a live WebM segment is a whole WebM file
    }

    @Override
    public boolean sniff(ExtractorInput input) {
        return true; // known by its format
    }

    @Override
    public void init(ExtractorOutput output) {
        extractor.init(output);
    }

    @Override
    public void seek(long position, long timeUs) {
        extractor.seek(position, timeUs);
    }

    @Override
    public void release() {
        extractor.release();
    }

    @Override
    public Extractor getUnderlyingImplementation() {
        return extractor;
    }

    @Override
    public int read(ExtractorInput input, PositionHolder seekPosition) throws IOException {
        int result = RESULT_END_OF_INPUT;

        try {
            extractorInput.init(input);
            int read = extractor.read(extractorInput, seekPosition);
            // A live stream's init response that gave a sample: its formats came, the rest isn't read (see
            // SabrExtractorInput#endInitResponseAtSample). Kept apart till that returns: a backoff it throws leaves the result
            // unset, so the input is disposed below.
            result = read == RESULT_CONTINUE && extractorInput.endInitResponseAtSample() ? RESULT_END_OF_INPUT : read;
        } catch (SabrStreamError | BrokenResponseError e) {
            // Swallowed below, it ended the chunk as if it had loaded, empty, and the app never heard of it
            throw e;
        } catch (Exception e) {
            Log.e(TAG, "User doing seek? %s: %s", e.getClass().getSimpleName(), e.getMessage());

            IOException connectionError = SabrStream.getConnectionError(e);

            if (connectionError != null) {
                // FIX: the connection broke in the middle of the response. A media network that stalls is left as after a
                // failed load (see DefaultSabrChunkSource.onChunkLoadCompleted).
                sabrStream.setResponseError(connectionError);
            }
        } finally {
            if (result != RESULT_CONTINUE) {
                extractorInput.dispose();
            }
        }

        return result;
    }
}

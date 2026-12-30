package com.nuvio.sabr;

import androidx.annotation.Nullable;

import com.nuvio.sabr.parser.exceptions.BrokenResponseError;
import com.nuvio.sabr.parser.exceptions.SabrStreamError;

/**
 * Tells a SABR stream's own errors from those of the connection
 */
public final class SabrErrors {
    private SabrErrors() {
    }

    /**
     * The media server refused the stream (its token, its session, its config), asked for a long wait, or sent what can't be read: the
     * same request gets the same answer. Asking again doesn't help, another client's streams may.
     */
    public static boolean isFatal(@Nullable Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SabrStreamError || cause instanceof BrokenResponseError) {
                return true;
            }
        }

        return false;
    }
}

package dev.ankicraft.anki;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.ClosedChannelException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

/** Why a call to AnkiConnect failed, sorted into the cases the player needs to tell apart. */
public final class AnkiException extends RuntimeException {
    public enum Kind {
        /** Nothing answered at the address: Anki is closed, or AnkiConnect isn't installed. */
        NOT_RUNNING,
        /** Anki didn't answer in time (for example, a modal dialog is open in Anki). */
        TIMEOUT,
        /** AnkiConnect wants an API key, or the configured one is wrong. */
        API_KEY,
        /** AnkiConnect is older than the API version this mod needs. */
        BAD_VERSION,
        /** AnkiConnect answered with an error message. */
        API_ERROR,
        /** Something answered, but not the way AnkiConnect does. */
        BAD_RESPONSE
    }

    private final Kind kind;
    private final String detail;

    public AnkiException(Kind kind, String detail) {
        this(kind, detail, null);
    }

    public AnkiException(Kind kind, String detail, Throwable cause) {
        super(kind + ": " + detail, cause);
        this.kind = kind;
        this.detail = detail;
    }

    public Kind kind() {
        return kind;
    }

    /** The human-readable part: AnkiConnect's own error text, the version found, and so on. */
    public String detail() {
        return detail;
    }

    /**
     * The AnkiException behind a failed future. Futures wrap it in a CompletionException, so
     * callers of {@code whenComplete}/{@code join} should pass whatever they got through this.
     */
    public static AnkiException unwrap(Throwable error) {
        Throwable t = error;
        while ((t instanceof CompletionException || t instanceof ExecutionException) && t.getCause() != null) {
            t = t.getCause();
        }
        if (t instanceof AnkiException anki) {
            return anki;
        }
        return new AnkiException(Kind.BAD_RESPONSE, String.valueOf(t.getMessage()), t);
    }

    /** Maps an HTTP-level failure (no AnkiConnect response at all) to a kind. */
    static AnkiException fromTransport(Throwable error) {
        Throwable t = error;
        while ((t instanceof CompletionException || t instanceof ExecutionException) && t.getCause() != null) {
            t = t.getCause();
        }
        if (t instanceof AnkiException anki) {
            return anki;
        }
        // Timeouts first: HttpConnectTimeoutException is also an IOException.
        if (t instanceof HttpTimeoutException) {
            return new AnkiException(Kind.TIMEOUT, String.valueOf(t.getMessage()), t);
        }
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof ConnectException || c instanceof ClosedChannelException) {
                return new AnkiException(Kind.NOT_RUNNING, "connection refused", t);
            }
        }
        if (t instanceof IOException) {
            return new AnkiException(Kind.NOT_RUNNING, String.valueOf(t.getMessage()), t);
        }
        return new AnkiException(Kind.BAD_RESPONSE, String.valueOf(t.getMessage()), t);
    }
}

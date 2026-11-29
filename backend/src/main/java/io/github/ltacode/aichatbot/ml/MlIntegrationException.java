package io.github.ltacode.aichatbot.ml;

public final class MlIntegrationException extends RuntimeException {
    public enum Kind {
        INVALID_REQUEST, INVALID_CONFIGURATION, CONNECTION_FAILURE, CONNECTION_TIMEOUT, RESPONSE_TIMEOUT,
        HTTP_CLIENT_ERROR, HTTP_SERVER_ERROR, UNEXPECTED_HTTP_RESPONSE, MALFORMED_JSON, INVALID_PREDICTION, INTERRUPTED
    }

    private final Kind kind;
    private final Integer httpStatus;

    MlIntegrationException(Kind kind, Integer httpStatus) {
        super("ML integration failure: " + kind + (httpStatus == null ? "" : " (HTTP " + httpStatus + ")"));
        this.kind = kind;
        this.httpStatus = httpStatus;
    }

    public Kind kind() {
        return kind;
    }

    public Integer httpStatus() {
        return httpStatus;
    }
}

package com.mkstudio.observability;

import java.util.Map;

@FunctionalInterface
public interface ErrorReporter {

    ErrorReporter NOOP = (throwable, tags) -> {
    };

    void captureException(Throwable throwable, Map<String, String> tags);
}

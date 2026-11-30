package com.printflow.assistant.llm;

/** Failure talking to an LLM provider. The message never contains the API key. */
public class LlmException extends RuntimeException {
    private final int upstreamStatus;
    private final boolean transientFailure;
    public LlmException(String m, int upstreamStatus, boolean transientFailure, Throwable c) { super(m, c); this.upstreamStatus = upstreamStatus; this.transientFailure = transientFailure; }
    public int upstreamStatus() { return upstreamStatus; }
    public boolean isTransient() { return transientFailure; }
}

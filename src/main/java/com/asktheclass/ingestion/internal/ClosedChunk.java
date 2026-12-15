package com.asktheclass.ingestion.internal;

public record ClosedChunk(long startMs, long endMs, String text, int tokenCount) {
}

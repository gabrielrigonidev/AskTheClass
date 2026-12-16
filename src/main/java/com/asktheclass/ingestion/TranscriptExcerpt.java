package com.asktheclass.ingestion;

/**
 * Raw transcript text of a time range, as said: the segments joined in order.
 */
public record TranscriptExcerpt(long startMs, long endMs, String text) {
}

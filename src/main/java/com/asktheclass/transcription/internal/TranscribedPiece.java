package com.asktheclass.transcription.internal;

/**
 * A transcribed piece of audio, placed on the lecture clock.
 *
 * @param text what was said, empty when the piece had no speech
 * @param transcriptionMs how long the transcription model took
 */
record TranscribedPiece(long startMs, long endMs, String text, long transcriptionMs) {
}

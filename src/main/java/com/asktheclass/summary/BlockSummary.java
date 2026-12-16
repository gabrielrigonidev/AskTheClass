package com.asktheclass.summary;

/**
 * The summary of one block of a lecture.
 *
 * @param blockIndex position of the block in the lecture, from 0
 * @param startMs start of the block
 * @param endMs end of the block; earlier than a full block for the last block of a finished
 * lecture
 * @param timestamp {@code startMs} formatted as {@code hh:mm:ss}
 */
public record BlockSummary(int blockIndex, long startMs, long endMs, String timestamp, String summary) {
}

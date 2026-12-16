package com.asktheclass.summary;

import com.asktheclass.shared.LectureId;

/**
 * Published when the summary of a block is stored.
 */
public record BlockSummarized(LectureId lectureId, BlockSummary summary) {
}

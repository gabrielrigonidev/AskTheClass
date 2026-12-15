package com.asktheclass.lecture;

import com.asktheclass.shared.LectureId;

/**
 * @param positionMs final position of the lecture clock
 */
public record LectureFinished(LectureId lectureId, long positionMs) {
}

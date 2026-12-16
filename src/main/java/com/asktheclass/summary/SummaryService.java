package com.asktheclass.summary;

import java.util.List;

import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.summary.internal.BlockSummaryRepository;
import org.springframework.stereotype.Service;

/**
 * Public API of the summary module: the block summaries written so far.
 */
@Service
public class SummaryService {

	private final LectureService lectures;

	private final BlockSummaryRepository summaries;

	SummaryService(LectureService lectures, BlockSummaryRepository summaries) {
		this.lectures = lectures;
		this.summaries = summaries;
	}

	/** The summaries of a lecture, in block order. Fails if the lecture does not exist. */
	public List<BlockSummary> list(LectureId lectureId) {
		lectures.get(lectureId);
		return summaries.findByLecture(lectureId);
	}

}

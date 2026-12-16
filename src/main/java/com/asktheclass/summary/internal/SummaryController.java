package com.asktheclass.summary.internal;

import java.util.List;
import java.util.UUID;

import com.asktheclass.shared.LectureId;
import com.asktheclass.summary.BlockSummary;
import com.asktheclass.summary.SummaryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SummaryController {

	private final SummaryService summaries;

	SummaryController(SummaryService summaries) {
		this.summaries = summaries;
	}

	/** The block summaries written so far, in lecture order. */
	@GetMapping("/lectures/{id}/summaries")
	List<BlockSummary> list(@PathVariable UUID id) {
		return summaries.list(LectureId.of(id));
	}

}

package com.asktheclass.summary.internal;

import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.lecture.LectureFinished;
import com.asktheclass.shared.AskTheClassProperties;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;

/**
 * Decides when blocks are summarized: a closed chunk that reaches past a block boundary
 * means the blocks before it are complete; a finished lecture also gets its partial last
 * block. Both run asynchronously and with no transaction, so a slow model never delays the
 * lecture nor holds a connection.
 */
@Component
class BlockSummaryTrigger {

	private final BlockSummarizer summarizer;

	private final Blocks blocks;

	BlockSummaryTrigger(BlockSummarizer summarizer, AskTheClassProperties properties) {
		this.summarizer = summarizer;
		this.blocks = new Blocks(properties.summary().blockMs());
	}

	@ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
	void on(ChunkCreated chunk) {
		summarizer.summarize(chunk.lectureId(), blocks.endedBy(chunk.endMs()));
	}

	@ApplicationModuleListener(propagation = Propagation.NOT_SUPPORTED)
	void on(LectureFinished finished) {
		summarizer.summarize(finished.lectureId(), blocks.ofFinished(finished.positionMs()));
	}

}

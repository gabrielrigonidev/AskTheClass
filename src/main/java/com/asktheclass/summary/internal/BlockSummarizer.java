package com.asktheclass.summary.internal;

import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

import com.asktheclass.ingestion.SegmentIngestionService;
import com.asktheclass.ingestion.TranscriptExcerpt;
import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import com.asktheclass.shared.Timestamps;
import com.asktheclass.summary.BlockSummarized;
import com.asktheclass.summary.BlockSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Summarizes the blocks of a lecture that have no summary yet, one model call per block.
 * <p>
 * The block text is the transcript segments that ended in the block, so the overlap
 * sentence repeated between chunks is summarized once. No transaction is open while the
 * model is called; the summary is stored and {@link BlockSummarized} published together,
 * in a short transaction afterwards.
 */
@Component
class BlockSummarizer {

	static final String SYSTEM = """
			You summarize one block of a lecture transcript for a student following the lecture live.

			Rules:
			- Use only the transcript. Do not add facts from your own knowledge.
			- A lecture topic, when given, only helps you read the transcript: do not summarize it or add facts from it.
			- Write 2 to 4 short bullet points, each starting with "- ", in at most 90 words in total.
			- Plain text: no other Markdown, no LaTeX.
			- Write in the language of the transcript.
			""";

	private static final Logger log = LoggerFactory.getLogger(BlockSummarizer.class);

	/** One lock per lecture stripe: two triggers of the same lecture never summarize a block twice. */
	private final ReentrantLock[] locks = new ReentrantLock[32];

	private final SegmentIngestionService ingestion;

	private final LectureService lectures;

	private final BlockSummaryRepository summaries;

	private final ChatClient chat;

	private final TransactionTemplate transaction;

	private final ApplicationEventPublisher events;

	BlockSummarizer(SegmentIngestionService ingestion, LectureService lectures, BlockSummaryRepository summaries,
			ChatClient.Builder chat, TransactionTemplate transaction, ApplicationEventPublisher events) {
		this.ingestion = ingestion;
		this.lectures = lectures;
		this.summaries = summaries;
		this.chat = chat.build();
		this.transaction = transaction;
		this.events = events;
		for (int i = 0; i < locks.length; i++) {
			locks[i] = new ReentrantLock();
		}
	}

	/** Summarizes each given block that has no summary yet and some speech in it. */
	void summarize(LectureId lectureId, Iterable<Blocks.Block> blocks) {
		ReentrantLock lock = locks[Math.floorMod(lectureId.hashCode(), locks.length)];
		lock.lock();
		try {
			Set<Integer> done = summaries.summarizedBlocks(lectureId);
			String topic = lectures.get(lectureId).topic();
			for (Blocks.Block block : blocks) {
				if (!done.contains(block.index())) {
					ingestion.textBetween(lectureId, block.startMs(), block.endMs())
						.ifPresent(text -> summarize(lectureId, topic, block, text));
				}
			}
		}
		finally {
			lock.unlock();
		}
	}

	private void summarize(LectureId lectureId, String topic, Blocks.Block block, TranscriptExcerpt text) {
		String context = (topic != null) ? "Lecture topic: %s\n\n".formatted(topic) : "";
		String user = context + "Lecture block from %s to %s:\n\n%s".formatted(Timestamps.format(block.startMs()),
				Timestamps.format(block.endMs()), text.text());
		ChatResponse response = chat.prompt().system(SYSTEM).user(user).call().chatResponse();
		String summary = (response != null && response.getResult() != null)
				? response.getResult().getOutput().getText() : null;
		if (summary == null || summary.isBlank()) {
			log.warn("The model returned no summary for block {} of lecture {}", block.index(), lectureId);
			return;
		}
		BlockSummary stored = new BlockSummary(block.index(), block.startMs(), block.endMs(),
				Timestamps.format(block.startMs()), summary.strip());
		Usage usage = response.getMetadata().getUsage();
		String model = response.getMetadata().getModel();
		transaction.executeWithoutResult(status -> {
			if (summaries.insert(lectureId, stored, (model != null && !model.isBlank()) ? model : "unknown",
					usage != null ? usage.getPromptTokens() : null,
					usage != null ? usage.getCompletionTokens() : null)) {
				events.publishEvent(new BlockSummarized(lectureId, stored));
			}
		});
	}

}

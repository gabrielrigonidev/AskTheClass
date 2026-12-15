package com.asktheclass;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.asktheclass.ingestion.ChunkCreated;
import com.asktheclass.shared.LectureId;
import com.asktheclass.simulator.ReplayPacer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;

@TestConfiguration(proxyBeanMethods = false)
public class TestReplayConfiguration {

	/** Replays a whole caption file without waiting between cues. */
	@Bean
	@Primary
	ReplayPacer instantReplayPacer() {
		return due -> {
		};
	}

	@Bean
	ChunkCreatedRecorder chunkCreatedRecorder() {
		return new ChunkCreatedRecorder();
	}

	public static class ChunkCreatedRecorder {

		private final Queue<ChunkCreated> events = new ConcurrentLinkedQueue<>();

		@EventListener
		void on(ChunkCreated event) {
			events.add(event);
		}

		public List<ChunkCreated> forLecture(LectureId lectureId) {
			return events.stream().filter(event -> event.lectureId().equals(lectureId)).toList();
		}

	}

}

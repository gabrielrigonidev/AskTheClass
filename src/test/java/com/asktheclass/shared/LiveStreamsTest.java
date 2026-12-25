package com.asktheclass.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

class LiveStreamsTest {

	private final LiveStreams<Integer> live = new LiveStreams<>();

	private final LectureId lecture = LectureId.of(UUID.randomUUID());

	@Test
	void deliversEveryItemEmittedFromManyThreadsAtOnce() throws Exception {
		List<Integer> received = new CopyOnWriteArrayList<>();
		Disposable stream = live.next(lecture).subscribe(received::add);
		int threads = 8;
		int perThread = 500;
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
			for (int t = 0; t < threads; t++) {
				int first = t * perThread;
				pool.submit(() -> {
					start.await();
					for (int i = 0; i < perThread; i++) {
						live.emit(lecture, first + i);
					}
					return null;
				});
			}
			start.countDown();
			pool.shutdown();
			assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
		}
		stream.dispose();

		assertThat(received).hasSize(threads * perThread).doesNotHaveDuplicates();
	}

	@Test
	void aStreamGetsItemsEvenIfAnotherOneClosedBeforeItSubscribed() {
		Flux<Integer> second = live.next(lecture);
		Disposable first = live.next(lecture).subscribe();
		first.dispose();

		List<Integer> received = new CopyOnWriteArrayList<>();
		Disposable stream = second.subscribe(received::add);
		live.emit(lecture, 1);
		stream.dispose();

		assertThat(received).containsExactly(1);
	}

	@Test
	void sendsNothingToClosedStreamsAndNothingToOtherLectures() {
		List<Integer> received = new CopyOnWriteArrayList<>();
		Disposable stream = live.next(lecture).subscribe(received::add);
		live.emit(LectureId.of(UUID.randomUUID()), 1);
		live.emit(lecture, 2);
		stream.dispose();
		live.emit(lecture, 3);

		assertThat(received).containsExactly(2);
		assertThat(live.next(lecture).take(Duration.ofMillis(50)).collectList().block()).isEmpty();
	}

}

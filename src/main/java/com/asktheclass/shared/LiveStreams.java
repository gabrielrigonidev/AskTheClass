package com.asktheclass.shared;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Pushes items, such as a new summary, to the streams a lecture has open at that moment.
 * <p>
 * Each lecture with open streams has one sink. A stream counts itself in when it subscribes and
 * out when it ends, both under the map's lock for that lecture, and the sink goes with its last
 * stream: a stream can never subscribe to a sink that another stream has just removed.
 * Emissions to a sink are serialized, because two transactions of one lecture can commit at the
 * same moment on different threads, and a sink refuses concurrent emissions.
 *
 * @param <T> the type of the items
 */
public final class LiveStreams<T> {

	private final Map<LectureId, Feed<T>> feeds = new ConcurrentHashMap<>();

	/** The items emitted for the lecture while the returned flux is subscribed. */
	public Flux<T> next(LectureId lectureId) {
		return Flux.defer(() -> feeds.compute(lectureId, (id, feed) -> (feed == null) ? Feed.<T>open() : feed.plus(1))
			.sink()
			.asFlux())
			.doFinally(signal -> feeds.computeIfPresent(lectureId,
					(id, feed) -> (feed.streams() == 1) ? null : feed.plus(-1)));
	}

	/** Sends the item to the lecture's open streams, if it has any. */
	public void emit(LectureId lectureId, T item) {
		Feed<T> feed = feeds.get(lectureId);
		if (feed != null) {
			synchronized (feed.sink()) {
				feed.sink().tryEmitNext(item);
			}
		}
	}

	/** A lecture's sink and how many streams it has; replaced, with the same sink, as they change. */
	private record Feed<T>(Sinks.Many<T> sink, int streams) {

		static <T> Feed<T> open() {
			return new Feed<>(Sinks.many().multicast().directBestEffort(), 1);
		}

		Feed<T> plus(int change) {
			return new Feed<>(sink, streams + change);
		}

	}

}

package com.asktheclass.qa.internal;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Answers being generated, each in a replaying sink: a client that opens the stream late, or
 * reconnects, gets the answer from its first token without a second model call. A finished
 * answer is removed only after it is stored, so a client always finds it in one place or the
 * other.
 */
@Component
class AnswerStreams {

	private final Map<UUID, Sinks.Many<AnswerEvent>> open = new ConcurrentHashMap<>();

	Sinks.Many<AnswerEvent> open(UUID questionId) {
		Sinks.Many<AnswerEvent> sink = Sinks.many().replay().all();
		open.put(questionId, sink);
		return sink;
	}

	Optional<Flux<AnswerEvent>> find(UUID questionId) {
		return Optional.ofNullable(open.get(questionId)).map(Sinks.Many::asFlux);
	}

	void close(UUID questionId) {
		open.remove(questionId);
	}

}

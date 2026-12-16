package com.asktheclass.qa.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.asktheclass.lecture.LectureService;
import com.asktheclass.shared.LectureId;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * Registers questions and serves their answer streams. The answer is generated once per
 * question, however many clients open its stream.
 */
@Service
class QuestionService {

	private final LectureService lectures;

	private final QuestionRepository questions;

	private final AnswerStreams streams;

	private final AnswerGenerator generator;

	QuestionService(LectureService lectures, QuestionRepository questions, AnswerStreams streams,
			AnswerGenerator generator) {
		this.lectures = lectures;
		this.questions = questions;
		this.streams = streams;
		this.generator = generator;
	}

	/**
	 * Fixes the lecture position the answer will use, stores the question and starts the
	 * answer on a virtual thread. The stream is open before this returns, so the first client
	 * can never miss a token.
	 */
	Question ask(LectureId lectureId, String studentId, String text) {
		long askedAtMs = lectures.currentPositionMs(lectureId);
		Question question = Question.pending(lectureId, studentId, askedAtMs, text.strip());
		questions.insert(question);
		Sinks.Many<AnswerEvent> sink = streams.open(question.id());
		Thread.ofVirtual().name("answer-" + question.id()).start(() -> generator.generate(question, sink));
		return question;
	}

	/**
	 * The answer as events: live from memory while it is generated, from the database once
	 * it is stored.
	 */
	Flux<AnswerEvent> stream(UUID questionId) {
		return streams.find(questionId).orElseGet(() -> stored(questionId));
	}

	private Flux<AnswerEvent> stored(UUID questionId) {
		Question question = questions.find(questionId).orElseThrow(() -> new QuestionNotFoundException(questionId));
		if (!question.status().isFinal()) {
			// Pending with no stream: generation died with a restart. It will not finish.
			questions.complete(questionId, QuestionStatus.FAILED, null, List.of(), null, null, null, null);
			return Flux.just(new AnswerEvent.Citations(List.of()),
					new AnswerEvent.Done(QuestionStatus.FAILED, null, null));
		}
		List<AnswerEvent> events = new ArrayList<>();
		if (question.answer() != null) {
			events.add(new AnswerEvent.Token(question.answer()));
		}
		events.add(new AnswerEvent.Citations(question.citations()));
		events.add(new AnswerEvent.Done(question.status(), question.promptTokens(), question.completionTokens()));
		return Flux.fromIterable(events);
	}

}

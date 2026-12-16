package com.asktheclass;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.ai.audio.transcription.AudioTranscription;
import org.springframework.ai.audio.transcription.AudioTranscriptionPrompt;
import org.springframework.ai.audio.transcription.AudioTranscriptionResponse;
import org.springframework.ai.audio.transcription.TranscriptionModel;
import org.springframework.ai.openai.OpenAiAudioTranscriptionOptions;

/**
 * A transcription model that returns the texts a test scripts, in order, and keeps the
 * options of every call. A scripted {@link #FAIL} makes that call throw, like a provider
 * that does not answer.
 */
public class ScriptedTranscriptionModel implements TranscriptionModel {

	public static final String FAIL = "<fail>";

	private final Deque<String> script = new ArrayDeque<>();

	private final List<OpenAiAudioTranscriptionOptions> calls = new CopyOnWriteArrayList<>();

	private final List<String> fileNames = new CopyOnWriteArrayList<>();

	/** The next calls return these texts, one per call. */
	public synchronized void script(String... texts) {
		script.clear();
		script.addAll(List.of(texts));
	}

	public synchronized void reset() {
		script.clear();
		calls.clear();
		fileNames.clear();
	}

	/** The options of each call so far, in order: model, language and prompt. */
	public List<OpenAiAudioTranscriptionOptions> calls() {
		return List.copyOf(calls);
	}

	/** The file name of each piece so far, from which the provider reads the format. */
	public List<String> fileNames() {
		return List.copyOf(fileNames);
	}

	@Override
	public synchronized AudioTranscriptionResponse call(AudioTranscriptionPrompt prompt) {
		calls.add((OpenAiAudioTranscriptionOptions) prompt.getOptions());
		fileNames.add(prompt.getInstructions().getFilename());
		String text = script.pollFirst();
		if (text == null) {
			throw new IllegalStateException("No transcription scripted for this call");
		}
		if (FAIL.equals(text)) {
			throw new IllegalStateException("The scripted provider did not answer");
		}
		return new AudioTranscriptionResponse(new AudioTranscription(text));
	}

}

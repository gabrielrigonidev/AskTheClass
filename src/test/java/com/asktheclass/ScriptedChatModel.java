package com.asktheclass;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * A chat model that streams the pieces a test scripts, counts its calls and keeps the
 * prompts it received. Like OpenAI, it reports token usage in a last response with no text.
 */
public class ScriptedChatModel implements ChatModel {

	public static final String MODEL = "scripted-chat-stub";

	private static final Function<Prompt, Flux<String>> DEFAULT = prompt -> Flux.just("The lecturer ", "covered ",
			"this ", "[C1].");

	private final AtomicInteger calls = new AtomicInteger();

	private final List<Prompt> prompts = new CopyOnWriteArrayList<>();

	private volatile Function<Prompt, Flux<String>> script = DEFAULT;

	/** The next calls stream these pieces. */
	public void replyWith(String... pieces) {
		script = prompt -> Flux.just(pieces);
	}

	/** The next calls stream what the script returns for their prompt. */
	public void replyWith(Function<Prompt, Flux<String>> script) {
		this.script = script;
	}

	public void reset() {
		calls.set(0);
		prompts.clear();
		script = DEFAULT;
	}

	public int calls() {
		return calls.get();
	}

	/** System and user text of the last prompt. */
	public String lastPrompt() {
		return prompts.getLast().getContents();
	}

	@Override
	public ChatResponse call(Prompt prompt) {
		String text = stream(prompt).map(ScriptedChatModel::textOf).collect(Collectors.joining()).block();
		return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
	}

	@Override
	public Flux<ChatResponse> stream(Prompt prompt) {
		calls.incrementAndGet();
		prompts.add(prompt);
		AtomicInteger pieces = new AtomicInteger();
		int promptTokens = prompt.getContents().length() / 4;
		Flux<ChatResponse> text = script.apply(prompt).map(piece -> {
			pieces.incrementAndGet();
			return new ChatResponse(List.of(new Generation(new AssistantMessage(piece))),
					ChatResponseMetadata.builder().model(MODEL).build());
		});
		Mono<ChatResponse> usage = Mono.fromSupplier(() -> new ChatResponse(List.of(), ChatResponseMetadata.builder()
			.model(MODEL)
			.usage(new DefaultUsage(promptTokens, pieces.get(), promptTokens + pieces.get()))
			.build()));
		return text.concatWith(usage);
	}

	private static String textOf(ChatResponse response) {
		return response.getResults().isEmpty() ? "" : response.getResult().getOutput().getText();
	}

}

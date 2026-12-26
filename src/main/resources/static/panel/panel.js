// AskTheClass floating panel: plain JavaScript over the public API, no build step.
// Every text from the server or the model is inserted with textContent, never as HTML.
"use strict";

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const CITATION = /\[\s*(C\d+(?:\s*[,;]\s*C\d+)*)\s*\]/g;
const CLOCK_MS = 1000;
const RETRY_MS = 2000;
const TRANSCRIPT_MS = 3000;
// A transcript paragraph gathers what was said in about 20 seconds.
const PARAGRAPH_MS = 20000;
const NO_SOUND_MS = 20000;
// A suggested question pops up for 20 seconds, at most once every 2 minutes.
const POPUP_MS = 20000;
const POPUP_GAP_MS = 120000;
const POPUPS = "asktheclass.popups";
const KINDS = { CLARIFY: "Clarify", DEEPER: "Go deeper", EXAMPLE: "Example", CONNECT: "Connect" };
const SAVED_FORM = "asktheclass.listen";
const MIT_EXAMPLE = {
	title: "Deep Learning for Natural Language: Embeddings",
	sourceUrl: "https://ocw.mit.edu/courses/15-773-hands-on-deep-learning-spring-2024/resources/15773-sp24-lecture-6-version-2_mp4/",
	topic: "Word embeddings: why one-hot vectors fall short, how word2vec and GloVe learn vectors that capture meaning, and contextual embeddings",
	glossary: "one-hot, STIE, word2vec, GloVe, Keras, embedding, co-occurrence matrix, transformer",
	source: "tab",
};

// Elements are looked up once: the floating window takes the panel out of this document, so
// document.getElementById would no longer find them.
const elements = new Map([...document.querySelectorAll("[id]")].map((element) => [element.id, element]));
const $ = (id) => elements.get(id);

const state = {
	lectureId: null,
	clockTimer: null,
	summaryStream: null,
	summaries: new Map(),
	unseenSummaries: 0,
	suggestionStream: null,
	suggestions: new Map(),
	unseenSuggestions: 0,
	suggestionsOpenedAt: 0,
	popupTimer: null,
	lastPopupAt: 0,
	listening: null,
	status: null,
	transcriptTimer: null,
	transcriptAfterMs: 0,
	transcriptBusy: false,
	paragraph: null,
	floating: null,
};

function formatMs(ms) {
	const seconds = Math.floor(ms / 1000);
	const pad = (n) => String(n).padStart(2, "0");
	return `${pad(Math.floor(seconds / 3600))}:${pad(Math.floor(seconds / 60) % 60)}:${pad(seconds % 60)}`;
}

function studentId() {
	let id = localStorage.getItem("asktheclass.studentId");
	if (!id) {
		id = "student-" + crypto.randomUUID().slice(0, 8);
		localStorage.setItem("asktheclass.studentId", id);
	}
	return id;
}

function showError(element, message) {
	element.textContent = message;
	element.hidden = !message;
}

/** The message of a Problem Details response, or the status line. */
async function problem(response) {
	try {
		const body = await response.json();
		return body.detail || body.title || `${response.status} ${response.statusText}`;
	} catch {
		return `${response.status} ${response.statusText}`;
	}
}

/** Only http and https links are followed. */
function safeLink(url) {
	try {
		const parsed = new URL(url);
		return parsed.protocol === "https:" || parsed.protocol === "http:" ? parsed.href : null;
	} catch {
		return null;
	}
}

// Lecture clock

async function refreshClock() {
	const response = await fetch(`/lectures/${state.lectureId}`);
	if (!response.ok) {
		showError($("setup-error"), await problem(response));
		return;
	}
	const lecture = await response.json();
	state.status = lecture.status;
	$("lecture-title").textContent = lecture.title;
	$("lecture-title").title = lecture.title;
	$("lecture-status").textContent = lecture.status;
	$("lecture-status").classList.toggle("live", lecture.status === "LIVE");
	$("lecture-time").textContent = formatMs(lecture.positionMs);
}

function follow(lectureId) {
	clearInterval(state.clockTimer);
	clearInterval(state.transcriptTimer);
	state.summaryStream?.close();
	state.suggestionStream?.close();
	state.lectureId = lectureId;
	state.status = null;
	state.summaries.clear();
	state.suggestions.clear();
	state.unseenSuggestions = 0;
	state.transcriptAfterMs = 0;
	state.paragraph = null;
	$("summaries").replaceChildren();
	$("suggestions").replaceChildren();
	$("new-suggestions").hidden = true;
	hidePopup();
	$("answers").replaceChildren();
	$("transcript").replaceChildren();
	$("answers-empty").hidden = false;
	$("summaries-empty").hidden = false;
	$("suggestions-empty").hidden = false;
	$("transcript-empty").hidden = false;
	$("heard").hidden = true;
	$("follow").open = false;
	$("lecture-id").value = lectureId;
	showError($("setup-error"), "");

	const url = new URL(location.href);
	url.searchParams.set("lecture", lectureId);
	history.replaceState(null, "", url);

	$("panel").hidden = false;
	$("float-button").disabled = false;
	refreshClock();
	state.clockTimer = setInterval(refreshClock, CLOCK_MS);
	followSummaries();
	followSuggestions();
	refreshTranscript();
	state.transcriptTimer = setInterval(refreshTranscript, TRANSCRIPT_MS);
	showListening();
}

// Questions and streamed answers

/** Asks a question; `onDone` gets the answer status and the answer card once it is complete. */
async function ask(text, onDone) {
	showError($("ask-error"), "");
	const response = await fetch(`/lectures/${state.lectureId}/questions`, {
		method: "POST",
		headers: { "Content-Type": "application/json", "X-Student-Id": studentId() },
		body: JSON.stringify({ text }),
	});
	if (!response.ok) {
		showError($("ask-error"), await problem(response));
		return;
	}
	const { questionId, askedAtMs } = await response.json();
	streamAnswer(addAnswer(text, askedAtMs), questionId, onDone);
}

function addAnswer(text, askedAtMs) {
	const item = $("answer-template").content.firstElementChild.cloneNode(true);
	item.querySelector(".asked-at").textContent = formatMs(askedAtMs);
	item.querySelector(".question-text").textContent = text;
	$("answers-empty").hidden = true;
	$("answers").prepend(item);
	return item;
}

function streamAnswer(item, questionId, onDone) {
	const answer = item.querySelector(".answer-text");
	let raw = "";
	const events = new EventSource(`/questions/${questionId}/stream`);
	// A reconnected stream replays the answer from its first token.
	events.addEventListener("open", () => {
		raw = "";
		answer.textContent = "";
	});
	events.addEventListener("token", (event) => {
		raw += JSON.parse(event.data).text;
		answer.textContent = raw;
	});
	events.addEventListener("citations", (event) => {
		renderCitations(item, raw, JSON.parse(event.data).citations);
	});
	events.addEventListener("done", (event) => {
		events.close();
		const { status } = JSON.parse(event.data);
		const notes = {
			NOT_COVERED: "Not covered yet: ask again once the lecturer gets there.",
			FAILED: "The answer could not be generated. Try again.",
		};
		item.querySelector(".answer-status").textContent = notes[status] ?? "";
		onDone?.(status, item);
	});
}

/** Replaces [C1] markers with buttons that show the span they cite; ids the server dropped disappear. */
function renderCitations(item, raw, citations) {
	const byId = new Map(citations.map((citation) => [citation.id, citation]));
	const answer = item.querySelector(".answer-text");
	answer.replaceChildren();
	let last = 0;
	for (const match of raw.matchAll(CITATION)) {
		answer.append(raw.slice(last, match.index).replace(/\s+$/, " "));
		for (const id of match[1].split(/\s*[,;]\s*/)) {
			const citation = byId.get(id);
			if (citation) {
				answer.append(citationButton(item, citation), " ");
			}
		}
		last = match.index + match[0].length;
	}
	answer.append(raw.slice(last));
}

function citationButton(item, citation) {
	const button = document.createElement("button");
	button.type = "button";
	button.className = "cite";
	button.textContent = `▶ ${citation.timestamp}`;
	button.title = `Show what was said at ${citation.timestamp}`;
	button.setAttribute("aria-expanded", "false");
	button.addEventListener("click", () => toggleQuote(item, citation, button));
	return button;
}

/**
 * Shows what was said in the cited span under the answer, so it can be checked without
 * leaving the lecture; the video link opens a new tab only on request.
 */
function toggleQuote(item, citation, button) {
	const quote = item.querySelector(".quote");
	const wasOpen = button.getAttribute("aria-expanded") === "true";
	item.querySelectorAll(".cite").forEach((other) => other.setAttribute("aria-expanded", "false"));
	if (wasOpen) {
		quote.hidden = true;
		return;
	}
	button.setAttribute("aria-expanded", "true");
	quote.querySelector(".quote-time").textContent = citation.source === "RECENT"
		? `Just said, from ${citation.timestamp}`
		: `From ${citation.timestamp} to ${formatMs(citation.endMs)}`;
	quote.querySelector(".quote-text").textContent = citation.text ?? "";
	quote.querySelector(".quote-text").hidden = !citation.text;
	const href = citation.link && safeLink(citation.link);
	const link = quote.querySelector(".quote-link");
	link.hidden = !href;
	if (href) {
		link.href = href;
		link.textContent = `Open the video at ${citation.timestamp}`;
	}
	quote.hidden = false;
}

// Transcript

async function refreshTranscript() {
	if (state.transcriptBusy) {
		return;
	}
	state.transcriptBusy = true;
	const lectureId = state.lectureId;
	let received = 0;
	try {
		for (let more = true; more && lectureId === state.lectureId;) {
			const response = await fetch(`/lectures/${lectureId}/transcript?afterMs=${state.transcriptAfterMs}`);
			if (!response.ok || lectureId !== state.lectureId) {
				return;
			}
			const page = await response.json();
			addTranscript(page.segments);
			received += page.segments.length;
			more = page.more;
		}
		// A finished lecture says nothing more.
		if (state.status === "FINISHED" && received === 0) {
			clearInterval(state.transcriptTimer);
		}
	} catch {
		// Tried again at the next tick.
	} finally {
		state.transcriptBusy = false;
	}
}

function addTranscript(segments) {
	if (segments.length === 0) {
		return;
	}
	const view = $("transcript-view");
	const atBottom = view.scrollTop + view.clientHeight >= view.scrollHeight - 40;
	for (const segment of segments) {
		if (state.paragraph && segment.startMs - state.paragraph.startMs < PARAGRAPH_MS) {
			state.paragraph.text.append(" " + segment.text);
		} else {
			const time = document.createElement("span");
			time.className = "transcript-time";
			time.textContent = segment.timestamp;
			const text = document.createElement("span");
			text.textContent = segment.text;
			const item = document.createElement("li");
			item.append(time, " ", text);
			$("transcript").append(item);
			state.paragraph = { startMs: segment.startMs, text };
		}
		state.transcriptAfterMs = Math.max(state.transcriptAfterMs, segment.endMs);
	}
	$("transcript-empty").hidden = true;
	if (atBottom) {
		view.scrollTop = view.scrollHeight;
	}
}

// Block summaries

function followSummaries() {
	const events = new EventSource(`/lectures/${state.lectureId}/summaries/stream`);
	state.summaryStream = events;
	// The server closes long streams; EventSource reconnects and gets the stored ones again.
	events.addEventListener("summary", (event) => addSummary(JSON.parse(event.data)));
}

function addSummary(summary) {
	if (state.summaries.has(summary.blockIndex)) {
		return;
	}
	const item = $("summary-template").content.firstElementChild.cloneNode(true);
	item.querySelector(".summary-range").textContent = `${summary.timestamp} – ${formatMs(summary.endMs)}`;
	const points = summary.summary.split("\n").map((line) => line.replace(/^\s*[-•*]\s*/, "").trim()).filter(Boolean);
	item.querySelector(".summary-points").replaceChildren(...points.map((point) => {
		const entry = document.createElement("li");
		entry.textContent = point;
		return entry;
	}));
	state.summaries.set(summary.blockIndex, item);
	const ordered = [...state.summaries.entries()].sort(([a], [b]) => b - a).map(([, element]) => element);
	$("summaries").replaceChildren(...ordered);
	$("summaries-empty").hidden = true;
	if ($("tab-summaries").getAttribute("aria-selected") !== "true") {
		state.unseenSummaries++;
		$("new-summaries").textContent = String(state.unseenSummaries);
		$("new-summaries").hidden = false;
	}
}

// Suggested questions

function followSuggestions() {
	const events = new EventSource(`/lectures/${state.lectureId}/suggestions/stream`);
	state.suggestionStream = events;
	// The stored suggestions arrive as soon as the stream opens, also after a reconnect:
	// only those that arrive later are new enough to pop up.
	events.addEventListener("open", () => {
		state.suggestionsOpenedAt = Date.now();
	});
	events.addEventListener("suggestion", (event) => addSuggestion(JSON.parse(event.data)));
}

function addSuggestion(suggestion) {
	if (state.suggestions.has(suggestion.id)) {
		return;
	}
	state.suggestions.set(suggestion.id, suggestion);
	if (suggestion.feedback === "DISMISSED") {
		return;
	}
	$("suggestions").prepend(suggestionCard(suggestion));
	$("suggestions-empty").hidden = true;
	const viewing = $("tab-suggestions").getAttribute("aria-selected") === "true";
	if (!viewing) {
		state.unseenSuggestions++;
		$("new-suggestions").textContent = String(state.unseenSuggestions);
		$("new-suggestions").hidden = false;
	}
	if (!viewing && Date.now() - state.suggestionsOpenedAt > 1500) {
		popUp(suggestion);
	}
}

/** A suggestion card; in the pop-up, its close button only closes the pop-up. */
function suggestionCard(suggestion, popup = false) {
	const item = $("suggestion-template").content.firstElementChild.cloneNode(true);
	item.dataset.id = suggestion.id;
	const time = item.querySelector(".suggestion-time");
	time.textContent = `▶ ${suggestion.timestamp}`;
	time.title = `Show what was said at ${suggestion.timestamp}`;
	time.setAttribute("aria-expanded", "false");
	const quoted = { source: "STORED", timestamp: suggestion.timestamp, endMs: suggestion.endMs, text: suggestion.quote,
		link: suggestion.link };
	time.addEventListener("click", () => toggleQuote(item, quoted, time));
	item.querySelector(".suggestion-kind").textContent = KINDS[suggestion.kind] ?? "";
	item.querySelector(".suggestion-text").textContent = suggestion.text;
	item.querySelector(".ask-it").addEventListener("click", () => askSuggestion(suggestion, item));
	const copy = item.querySelector(".copy-it");
	copy.addEventListener("click", () => copySuggestion(item, suggestion.text, copy));
	item.querySelector(".useful").addEventListener("click", () => giveFeedback(suggestion, "USEFUL"));
	item.querySelector(".not-useful").addEventListener("click", () => giveFeedback(suggestion, "NOT_USEFUL"));
	const dismiss = item.querySelector(".dismiss");
	if (popup) {
		item.classList.add("popped");
		dismiss.title = "Close";
		dismiss.setAttribute("aria-label", "Close");
		dismiss.addEventListener("click", hidePopup);
	} else {
		dismiss.addEventListener("click", () => giveFeedback(suggestion, "DISMISSED"));
	}
	showFeedback(item, suggestion.feedback);
	return item;
}

/** The cards of a suggestion: the one in the tab and, while it shows, the pop-up. */
function cardsOf(suggestion) {
	return [...$("panel").querySelectorAll(".suggestion")].filter((card) => card.dataset.id === suggestion.id);
}

function showFeedback(card, feedback) {
	card.querySelector(".useful").setAttribute("aria-pressed", String(feedback === "USEFUL"));
	card.querySelector(".not-useful").setAttribute("aria-pressed", String(feedback === "NOT_USEFUL"));
}

function showSuggestionStatus(suggestion, text) {
	cardsOf(suggestion).forEach((card) => {
		card.querySelector(".suggestion-status").textContent = text;
	});
}

async function giveFeedback(suggestion, feedback) {
	const response = await fetch(`/suggestions/${suggestion.id}/feedback`, {
		method: "PUT",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify({ feedback }),
	});
	if (!response.ok) {
		showSuggestionStatus(suggestion, await problem(response));
		return;
	}
	suggestion.feedback = feedback;
	if (feedback === "DISMISSED") {
		cardsOf(suggestion).forEach((card) => card.remove());
		if (!$("suggestion-popup").children.length) {
			hidePopup();
		}
		$("suggestions-empty").hidden = $("suggestions").children.length > 0;
		return;
	}
	cardsOf(suggestion).forEach((card) => showFeedback(card, feedback));
}

/** Asks the suggestion as a question: answered from the lecture, or a good one for the lecturer. */
function askSuggestion(suggestion, card) {
	if (card.classList.contains("popped")) {
		hidePopup();
	}
	selectTab("answers");
	ask(suggestion.text, (status, answer) => {
		const notes = {
			ANSWERED: "Answered from the lecture: see Answers.",
			NOT_COVERED: "Not covered yet: a good one to ask the lecturer.",
			FAILED: "The answer could not be generated. Try again.",
		};
		showSuggestionStatus(suggestion, notes[status] ?? "");
		if (status === "NOT_COVERED") {
			answer.querySelector(".answer-status").textContent = notes.NOT_COVERED;
		}
	});
}

/**
 * Copies the question, to paste in the chat of the lecture. The clipboard belongs to the
 * window the button is in, the floating one included; when it refuses, the text is selected
 * instead.
 */
async function copySuggestion(card, text, button) {
	const view = button.ownerDocument.defaultView ?? window;
	try {
		await view.navigator.clipboard.writeText(text);
		button.textContent = "Copied";
	} catch {
		const range = button.ownerDocument.createRange();
		range.selectNodeContents(card.querySelector(".suggestion-text"));
		view.getSelection().removeAllRanges();
		view.getSelection().addRange(range);
		button.textContent = "Press Ctrl+C";
	}
	setTimeout(() => {
		button.textContent = "Copy";
	}, 2000);
}

function popupsOn() {
	return localStorage.getItem(POPUPS) !== "off";
}

function popUp(suggestion) {
	if (!popupsOn() || Date.now() - state.lastPopupAt < POPUP_GAP_MS) {
		return;
	}
	state.lastPopupAt = Date.now();
	$("suggestion-popup").replaceChildren(suggestionCard(suggestion, true));
	$("suggestion-popup").hidden = false;
	schedulePopupHide();
}

function schedulePopupHide() {
	clearTimeout(state.popupTimer);
	state.popupTimer = setTimeout(hidePopup, POPUP_MS);
}

function hidePopup() {
	clearTimeout(state.popupTimer);
	$("suggestion-popup").hidden = true;
	$("suggestion-popup").replaceChildren();
}

function showPopupSetting() {
	const on = popupsOn();
	$("suggestion-popups").setAttribute("aria-pressed", String(on));
	$("suggestion-popups").textContent = on ? "Pop-ups on" : "Pop-ups off";
}

// Tabs

function selectTab(name) {
	for (const tab of ["answers", "suggestions", "transcript", "summaries"]) {
		const selected = tab === name;
		$(`tab-${tab}`).setAttribute("aria-selected", String(selected));
		$(`${tab}-view`).hidden = !selected;
	}
	if (name === "suggestions") {
		state.unseenSuggestions = 0;
		$("new-suggestions").hidden = true;
		hidePopup();
	}
	if (name === "summaries") {
		state.unseenSummaries = 0;
		$("new-summaries").hidden = true;
	}
	if (name === "transcript") {
		$("transcript-view").scrollTop = $("transcript-view").scrollHeight;
	}
}

// Floating window

/**
 * Moves the panel into an always-on-top window. Opened right after the share dialog, the
 * browser may refuse it for lack of a recent click: `automatic` then only reports false.
 */
async function openFloating(automatic = false) {
	const panel = $("panel");
	if (state.floating && !state.floating.closed) {
		return true;
	}
	if ("documentPictureInPicture" in window) {
		let floating;
		try {
			floating = await documentPictureInPicture.requestWindow({ width: 400, height: 640 });
		} catch (error) {
			if (automatic) {
				return false;
			}
			throw error;
		}
		state.floating = floating;
		for (const sheet of document.styleSheets) {
			const link = floating.document.createElement("link");
			link.rel = "stylesheet";
			link.href = sheet.href;
			floating.document.head.append(link);
		}
		floating.document.title = "AskTheClass";
		floating.document.body.className = "floating";
		floating.document.body.append(panel);
		floating.addEventListener("pagehide", () => {
			$("panel-home").append(panel);
			state.floating = null;
		});
		return true;
	}
	if (automatic) {
		return false;
	}
	const url = new URL(location.href);
	url.searchParams.set("popup", "1");
	window.open(url, "asktheclass-panel", "popup,width=400,height=640");
	return true;
}

// Replay

async function startReplay(form) {
	showError($("setup-error"), "");
	const data = new FormData(form);
	const created = await fetch("/lectures", {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify({ title: data.get("title"), sourceUrl: data.get("sourceUrl") || null }),
	});
	if (!created.ok) {
		showError($("setup-error"), await problem(created));
		return;
	}
	const { id } = await created.json();
	const upload = new FormData();
	upload.append("file", data.get("file"));
	const replay = await fetch(`/lectures/${id}/simulate?speed=${encodeURIComponent(data.get("speed"))}`, {
		method: "POST",
		body: upload,
	});
	if (!replay.ok) {
		showError($("setup-error"), await problem(replay));
		return;
	}
	$("replay").open = false;
	follow(id);
}

// Live audio: the page listens, sends each piece with speech in order, one at a time, and
// the panel follows the lecture it creates.

function glossaryTerms(text) {
	return text.split(/[,\n]/).map((term) => term.trim()).filter(Boolean);
}

/** The form's values, kept for the next lecture. */
function saveListenForm(data) {
	const values = Object.fromEntries(["title", "sourceUrl", "topic", "glossary", "source"].map((name) => [name, data.get(name) ?? ""]));
	localStorage.setItem(SAVED_FORM, JSON.stringify(values));
}

function fillListenForm(values) {
	const form = $("listen-form");
	for (const name of ["title", "sourceUrl", "topic", "glossary"]) {
		form.elements[name].value = typeof values[name] === "string" ? values[name] : "";
	}
	const source = values.source === "microphone" ? "microphone" : "tab";
	form.querySelector(`input[name="source"][value="${source}"]`).checked = true;
}

function restoreListenForm() {
	try {
		const saved = JSON.parse(localStorage.getItem(SAVED_FORM));
		if (saved && typeof saved === "object") {
			fillListenForm(saved);
		}
	} catch {
		localStorage.removeItem(SAVED_FORM);
	}
}

const LEVEL_BARS = 16;
const levels = new Array(LEVEL_BARS).fill(0);
$("level").append(...levels.map(() => document.createElement("i")));

/** A small waveform of the last sound levels, each from -60 dBFS (flat) to 0 dBFS (full height). */
function showLevel(rms) {
	const db = 20 * Math.log10(Math.max(rms, 1e-6));
	levels.push(Math.max(0, Math.min(1, (db + 60) / 60)));
	levels.shift();
	[...$("level").children].forEach((bar, index) => {
		bar.style.transform = `scaleY(${Math.max(0.12, levels[index]).toFixed(2)})`;
	});
}

/** What to do next once the capture runs: open the floating panel if it is not open, then play. */
function showNextStep(session, floated) {
	const play = session.source === "microphone" ? "start the lecture" : "play the video from its start";
	$("next-step-text").textContent = floated
		? `Listening. Now ${play}: the floating panel shows what it hears.`
		: `Listening. Now open the floating panel, then ${play}.`;
	$("next-float-button").hidden = floated;
	$("next-step").hidden = false;
}

async function startListening(form) {
	showError($("setup-error"), "");
	if (state.listening) {
		showError($("setup-error"), "Already listening: stop first");
		return;
	}
	const data = new FormData(form);
	const session = {
		lectureId: null, source: data.get("source"), queue: [], sending: false, stopping: false, failed: false,
		problem: null, started: false,
	};
	session.listener = new LiveAudio.Listener({
		onPiece: (piece) => {
			session.queue.push(piece);
			sendPieces(session);
		},
		onEnded: () => stopListening(),
		onLevel: showLevel,
	});
	try {
		await session.listener.start(data.get("source"));
	} catch (error) {
		showError($("setup-error"), error.name === "NotAllowedError" ? "Audio capture was not allowed" : error.message);
		return;
	}
	const created = await fetch("/lectures", {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify({
			title: data.get("title"),
			sourceUrl: data.get("sourceUrl") || null,
			topic: data.get("topic") || null,
			glossary: glossaryTerms(data.get("glossary")),
		}),
	});
	if (!created.ok) {
		await session.listener.stop();
		showError($("setup-error"), await problem(created));
		return;
	}
	saveListenForm(data);
	session.lectureId = (await created.json()).id;
	session.timer = setInterval(showListening, CLOCK_MS);
	state.listening = session;
	$("listen-form").hidden = true;
	follow(session.lectureId);
	sendPieces(session);
	// Opening the floating window needs a recent click; the share dialog may have taken too long.
	showNextStep(session, await openFloating(true));
}

async function sendPieces(session) {
	if (session.sending || !session.lectureId) {
		return;
	}
	session.sending = true;
	showListening();
	while (session.queue.length > 0 && !session.failed) {
		await sendPiece(session, session.queue[0]);
		session.queue.shift();
		showListening();
	}
	session.queue.length = 0;
	session.sending = false;
	showListening();
	session.idle?.();
}

/** Sends one piece; a network error or a server error is retried once. */
async function sendPiece(session, piece) {
	// An encoder failure falls back to WAV, which needs no encoder.
	const audio = await piece.audio.catch(() => LiveAudio.encodeWav(piece.samples));
	const fileName = audio.type === "audio/ogg" ? "piece.ogg" : "piece.wav";
	for (let attempt = 1; ; attempt++) {
		const body = new FormData();
		body.append("audio", audio, fileName);
		body.append("offsetMs", String(piece.offsetMs));
		let response = null;
		try {
			response = await fetch(`/lectures/${session.lectureId}/audio`, { method: "POST", body });
		} catch {
			// The server could not be reached: retried below.
		}
		if (response?.ok) {
			const { text } = await response.json();
			if (text) {
				// The first piece with speech starts the lecture.
				session.started = true;
				$("heard").textContent = text;
				$("heard").hidden = false;
			}
			session.problem = null;
			return;
		}
		if (response?.status === 503) {
			// No transcription model: nothing more can be transcribed.
			session.problem = await problem(response);
			session.failed = true;
			stopListening();
			return;
		}
		if (attempt > 1 || (response && response.status < 500)) {
			session.problem = response ? await problem(response) : "The server cannot be reached";
			return;
		}
		await new Promise((resolve) => setTimeout(resolve, RETRY_MS));
	}
}

/** Stops the capture, sends the pieces still waiting and finishes the lecture. */
async function stopListening() {
	const session = state.listening;
	if (!session || session.stopping) {
		return;
	}
	session.stopping = true;
	showListening();
	await session.listener.stop();
	if (session.sending || session.queue.length > 0) {
		await new Promise((resolve) => {
			session.idle = resolve;
			sendPieces(session);
		});
	}
	clearInterval(session.timer);
	// A lecture that never heard speech has not started, so there is nothing to finish.
	if (session.started) {
		await fetch(`/lectures/${session.lectureId}/finish`, { method: "POST" }).catch(() => {});
	}
	state.listening = null;
	showListening();
	$("next-step").hidden = true;
	$("listen-form").hidden = false;
	if (session.problem) {
		showError($("setup-error"), session.problem);
	}
	refreshClock();
}

function showListening() {
	const session = state.listening;
	const visible = Boolean(session) && session.lectureId === state.lectureId;
	$("listening").hidden = !visible;
	const silent = visible && !session.stopping && session.listener.silentForMs >= NO_SOUND_MS;
	$("listening-warning").hidden = !silent;
	if (silent) {
		$("listening-warning").textContent = session.source === "microphone"
			? "No sound from the microphone for 20 seconds."
			: "No sound from the tab for 20 seconds: is the video playing, and was the tab's audio shared?";
	}
	if (!visible) {
		return;
	}
	let status = session.stopping ? "Finishing the lecture…" : `Listening · ${formatMs(session.listener.heardMs)}`;
	const waiting = session.queue.length - (session.sending ? 1 : 0);
	if (waiting > 0) {
		status += ` · ${waiting} waiting`;
	}
	if (session.problem) {
		status += ` · ${session.problem}`;
	}
	$("listening-status").textContent = status;
	$("listening").classList.toggle("stopping", session.stopping);
	$("stop-listening").disabled = session.stopping;
}

// Wiring

$("follow-form").addEventListener("submit", (event) => {
	event.preventDefault();
	follow($("lecture-id").value.trim());
});

$("replay-form").addEventListener("submit", (event) => {
	event.preventDefault();
	startReplay(event.target);
});

$("listen-form").addEventListener("submit", (event) => {
	event.preventDefault();
	startListening(event.target);
});

$("stop-listening").addEventListener("click", () => stopListening());

window.addEventListener("beforeunload", (event) => {
	if (state.listening) {
		event.preventDefault();
	}
});

$("ask-form").addEventListener("submit", (event) => {
	event.preventDefault();
	const text = $("question").value.trim();
	if (text) {
		$("question").value = "";
		selectTab("answers");
		ask(text);
	}
});

$("question").addEventListener("keydown", (event) => {
	if (event.key === "Enter" && !event.shiftKey) {
		event.preventDefault();
		$("ask-form").requestSubmit();
	}
});

$("tab-answers").addEventListener("click", () => selectTab("answers"));
$("tab-transcript").addEventListener("click", () => selectTab("transcript"));
$("tab-summaries").addEventListener("click", () => selectTab("summaries"));
$("tab-suggestions").addEventListener("click", () => selectTab("suggestions"));
$("suggestion-popups").addEventListener("click", () => {
	localStorage.setItem(POPUPS, popupsOn() ? "off" : "on");
	if (!popupsOn()) {
		hidePopup();
	}
	showPopupSetting();
});
// A pop-up being read or used stays until the pointer or the focus leaves it.
$("suggestion-popup").addEventListener("pointerenter", () => clearTimeout(state.popupTimer));
$("suggestion-popup").addEventListener("pointerleave", schedulePopupHide);
$("suggestion-popup").addEventListener("focusin", () => clearTimeout(state.popupTimer));
$("suggestion-popup").addEventListener("focusout", schedulePopupHide);
showPopupSetting();
for (const button of [$("float-button"), $("next-float-button")]) {
	button.addEventListener("click", async () => {
		try {
			if (await openFloating() && state.listening) {
				showNextStep(state.listening, true);
			}
		} catch (error) {
			showError($("setup-error"), error.message);
		}
	});
}
$("mit-example").addEventListener("click", () => fillListenForm(MIT_EXAMPLE));
restoreListenForm();

const params = new URLSearchParams(location.search);
if (params.get("popup") === "1") {
	document.body.classList.add("popup");
}
const initial = params.get("lecture");
if (initial && UUID.test(initial)) {
	follow(initial);
}

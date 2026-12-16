// AskTheClass floating panel: plain JavaScript over the public API, no build step.
// Every text from the server or the model is inserted with textContent, never as HTML.
"use strict";

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const CITATION = /\[\s*(C\d+(?:\s*[,;]\s*C\d+)*)\s*\]/g;
const CLOCK_MS = 1000;
const RETRY_MS = 2000;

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
	listening: null,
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
	$("lecture-title").textContent = lecture.title;
	$("lecture-title").title = lecture.title;
	$("lecture-status").textContent = lecture.status;
	$("lecture-status").classList.toggle("live", lecture.status === "LIVE");
	$("lecture-time").textContent = formatMs(lecture.positionMs);
}

function follow(lectureId) {
	clearInterval(state.clockTimer);
	state.summaryStream?.close();
	state.lectureId = lectureId;
	state.summaries.clear();
	$("summaries").replaceChildren();
	$("answers").replaceChildren();
	$("answers-empty").hidden = false;
	$("summaries-empty").hidden = false;
	$("heard").hidden = true;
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
	showListening();
}

// Questions and streamed answers

async function ask(text) {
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
	streamAnswer(addAnswer(text, askedAtMs), questionId);
}

function addAnswer(text, askedAtMs) {
	const item = $("answer-template").content.firstElementChild.cloneNode(true);
	item.querySelector(".asked-at").textContent = formatMs(askedAtMs);
	item.querySelector(".question-text").textContent = text;
	$("answers-empty").hidden = true;
	$("answers").prepend(item);
	return item;
}

function streamAnswer(item, questionId) {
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
	});
}

/** Replaces [C1] markers with links to the moment they cite; ids the server dropped disappear. */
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
				answer.append(citationLink(citation), " ");
			}
		}
		last = match.index + match[0].length;
	}
	answer.append(raw.slice(last));
}

function citationLink(citation) {
	const href = citation.link && safeLink(citation.link);
	const element = document.createElement(href ? "a" : "span");
	element.className = "cite";
	element.textContent = `▶ ${citation.timestamp}`;
	element.title = citation.source === "RECENT" ? "Just said" : `From ${citation.timestamp}`;
	if (href) {
		element.href = href;
		element.target = "_blank";
		element.rel = "noopener noreferrer";
	}
	return element;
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

// Tabs

function selectTab(name) {
	for (const tab of ["answers", "summaries"]) {
		const selected = tab === name;
		$(`tab-${tab}`).setAttribute("aria-selected", String(selected));
		$(`${tab}-view`).hidden = !selected;
	}
	if (name === "summaries") {
		state.unseenSummaries = 0;
		$("new-summaries").hidden = true;
	}
}

// Floating window

async function openFloating() {
	const panel = $("panel");
	if ("documentPictureInPicture" in window) {
		const floating = await documentPictureInPicture.requestWindow({ width: 400, height: 640 });
		for (const sheet of document.styleSheets) {
			const link = floating.document.createElement("link");
			link.rel = "stylesheet";
			link.href = sheet.href;
			floating.document.head.append(link);
		}
		floating.document.title = "AskTheClass";
		floating.document.body.className = "floating";
		floating.document.body.append(panel);
		floating.addEventListener("pagehide", () => $("panel-home").append(panel));
	} else {
		const url = new URL(location.href);
		url.searchParams.set("popup", "1");
		window.open(url, "asktheclass-panel", "popup,width=400,height=640");
	}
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

async function startListening(form) {
	showError($("setup-error"), "");
	if (state.listening) {
		showError($("setup-error"), "Already listening: stop first");
		return;
	}
	const data = new FormData(form);
	const session = { lectureId: null, queue: [], sending: false, stopping: false, failed: false, problem: null, started: false };
	session.listener = new LiveAudio.Listener({
		onPiece: (piece) => {
			session.queue.push(piece);
			sendPieces(session);
		},
		onEnded: () => stopListening(),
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
	session.lectureId = (await created.json()).id;
	session.timer = setInterval(showListening, CLOCK_MS);
	state.listening = session;
	$("listen").open = false;
	follow(session.lectureId);
	sendPieces(session);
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
	if (session.problem) {
		showError($("setup-error"), session.problem);
	}
	refreshClock();
}

function showListening() {
	const session = state.listening;
	const visible = Boolean(session) && session.lectureId === state.lectureId;
	$("listening").hidden = !visible;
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
$("tab-summaries").addEventListener("click", () => selectTab("summaries"));
$("float-button").addEventListener("click", () => openFloating().catch((error) => showError($("setup-error"), error.message)));

const params = new URLSearchParams(location.search);
if (params.get("popup") === "1") {
	document.body.classList.add("popup");
}
const initial = params.get("lecture");
if (initial && UUID.test(initial)) {
	follow(initial);
}

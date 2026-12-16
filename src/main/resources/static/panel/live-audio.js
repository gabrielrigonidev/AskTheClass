// Live audio: captures the sound of a tab or a microphone and cuts it into pieces of about
// 15 seconds, at a pause, so no word is split. Pieces with no speech are skipped. Each piece
// is encoded as Opus in Ogg, about 45 KB for 15 seconds, or as WAV (480 KB) where the browser
// has no Opus encoder.
"use strict";

const LiveAudio = (() => {
	const RATE = 16000;
	const BLOCK_MS = 100;
	const MIN_PIECE_BLOCKS = 10000 / BLOCK_MS;
	const MAX_PIECE_BLOCKS = 20000 / BLOCK_MS;
	// A pause: 300 ms quieter than a third of the piece's median level, or near silence.
	const PAUSE_BLOCKS = 3;
	const PAUSE_RATIO = 0.3;
	const SILENCE_RMS = 0.003;
	// Speech: about -40 dBFS. A piece with less than half a second of it is not sent.
	const SPEECH_RMS = 0.01;
	const MIN_SPEECH_BLOCKS = 5;
	// Any sound at all: a muted or paused tab sends exact zeros.
	const SOUND_RMS = 0.0005;

	function rms(samples) {
		let sum = 0;
		for (const sample of samples) {
			sum += sample * sample;
		}
		return Math.sqrt(sum / samples.length);
	}

	function median(values) {
		const sorted = [...values].sort((a, b) => a - b);
		return sorted[Math.floor(sorted.length / 2)];
	}

	/** 16-bit PCM mono WAV. */
	function encodeWav(samples) {
		const view = new DataView(new ArrayBuffer(44 + samples.length * 2));
		ascii(view, 0, "RIFF");
		view.setUint32(4, 36 + samples.length * 2, true);
		ascii(view, 8, "WAVEfmt ");
		view.setUint32(16, 16, true);
		view.setUint16(20, 1, true);
		view.setUint16(22, 1, true);
		view.setUint32(24, RATE, true);
		view.setUint32(28, RATE * 2, true);
		view.setUint16(32, 2, true);
		view.setUint16(34, 16, true);
		ascii(view, 36, "data");
		view.setUint32(40, samples.length * 2, true);
		samples.forEach((sample, i) => {
			const clipped = Math.max(-1, Math.min(1, sample));
			view.setInt16(44 + i * 2, clipped < 0 ? clipped * 0x8000 : clipped * 0x7fff, true);
		});
		return new Blob([view], { type: "audio/wav" });
	}

	function ascii(view, offset, text) {
		[...text].forEach((c, i) => view.setUint8(offset + i, c.charCodeAt(0)));
	}

	// Opus in Ogg (RFC 7845). Opus counts time in 48 kHz samples whatever the input rate.
	const OPUS = { codec: "opus", sampleRate: RATE, numberOfChannels: 1, bitrate: 24000 };
	const OPUS_RATE = 48000;
	// The encoder delay that players skip: libopus's 6.5 ms look-ahead.
	const PRE_SKIP = 312;
	const SERIAL = 0x41544321;
	const FIRST_PAGE = 0x02;
	const LAST_PAGE = 0x04;

	const CRC_TABLE = Uint32Array.from({ length: 256 }, (_, i) => {
		let crc = i << 24;
		for (let bit = 0; bit < 8; bit++) {
			crc = crc & 0x80000000 ? (crc << 1) ^ 0x04c11db7 : crc << 1;
		}
		return crc >>> 0;
	});

	function crc32(bytes) {
		let crc = 0;
		for (const byte of bytes) {
			crc = ((crc << 8) ^ CRC_TABLE[((crc >>> 24) ^ byte) & 0xff]) >>> 0;
		}
		return crc;
	}

	/** Lacing values: a packet is split into 255-byte segments and ends with a shorter one. */
	function lacing(packet) {
		return [...Array(Math.floor(packet.length / 255)).fill(255), packet.length % 255];
	}

	function oggPage(packets, granule, sequence, flags) {
		const segments = packets.flatMap(lacing);
		const size = packets.reduce((total, packet) => total + packet.length, 0);
		const page = new Uint8Array(27 + segments.length + size);
		const view = new DataView(page.buffer);
		page.set([0x4f, 0x67, 0x67, 0x53]);
		view.setUint8(5, flags);
		view.setBigUint64(6, BigInt(granule), true);
		view.setUint32(14, SERIAL, true);
		view.setUint32(18, sequence, true);
		view.setUint8(26, segments.length);
		page.set(segments, 27);
		let offset = 27 + segments.length;
		for (const packet of packets) {
			page.set(packet, offset);
			offset += packet.length;
		}
		view.setUint32(22, crc32(page), true);
		return page;
	}

	function opusHead() {
		const view = new DataView(new ArrayBuffer(19));
		ascii(view, 0, "OpusHead");
		view.setUint8(8, 1);
		view.setUint8(9, 1);
		view.setUint16(10, PRE_SKIP, true);
		view.setUint32(12, RATE, true);
		return new Uint8Array(view.buffer);
	}

	function opusTags() {
		const vendor = "AskTheClass";
		const view = new DataView(new ArrayBuffer(16 + vendor.length + 4));
		ascii(view, 0, "OpusTags");
		view.setUint32(8, vendor.length, true);
		ascii(view, 12, vendor);
		return new Uint8Array(view.buffer);
	}

	let opusSupport;

	function opusSupported() {
		opusSupport ??= typeof AudioEncoder === "undefined"
			? Promise.resolve(false)
			: AudioEncoder.isConfigSupported(OPUS).then((support) => support.supported, () => false);
		return opusSupport;
	}

	async function encodeOpus(samples) {
		const packets = [];
		let failure = null;
		const encoder = new AudioEncoder({
			output: (chunk) => {
				const data = new Uint8Array(chunk.byteLength);
				chunk.copyTo(data);
				packets.push(data);
			},
			error: (error) => {
				failure = error;
			},
		});
		encoder.configure(OPUS);
		encoder.encode(new AudioData({
			format: "f32", sampleRate: RATE, numberOfChannels: 1, numberOfFrames: samples.length, timestamp: 0, data: samples,
		}));
		await encoder.flush();
		encoder.close();
		if (failure) {
			throw failure;
		}
		const pages = [oggPage([opusHead()], 0, 0, FIRST_PAGE), oggPage([opusTags()], 0, 1, 0)];
		// Pages of up to 50 packets (one second) and 255 lacing values. Each page carries the
		// time at its end; the last one carries the exact end, so the padding is trimmed.
		const frame = OPUS_RATE / 50;
		const end = PRE_SKIP + (samples.length * OPUS_RATE) / RATE;
		let granule = PRE_SKIP;
		for (let first = 0; first < packets.length;) {
			let count = 0;
			let segments = 0;
			while (first + count < packets.length && count < 50 && segments + lacing(packets[first + count]).length <= 255) {
				segments += lacing(packets[first + count]).length;
				count++;
			}
			const last = first + count === packets.length;
			granule = last ? end : granule + count * frame;
			pages.push(oggPage(packets.slice(first, first + count), granule, pages.length, last ? LAST_PAGE : 0));
			first += count;
		}
		return new Blob(pages, { type: "audio/ogg" });
	}

	/** Opus in Ogg where the browser can encode it, WAV otherwise. */
	async function encode(samples) {
		return (await opusSupported()) ? encodeOpus(samples) : encodeWav(samples);
	}

	/** Collects 100 ms blocks and cuts a piece at the first pause after 10 s, or by 20 s. */
	class PieceCutter {
		constructor(onPiece) {
			this.onPiece = onPiece;
			this.blocks = [];
			this.offsetSamples = 0;
			this.level = 0;
			this.lastSoundMs = 0;
		}

		/** How long the capture has had no sound at all, in milliseconds. */
		get silentForMs() {
			return this.heardMs - this.lastSoundMs;
		}

		/** Capture time so far, in milliseconds. */
		get heardMs() {
			const pending = this.blocks.reduce((total, block) => total + block.samples.length, 0);
			return Math.round(((this.offsetSamples + pending) * 1000) / RATE);
		}

		push(samples) {
			const level = rms(samples);
			this.blocks.push({ samples, rms: level });
			this.level = level;
			if (level >= SOUND_RMS) {
				this.lastSoundMs = this.heardMs;
			}
			if (this.blocks.length >= MAX_PIECE_BLOCKS) {
				this.cut(this.quietestBlock() + 1);
			} else if (this.blocks.length >= MIN_PIECE_BLOCKS && this.endsInPause()) {
				// Cut inside the pause: its last block opens the next piece.
				this.cut(this.blocks.length - 1);
			}
		}

		flush() {
			if (this.blocks.length > 0) {
				this.cut(this.blocks.length);
			}
		}

		endsInPause() {
			const threshold = Math.max(SILENCE_RMS, PAUSE_RATIO * median(this.blocks.map((block) => block.rms)));
			return this.blocks.slice(-PAUSE_BLOCKS).every((block) => block.rms < threshold);
		}

		quietestBlock() {
			let quietest = MIN_PIECE_BLOCKS - 1;
			for (let i = quietest; i < this.blocks.length; i++) {
				if (this.blocks[i].rms < this.blocks[quietest].rms) {
					quietest = i;
				}
			}
			return quietest;
		}

		cut(count) {
			const piece = this.blocks.slice(0, count);
			this.blocks = this.blocks.slice(count);
			const offsetMs = Math.round((this.offsetSamples * 1000) / RATE);
			const length = piece.reduce((total, block) => total + block.samples.length, 0);
			this.offsetSamples += length;
			const speech = piece.filter((block) => block.rms >= SPEECH_RMS).length;
			if (speech >= MIN_SPEECH_BLOCKS) {
				const samples = new Float32Array(length);
				let offset = 0;
				for (const block of piece) {
					samples.set(block.samples, offset);
					offset += block.samples.length;
				}
				this.onPiece({ offsetMs, durationMs: Math.round((length * 1000) / RATE), samples });
			}
		}
	}

	/** The sound of a tab (chosen in the browser's share dialog) or of a microphone. */
	async function capture(source) {
		if (source === "microphone") {
			return navigator.mediaDevices.getUserMedia({
				audio: { channelCount: 1, echoCancellation: false, noiseSuppression: false, autoGainControl: true },
			});
		}
		if (!navigator.mediaDevices?.getDisplayMedia) {
			throw new Error("This browser cannot capture a tab: use Chrome or Edge, or the microphone");
		}
		// Browsers only share a tab's audio together with its video; the video is not used.
		const stream = await navigator.mediaDevices.getDisplayMedia({
			video: true,
			// Tab audio is clean: processing meant for voice calls would only distort it.
			audio: { suppressLocalAudioPlayback: false, echoCancellation: false, noiseSuppression: false, autoGainControl: false },
			preferCurrentTab: false,
			selfBrowserSurface: "exclude",
			surfaceSwitching: "exclude",
		});
		if (stream.getAudioTracks().length === 0) {
			stream.getTracks().forEach((track) => track.stop());
			throw new Error("No audio was shared: choose a Chrome tab and keep \"Also share tab audio\" on");
		}
		return stream;
	}

	/**
	 * Listens to a tab or a microphone and calls onPiece for every piece with speech, in
	 * order, with its audio still being encoded; onLevel with the sound level (RMS) ten times
	 * a second; and onEnded when the browser stops the capture (the "Stop sharing" button).
	 */
	class Listener {
		constructor({ onPiece, onEnded, onLevel }) {
			this.onEnded = onEnded;
			this.onLevel = onLevel;
			this.cutter = new PieceCutter((piece) => onPiece({ ...piece, audio: encode(piece.samples) }));
			this.context = null;
			this.stream = null;
		}

		get heardMs() {
			return this.cutter.heardMs;
		}

		get silentForMs() {
			return this.cutter.silentForMs;
		}

		/** Call from a click: the share dialog and the audio context need the user's gesture. */
		async start(source) {
			this.context = new AudioContext();
			try {
				this.stream = await capture(source);
				await this.context.audioWorklet.addModule("piece-recorder.js");
				await this.context.resume();
			} catch (error) {
				this.release();
				throw error;
			}
			const input = this.context.createMediaStreamSource(new MediaStream(this.stream.getAudioTracks()));
			const recorder = new AudioWorkletNode(this.context, "piece-recorder");
			recorder.port.onmessage = (event) => {
				this.cutter.push(event.data);
				this.onLevel?.(this.cutter.level);
			};
			// The recorder must reach the destination to run; at zero gain nothing is played twice.
			const mute = new GainNode(this.context, { gain: 0 });
			input.connect(recorder).connect(mute).connect(this.context.destination);
			// A browser that only hears silence from the page swaps the sound card for a timer that
			// falls behind in a background tab, and the capture then loses audio. An inaudible
			// constant keeps the real sound card.
			const keepAlive = new ConstantSourceNode(this.context, { offset: 1e-5 });
			keepAlive.connect(this.context.destination);
			keepAlive.start();
			this.stream.getAudioTracks()[0].addEventListener("ended", () => this.onEnded());
		}

		/** Stops the capture and hands over the last piece. */
		async stop() {
			if (!this.context) {
				return;
			}
			this.release();
			this.cutter.flush();
		}

		release() {
			this.stream?.getTracks().forEach((track) => track.stop());
			this.stream = null;
			this.context?.close();
			this.context = null;
		}
	}

	return { Listener, PieceCutter, encodeWav, encodeOpus };
})();

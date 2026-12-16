// Audio worklet: mixes the captured sound to mono, resamples it to 16 kHz by averaging and
// posts it to the page in blocks of 100 ms.
"use strict";

const TARGET_RATE = 16000;
const BLOCK_SAMPLES = TARGET_RATE / 10;

class PieceRecorder extends AudioWorkletProcessor {
	constructor() {
		super();
		this.ratio = sampleRate / TARGET_RATE;
		this.position = 0;
		this.sum = 0;
		this.count = 0;
		this.block = new Float32Array(BLOCK_SAMPLES);
		this.filled = 0;
	}

	process(inputs) {
		const channels = inputs[0];
		if (channels.length === 0) {
			return true;
		}
		const frames = channels[0].length;
		for (let i = 0; i < frames; i++) {
			let value = 0;
			for (const channel of channels) {
				value += channel[i];
			}
			this.sum += value / channels.length;
			this.count++;
			this.position++;
			if (this.position >= this.ratio) {
				this.position -= this.ratio;
				this.block[this.filled++] = this.sum / this.count;
				this.sum = 0;
				this.count = 0;
				if (this.filled === BLOCK_SAMPLES) {
					this.port.postMessage(this.block, [this.block.buffer]);
					this.block = new Float32Array(BLOCK_SAMPLES);
					this.filled = 0;
				}
			}
		}
		return true;
	}
}

registerProcessor("piece-recorder", PieceRecorder);

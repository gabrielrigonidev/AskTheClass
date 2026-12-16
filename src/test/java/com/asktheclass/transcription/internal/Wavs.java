package com.asktheclass.transcription.internal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** WAV pieces for tests: 16-bit PCM mono silence, as the panel encodes speech. */
final class Wavs {

	private Wavs() {
	}

	static byte[] silence(int sampleRate, long durationMs) {
		int dataBytes = (int) (sampleRate * durationMs / 1000) * 2;
		return ByteBuffer.allocate(44 + dataBytes)
			.order(ByteOrder.LITTLE_ENDIAN)
			.put("RIFF".getBytes(StandardCharsets.US_ASCII))
			.putInt(36 + dataBytes)
			.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII))
			.putInt(16)
			.putShort((short) 1)
			.putShort((short) 1)
			.putInt(sampleRate)
			.putInt(sampleRate * 2)
			.putShort((short) 2)
			.putShort((short) 16)
			.put("data".getBytes(StandardCharsets.US_ASCII))
			.putInt(dataBytes)
			.array();
	}

}

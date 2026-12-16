package com.asktheclass.transcription.internal;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The duration of Opus audio in an Ogg file, read from its page headers: the granule
 * position of the last page, less the pre-skip that players drop, counts 48 kHz samples.
 */
final class OggOpusAudio {

	private static final int OPUS_RATE = 48_000;

	private static final int PAGE_HEADER = 27;

	private OggOpusAudio() {
	}

	static boolean matches(byte[] bytes) {
		return tag(bytes, 0, "OggS");
	}

	static long durationMs(byte[] bytes) {
		ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
		Integer preSkip = null;
		long granule = -1;
		int position = 0;
		while (position < bytes.length) {
			if (position + PAGE_HEADER > bytes.length || !tag(bytes, position, "OggS")) {
				throw new InvalidAudioException("The Ogg file is damaged");
			}
			int segments = Byte.toUnsignedInt(bytes[position + 26]);
			int body = position + PAGE_HEADER + segments;
			if (body > bytes.length) {
				throw new InvalidAudioException("The Ogg file is damaged");
			}
			int size = 0;
			for (int i = 0; i < segments; i++) {
				size += Byte.toUnsignedInt(bytes[position + PAGE_HEADER + i]);
			}
			if (body + size > bytes.length) {
				throw new InvalidAudioException("The Ogg file is incomplete");
			}
			if (preSkip == null) {
				if (size < 19 || !tag(bytes, body, "Opus") || !tag(bytes, body + 4, "Head")) {
					throw new InvalidAudioException("The Ogg file does not hold Opus audio");
				}
				preSkip = Short.toUnsignedInt(buffer.getShort(body + 10));
			}
			// -1 marks a page where no packet ends.
			long pageGranule = buffer.getLong(position + 6);
			if (pageGranule != -1) {
				granule = pageGranule;
			}
			position = body + size;
		}
		if (preSkip == null || granule <= preSkip) {
			throw new InvalidAudioException("The Ogg file has no audio");
		}
		return (granule - preSkip) * 1000 / OPUS_RATE;
	}

	private static boolean tag(byte[] bytes, int offset, String expected) {
		return offset + 4 <= bytes.length && new String(bytes, offset, 4, US_ASCII).equals(expected);
	}

}

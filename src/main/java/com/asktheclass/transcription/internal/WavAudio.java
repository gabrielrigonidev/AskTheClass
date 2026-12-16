package com.asktheclass.transcription.internal;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The format of a WAV piece, read from its header: enough to know how long it lasts and to
 * reject what is not 16-bit PCM.
 */
record WavAudio(int sampleRate, int channels, int bitsPerSample, long dataBytes) {

	private static final int PCM = 1;

	private static final int EXTENSIBLE = 0xFFFE;

	static boolean matches(byte[] bytes) {
		return tag(bytes, 0, "RIFF") && tag(bytes, 8, "WAVE");
	}

	long durationMs() {
		long bytesPerSecond = (long) sampleRate * channels * (bitsPerSample / 8);
		return dataBytes * 1000 / bytesPerSecond;
	}

	static WavAudio parse(byte[] bytes) {
		if (!matches(bytes)) {
			throw new InvalidAudioException("The audio is not a WAV file");
		}
		ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
		Integer format = null;
		int channels = 0;
		int sampleRate = 0;
		int bits = 0;
		long position = 12;
		while (position + 8 <= bytes.length) {
			int start = (int) position;
			long size = Integer.toUnsignedLong(buffer.getInt(start + 4));
			int body = start + 8;
			if (tag(bytes, start, "fmt ")) {
				if (size < 16 || body + 16 > bytes.length) {
					throw new InvalidAudioException("The WAV header is incomplete");
				}
				format = Short.toUnsignedInt(buffer.getShort(body));
				channels = Short.toUnsignedInt(buffer.getShort(body + 2));
				sampleRate = buffer.getInt(body + 4);
				bits = Short.toUnsignedInt(buffer.getShort(body + 14));
			}
			else if (tag(bytes, start, "data")) {
				if (format == null) {
					throw new InvalidAudioException("The WAV file has no format before its audio");
				}
				if ((format != PCM && format != EXTENSIBLE) || bits != 16) {
					throw new InvalidAudioException("The audio must be 16-bit PCM");
				}
				if (channels < 1 || channels > 8 || sampleRate < 8000 || sampleRate > 192_000) {
					throw new InvalidAudioException("Unsupported WAV format: " + channels + " channels at "
							+ sampleRate + " Hz");
				}
				// A writer that streams the file may leave the size unset: trust the bytes received.
				return new WavAudio(sampleRate, channels, bits, Math.min(size, bytes.length - body));
			}
			// Chunks are padded to an even size.
			position = body + size + (size & 1);
		}
		throw new InvalidAudioException("The WAV file has no audio");
	}

	private static boolean tag(byte[] bytes, int offset, String expected) {
		return offset + 4 <= bytes.length && new String(bytes, offset, 4, US_ASCII).equals(expected);
	}

}

package com.asktheclass.transcription.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class WavAudioTest {

	@Test
	void readsTheDurationOfA16BitMonoPiece() {
		WavAudio audio = WavAudio.parse(Wavs.silence(16_000, 15_000));

		assertThat(audio.sampleRate()).isEqualTo(16_000);
		assertThat(audio.channels()).isEqualTo(1);
		assertThat(audio.durationMs()).isEqualTo(15_000);
	}

	@Test
	void skipsChunksBeforeTheAudio() {
		byte[] plain = Wavs.silence(48_000, 2_000);
		byte[] list = chunk("LIST", "INFOISFT".getBytes(StandardCharsets.US_ASCII));
		// RIFF header and fmt chunk, then a LIST chunk, then the data chunk.
		byte[] withList = ByteBuffer.allocate(plain.length + list.length)
			.put(plain, 0, 36)
			.put(list)
			.put(plain, 36, plain.length - 36)
			.array();

		assertThat(WavAudio.parse(withList).durationMs()).isEqualTo(2_000);
	}

	@Test
	void trustsTheBytesWhenTheDataSizeWasLeftUnset() {
		byte[] wav = Wavs.silence(16_000, 1_000);
		ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1);

		assertThat(WavAudio.parse(wav).durationMs()).isEqualTo(1_000);
	}

	@Test
	void rejectsWhatIsNotA16BitPcmWav() {
		assertThatThrownBy(() -> WavAudio.parse("not audio at all".getBytes(StandardCharsets.US_ASCII)))
			.isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("not a WAV");

		byte[] eightBit = Wavs.silence(16_000, 1_000);
		ByteBuffer.wrap(eightBit).order(ByteOrder.LITTLE_ENDIAN).putShort(34, (short) 8);
		assertThatThrownBy(() -> WavAudio.parse(eightBit)).isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("16-bit PCM");

		byte[] headerOnly = new byte[36];
		System.arraycopy(Wavs.silence(16_000, 1_000), 0, headerOnly, 0, 36);
		assertThatThrownBy(() -> WavAudio.parse(headerOnly)).isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("no audio");
	}

	private static byte[] chunk(String id, byte[] body) {
		return ByteBuffer.allocate(8 + body.length)
			.order(ByteOrder.LITTLE_ENDIAN)
			.put(id.getBytes(StandardCharsets.US_ASCII))
			.putInt(body.length)
			.put(body)
			.array();
	}

}

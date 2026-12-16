package com.asktheclass.transcription.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

class OggOpusAudioTest {

	/** One second of a 440 Hz tone, encoded by the panel in Edge. */
	static byte[] toneFromThePanel() throws IOException {
		try (InputStream in = OggOpusAudioTest.class.getResourceAsStream("/audio/tone-1s.ogg")) {
			return in.readAllBytes();
		}
	}

	@Test
	void readsTheDurationOfAPieceEncodedByThePanel() throws IOException {
		byte[] ogg = toneFromThePanel();

		assertThat(OggOpusAudio.matches(ogg)).isTrue();
		assertThat(OggOpusAudio.durationMs(ogg)).isEqualTo(1_000);
		assertThat(AudioPiece.of(ogg).fileName()).isEqualTo("piece.ogg");
	}

	@Test
	void rejectsACutOrDamagedFile() throws IOException {
		byte[] ogg = toneFromThePanel();

		assertThatThrownBy(() -> OggOpusAudio.durationMs(Arrays.copyOf(ogg, ogg.length - 10)))
			.isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("incomplete");

		// Bytes after the last page that are not an Ogg page.
		byte[] trailing = Arrays.copyOf(ogg, ogg.length + 30);
		assertThatThrownBy(() -> OggOpusAudio.durationMs(trailing)).isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("damaged");
	}

	@Test
	void rejectsOggWithoutOpusOrWithoutAudio() throws IOException {
		byte[] ogg = toneFromThePanel();

		byte[] vorbis = ogg.clone();
		System.arraycopy("Vorb".getBytes(), 0, vorbis, 28, 4);
		assertThatThrownBy(() -> OggOpusAudio.durationMs(vorbis)).isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("does not hold Opus");

		// The first page only: the Opus header, with no audio after it.
		int firstPage = 27 + 1 + Byte.toUnsignedInt(ogg[27]);
		assertThatThrownBy(() -> OggOpusAudio.durationMs(Arrays.copyOf(ogg, firstPage)))
			.isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("no audio");
	}

	@Test
	void anythingElseIsNotAPieceOfAudio() {
		assertThatThrownBy(() -> AudioPiece.of("ID3 an mp3 file".getBytes())).isInstanceOf(InvalidAudioException.class)
			.hasMessageContaining("Opus in Ogg or 16-bit PCM WAV");
		assertThat(AudioPiece.of(Wavs.silence(16_000, 2_000))).satisfies(piece -> {
			assertThat(piece.fileName()).isEqualTo("piece.wav");
			assertThat(piece.durationMs()).isEqualTo(2_000);
		});
	}

}

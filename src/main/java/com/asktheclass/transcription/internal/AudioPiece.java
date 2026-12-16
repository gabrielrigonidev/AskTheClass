package com.asktheclass.transcription.internal;

/**
 * A piece of live audio in a format the transcription model reads: 16-bit PCM WAV, or Opus
 * in Ogg, ten times smaller. The duration comes from the file itself.
 *
 * @param fileName the name sent to the model, which reads the format from its extension
 */
record AudioPiece(byte[] bytes, String fileName, long durationMs) {

	static AudioPiece of(byte[] bytes) {
		if (OggOpusAudio.matches(bytes)) {
			return new AudioPiece(bytes, "piece.ogg", OggOpusAudio.durationMs(bytes));
		}
		if (WavAudio.matches(bytes)) {
			return new AudioPiece(bytes, "piece.wav", WavAudio.parse(bytes).durationMs());
		}
		throw new InvalidAudioException("The audio must be Opus in Ogg or 16-bit PCM WAV");
	}

}

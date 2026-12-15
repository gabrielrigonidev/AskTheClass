package com.asktheclass.shared;

import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.stereotype.Component;

/**
 * Counts tokens with the {@code cl100k_base} encoding, the one used by
 * {@code text-embedding-3-small}, so chunk sizes match what the embedding model sees.
 */
@Component
public class TokenCounter {

	private final Encoding encoding = Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

	public int count(String text) {
		return encoding.countTokens(text);
	}

}

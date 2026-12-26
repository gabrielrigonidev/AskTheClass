package com.asktheclass.suggestion;

import java.util.Locale;

/**
 * What a suggested question asks the lecturer for.
 */
public enum SuggestionKind {

	/** To explain a term or a claim used without a definition. */
	CLARIFY,

	/** Why or how something works. */
	DEEPER,

	/** An example of what was just said. */
	EXAMPLE,

	/** How it relates to something said earlier. */
	CONNECT;

	/** The kind a model named, in any case; {@link #DEEPER} when the name is unknown. */
	public static SuggestionKind parse(String name) {
		if (name != null) {
			try {
				return valueOf(name.strip().toUpperCase(Locale.ROOT));
			}
			catch (IllegalArgumentException ex) {
				// Falls through to the default.
			}
		}
		return DEEPER;
	}

}

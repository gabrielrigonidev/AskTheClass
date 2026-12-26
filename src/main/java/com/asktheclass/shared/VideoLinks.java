package com.asktheclass.shared;

import java.net.URI;

/**
 * Links that open a lecture's video at a moment, used by citations and suggested questions.
 */
public final class VideoLinks {

	private VideoLinks() {
	}

	/**
	 * The source URL at a moment: a {@code t} parameter for YouTube, a media fragment
	 * ({@code #t=}) otherwise; null when the lecture has no source URL.
	 */
	public static String at(String sourceUrl, long positionMs) {
		if (sourceUrl == null || sourceUrl.isBlank()) {
			return null;
		}
		long seconds = positionMs / 1000;
		String base = sourceUrl.strip();
		int fragment = base.indexOf('#');
		if (fragment >= 0) {
			base = base.substring(0, fragment);
		}
		String host;
		try {
			host = URI.create(base).getHost();
		}
		catch (IllegalArgumentException ex) {
			host = null;
		}
		if (host != null && (host.endsWith("youtube.com") || host.equals("youtu.be"))) {
			return base + (base.contains("?") ? "&" : "?") + "t=" + seconds + "s";
		}
		return base + "#t=" + seconds;
	}

}

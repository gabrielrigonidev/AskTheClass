package com.asktheclass.qa.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import com.asktheclass.retrieval.RetrievedChunk;
import com.asktheclass.retrieval.RetrievedChunk.Source;
import org.junit.jupiter.api.Test;

class CitationResolverTest {

	private static final UUID CHUNK = UUID.randomUUID();

	private static final Map<String, RetrievedChunk> SPANS = Map.of("C1",
			new RetrievedChunk(CHUNK, Source.STORED, 2_530_000, 2_600_000, "a", 0.3), "C2",
			new RetrievedChunk(null, Source.RECENT, 2_700_500, 2_720_000, "b", 0.4));

	private final CitationResolver resolver = new CitationResolver();

	@Test
	void resolvesCitedIdsToTimestampsAndLinks() {
		var citations = resolver.resolve("Both [C2] and [C1, C2], again [C1].", SPANS, "https://ocw.mit.edu/lec6");

		assertThat(citations).extracting(Citation::id).containsExactly("C2", "C1");
		assertThat(citations.get(0)).isEqualTo(new Citation("C2", Source.RECENT, null, 2_700_500, 2_720_000,
				"00:45:00", "https://ocw.mit.edu/lec6#t=2700", "b"));
		assertThat(citations.get(1).chunkId()).isEqualTo(CHUNK);
		assertThat(citations.get(1).timestamp()).isEqualTo("00:42:10");
	}

	@Test
	void dropsIdsThatWereNotInThePrompt() {
		assertThat(resolver.resolve("Invented [C7], real [C1][C3].", SPANS, null)).singleElement()
			.satisfies(citation -> {
				assertThat(citation.id()).isEqualTo("C1");
				assertThat(citation.link()).isNull();
			});
	}

	@Test
	void ignoresTextThatOnlyLooksLikeACitation() {
		assertThat(resolver.resolve("Section C1 and [see C1] are not citations.", SPANS, null)).isEmpty();
	}

	@Test
	void linksToTheMomentInTheSource() {
		assertThat(CitationResolver.link("https://www.youtube.com/watch?v=abc", 65_900))
			.isEqualTo("https://www.youtube.com/watch?v=abc&t=65s");
		assertThat(CitationResolver.link("https://youtu.be/abc", 65_000)).isEqualTo("https://youtu.be/abc?t=65s");
		assertThat(CitationResolver.link("https://example.org/lecture.mp4#old", 65_000))
			.isEqualTo("https://example.org/lecture.mp4#t=65");
		assertThat(CitationResolver.link(" ", 65_000)).isNull();
	}

}

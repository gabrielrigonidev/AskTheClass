package com.asktheclass.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VideoLinksTest {

	@Test
	void linksToTheMomentInTheSource() {
		assertThat(VideoLinks.at("https://www.youtube.com/watch?v=abc", 65_900))
			.isEqualTo("https://www.youtube.com/watch?v=abc&t=65s");
		assertThat(VideoLinks.at("https://youtu.be/abc", 65_000)).isEqualTo("https://youtu.be/abc?t=65s");
		assertThat(VideoLinks.at("https://example.org/lecture.mp4#old", 65_000))
			.isEqualTo("https://example.org/lecture.mp4#t=65");
		assertThat(VideoLinks.at(" ", 65_000)).isNull();
		assertThat(VideoLinks.at(null, 65_000)).isNull();
	}

}

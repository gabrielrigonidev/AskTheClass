package com.asktheclass.shared.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.asktheclass.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class PanelTest {

	@Autowired
	MockMvcTester mvc;

	@Test
	void servesThePanelAtItsOwnPath() {
		assertThat(mvc.get().uri("/panel")).hasStatus(HttpStatus.FOUND).hasRedirectedUrl("/panel/");
		assertThat(mvc.get().uri("/panel/")).hasForwardedUrl("/panel/index.html");
		assertThat(mvc.get().uri("/panel/index.html")).hasStatusOk().bodyText().contains("id=\"panel\"");
		assertThat(mvc.get().uri("/panel/panel.js")).hasStatusOk().bodyText()
			.contains("documentPictureInPicture", "/transcript?afterMs=", "/suggestions/stream");
		assertThat(mvc.get().uri("/panel/live-audio.js")).hasStatusOk().bodyText().contains("getDisplayMedia");
		assertThat(mvc.get().uri("/panel/piece-recorder.js")).hasStatusOk().bodyText().contains("registerProcessor");
	}

}

package com.asktheclass;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

public final class ApiTestSupport {

	private ApiTestSupport() {
	}

	/** Creates a lecture through the API and returns its id. */
	public static UUID createLecture(MockMvcTester mvc, String title) {
		MvcTestResult result = mvc.post()
			.uri("/lectures")
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"title": "%s"}
					""".formatted(title))
			.exchange();
		assertThat(result).hasStatus(HttpStatus.CREATED);
		String location = result.getResponse().getHeader("Location");
		return UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
	}

}

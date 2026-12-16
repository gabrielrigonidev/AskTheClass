package com.asktheclass;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class AskTheClassApplicationTests {

	@Autowired
	JdbcClient jdbc;

	@Test
	void appliesFlywayMigrations() {
		List<String> tables = jdbc.sql("""
				SELECT table_name FROM information_schema.tables
				WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
				""").query(String.class).list();

		assertThat(tables).contains("lecture", "event_publication", "transcript_segment", "chunk", "chunk_embedding");
	}

	@Test
	void installsPgvector() {
		long installed = jdbc.sql("SELECT count(*) FROM pg_extension WHERE extname = 'vector'")
			.query(Long.class)
			.single();

		assertThat(installed).isEqualTo(1);
	}

}

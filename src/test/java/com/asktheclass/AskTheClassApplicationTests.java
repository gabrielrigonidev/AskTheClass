package com.asktheclass;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class AskTheClassApplicationTests {

	@Autowired
	JdbcClient jdbc;

	@Test
	void appliesFlywayMigrations() {
		long lectures = jdbc.sql("select count(*) from lecture").query(Long.class).single();

		assertThat(lectures).isZero();
	}

	@Test
	void databaseProvidesPgvector() {
		long available = jdbc.sql("select count(*) from pg_available_extensions where name = 'vector'")
			.query(Long.class)
			.single();

		assertThat(available).isEqualTo(1);
	}

}

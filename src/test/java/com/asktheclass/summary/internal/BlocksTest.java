package com.asktheclass.summary.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.asktheclass.summary.internal.Blocks.Block;
import org.junit.jupiter.api.Test;

class BlocksTest {

	private final Blocks blocks = new Blocks(600_000);

	@Test
	void listsTheFullBlocksEndedByAPosition() {
		assertThat(blocks.endedBy(599_999)).isEmpty();
		assertThat(blocks.endedBy(600_000)).containsExactly(new Block(0, 0, 600_000));
		assertThat(blocks.endedBy(1_300_000)).containsExactly(new Block(0, 0, 600_000),
				new Block(1, 600_000, 1_200_000));
	}

	@Test
	void endsAFinishedLectureWithAPartialBlock() {
		assertThat(blocks.ofFinished(1_500_000)).containsExactly(new Block(0, 0, 600_000),
				new Block(1, 600_000, 1_200_000), new Block(2, 1_200_000, 1_500_000));
		assertThat(blocks.ofFinished(1_200_000)).hasSize(2);
		assertThat(blocks.ofFinished(0)).isEmpty();
	}

}

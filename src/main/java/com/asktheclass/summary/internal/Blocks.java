package com.asktheclass.summary.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a lecture into fixed-length blocks.
 */
record Blocks(long blockMs) {

	Blocks {
		if (blockMs <= 0) {
			throw new IllegalArgumentException("blockMs must be positive: " + blockMs);
		}
	}

	/** The full blocks that had ended by {@code positionMs}. */
	List<Block> endedBy(long positionMs) {
		List<Block> blocks = new ArrayList<>();
		for (int index = 0; (index + 1) * blockMs <= positionMs; index++) {
			blocks.add(new Block(index, index * blockMs, (index + 1) * blockMs));
		}
		return blocks;
	}

	/** Every block of a lecture that finished at {@code endMs}, the last one possibly partial. */
	List<Block> ofFinished(long endMs) {
		List<Block> blocks = new ArrayList<>(endedBy(endMs));
		long lastEnd = blocks.size() * blockMs;
		if (endMs > lastEnd) {
			blocks.add(new Block(blocks.size(), lastEnd, endMs));
		}
		return blocks;
	}

	record Block(int index, long startMs, long endMs) {
	}

}

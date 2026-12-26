package com.asktheclass.suggestion.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class WindowsTest {

	private final Windows windows = new Windows(180_000);

	@Test
	void listsTheWindowsThatHaveEndedFromTheFirstOneWithoutARound() {
		assertThat(windows.endedBy(179_999, 0)).isEmpty();
		assertThat(windows.endedBy(180_000, 0)).containsExactly(new Windows.Window(0, 0, 180_000));
		assertThat(windows.endedBy(600_000, 1)).containsExactly(new Windows.Window(1, 180_000, 360_000),
				new Windows.Window(2, 360_000, 540_000));
		assertThat(windows.endedBy(600_000, 3)).isEmpty();
	}

	@Test
	void rejectsAnEmptyWindow() {
		assertThatIllegalArgumentException().isThrownBy(() -> new Windows(0));
	}

}

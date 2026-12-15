package com.asktheclass.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class TimestampsTest {

	@Test
	void formatsMillisecondsAsHoursMinutesSeconds() {
		assertThat(Timestamps.format(0)).isEqualTo("00:00:00");
		assertThat(Timestamps.format(2_530_999)).isEqualTo("00:42:10");
		assertThat(Timestamps.format(3_723_004)).isEqualTo("01:02:03");
	}

	@Test
	void rejectsNegativePositions() {
		assertThatIllegalArgumentException().isThrownBy(() -> Timestamps.format(-1));
	}

}

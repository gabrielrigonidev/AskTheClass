package com.asktheclass.simulator.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.asktheclass.simulator.ReplayPacer;
import org.springframework.stereotype.Component;

@Component
class SleepingReplayPacer implements ReplayPacer {

	private final Clock clock;

	SleepingReplayPacer(Clock clock) {
		this.clock = clock;
	}

	@Override
	public void awaitUntil(Instant due) throws InterruptedException {
		Duration wait = Duration.between(clock.instant(), due);
		if (wait.isPositive()) {
			Thread.sleep(wait);
		}
	}

}

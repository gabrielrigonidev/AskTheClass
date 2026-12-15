package com.asktheclass.simulator;

import java.time.Instant;

/**
 * Waits until the next caption is due. Production sleeps; tests replay instantly.
 */
@FunctionalInterface
public interface ReplayPacer {

	void awaitUntil(Instant due) throws InterruptedException;

}

package com.asktheclass.lecture;

/**
 * Who sends the transcript of a live lecture. Set when the lecture starts and never
 * changed, so a lecture has a single writer.
 */
public enum LectureFeed {

	/** The simulator replays a caption file; the lecture finishes when the file ends. */
	REPLAY,

	/** An external client posts segments and finishes the lecture through the API. */
	EXTERNAL

}

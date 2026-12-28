/*
 * Copyright (c) 2026, OldBlood
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package oldblood.launcher;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * Whether the Standard client's own window is up. The client writes {@link #LINE} into its log
 * (.oldblood/logs/client.log) right after it has shown its window, so nothing in the client is needed
 * for this. Made just before the game is started: only what is written after that counts, never the
 * line of an earlier start. A log that can't be read means "not yet".
 */
final class GameWindow
{
	/** Logged by the client's RuneLite.main once its window is shown. */
	static final String LINE = "Client initialization took";
	/** The start of the game writes a few KB; more than this is never read at once. */
	private static final int MOST = 1 << 20;

	private final File log;
	private final long before;
	private boolean shown;

	GameWindow(File log)
	{
		this.log = log;
		this.before = log.length();
	}

	boolean shown()
	{
		if (shown)
		{
			return true;
		}
		try (RandomAccessFile f = new RandomAccessFile(log, "r"))
		{
			long length = f.length();
			// shorter than it was: the client began a new day's log
			long from = length < before ? 0 : before;
			byte[] data = new byte[(int) Math.min(MOST, length - from)];
			f.seek(from);
			f.readFully(data);
			shown = new String(data, StandardCharsets.UTF_8).contains(LINE);
		}
		catch (IOException notYet)
		{
			// no log yet, or it is being renamed
		}
		return shown;
	}
}

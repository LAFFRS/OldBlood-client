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

/**
 * "Change client" in the launcher's window, shown for as long as a remembered choice is being
 * followed. A press always forgets the remembered choice. Before the Standard client's start has
 * begun the box is shown at once; after that it is too late for this start, and the player is told
 * "You will be asked next time". No windows here, so this is tested without a screen.
 */
final class ChangeClient
{
	static final String LABEL = "Change client";
	static final String IN_A_MOMENT = "You will be asked in a moment";
	static final String NEXT_TIME = "You will be asked next time";

	enum Reply
	{
		/** The box is to be shown now. */
		ASK_NOW,
		/** The Standard client is starting already: asked at the next start. */
		ASK_NEXT_TIME
	}

	private final File settings;
	private boolean asked;
	private boolean starting;

	ChangeClient(File settings)
	{
		this.settings = settings;
	}

	/** As at the launcher's start: nothing pressed, nothing starting. For tests, which share one launcher. */
	synchronized void newStart()
	{
		asked = false;
		starting = false;
	}

	/** "Change client" was pressed. */
	synchronized Reply pressed()
	{
		ClientChoice.remember(settings, null);
		if (starting)
		{
			return Reply.ASK_NEXT_TIME;
		}
		asked = true;
		return Reply.ASK_NOW;
	}

	/** Whether the box is owed: pressed, and not shown yet. */
	synchronized boolean asked()
	{
		return asked;
	}

	/** Whether the box is owed, and it is being shown now: no longer owed. */
	synchronized boolean take()
	{
		boolean was = asked;
		asked = false;
		return was;
	}

	/**
	 * Called just before the Standard client's program is started. False when the box is owed
	 * instead (nothing may be started); true from when a press can only mean "next time".
	 */
	synchronized boolean beginStart()
	{
		if (asked)
		{
			return false;
		}
		starting = true;
		return true;
	}
}

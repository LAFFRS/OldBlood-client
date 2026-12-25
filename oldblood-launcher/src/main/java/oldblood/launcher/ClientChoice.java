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
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Properties;

/**
 * Which client the launcher starts: the Standard one (the RuneLite-based client, as always) or the
 * Custom one (the optional Godot client, Windows only, an alpha). The player is asked in a box; with
 * "Remember my choice" ticked the answer is kept in .oldblood/launcher.properties and the box is not
 * shown again until it is asked for ("Change client" in the launcher's window, or --choose).
 * No windows here: the box and the Custom client are handed in, so this can be tested without a screen.
 */
final class ClientChoice
{
	static final String STANDARD = "standard";
	static final String CUSTOM = "custom";
	private static final String KEY = "client";
	/**
	 * What closing the box with the X does: false closes the launcher without starting anything (the
	 * owner's decision), true would start the Standard client. The one line to change.
	 */
	static final boolean CLOSING_THE_BOX_STARTS_STANDARD = false;

	/** The line shown, with a big "Change client", before a remembered Custom client is started. */
	static final String STARTING_CUSTOM = "Starting the Custom Client...";
	/** How long that line stays before the Custom client is started. */
	static final long CUSTOM_WAIT_MILLIS = 4000;
	/** A remembered Custom client that ends with an error within this long of its start is forgotten. */
	static final long CUSTOM_WATCH_MILLIS = 20_000;

	/** A started program, as far as watching its first seconds goes. */
	interface Started
	{
		/** Its exit code when it ended within so many milliseconds, else null (still running). */
		Integer endedWithin(long millis) throws InterruptedException;
	}

	/**
	 * Waits (at most millis) to see whether the started Custom client ends with an error, and forgets the
	 * remembered choice when it does, so the next start asks again. Ending with code 0 is not an error:
	 * the Custom client's OldBlood.exe ends by itself some twelve seconds after it has opened the game,
	 * and at once when it hands over to a newer OldBlood.exe.
	 *
	 * @return true when the choice was forgotten
	 */
	static boolean forgetIfItEndedBadly(File settings, Started started, long millis)
	{
		try
		{
			Integer code = started.endedWithin(Math.max(0, millis));
			if (code != null && code != 0)
			{
				remember(settings, null);
				return true;
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
		return false;
	}

	/** The box the player answers in. */
	interface Box
	{
		/**
		 * Shows the two buttons and waits for an answer.
		 *
		 * @param problem one plain line about why the Custom client did not start, or null
		 * @param noCustom why the Custom client can't be offered here (its button is greyed), or null
		 * @param ticked whether "Remember my choice" starts ticked
		 */
		Answer ask(String problem, String noCustom, boolean ticked);

		/** One line about what is happening while the Custom client is fetched or started. */
		void working(String text);
	}

	/** The Custom client, as far as choosing goes. */
	interface Custom
	{
		/** Why it can't be offered on this PC (a few words for under the greyed button), or null when it can. */
		String unavailable();

		/** Fetches it if it isn't here yet and starts it. Returns null when it started, else one plain line saying why not. */
		String start();
	}

	static final class Answer
	{
		/** The box could not be shown (or, were closing it to mean Standard, was closed): the Standard client, and what is remembered stays as it is. */
		static final Answer CLOSED = new Answer(false, false);

		final boolean custom;
		final boolean remember;

		Answer(boolean custom, boolean remember)
		{
			this.custom = custom;
			this.remember = remember;
		}
	}

	private ClientChoice()
	{
	}

	/** The whole choosing step, as the launcher hands it in. */
	interface Step
	{
		/** True when the Custom client was started. */
		boolean run() throws Throwable;
	}

	/**
	 * Runs the choosing step so that nothing in it can ever stop the Standard client: whatever it
	 * throws (an Error too) is given to failed, and the answer is then "go on with the Standard client".
	 */
	static boolean safely(Step step, java.util.function.Consumer<Throwable> failed)
	{
		try
		{
			return step.run();
		}
		catch (Throwable t)
		{
			try
			{
				failed.accept(t);
			}
			catch (Throwable ignored)
			{
				// telling about it must not stop the Standard client either
			}
			return false;
		}
	}

	/**
	 * Decides, asking the player when nothing is remembered (or ask is set), and starts the Custom
	 * client when that is the choice. A Custom client that can't start is said in the box, which then
	 * offers the choice again, so the player is never left with nothing. A remembered Custom client that
	 * can't start is forgotten there and then: the next start asks again, whatever happens to this one.
	 *
	 * @return true when the Custom client was started (the launcher is done), false to go on with the Standard client
	 */
	static boolean decide(File settings, boolean ask, Custom custom, Box box)
	{
		String remembered = remembered(settings);
		String problem = null;
		if (!ask && STANDARD.equals(remembered))
		{
			return false;
		}
		if (!ask && CUSTOM.equals(remembered))
		{
			problem = custom.unavailable() != null ? "The Custom Client is not available on this PC." : null;
			if (problem == null)
			{
				box.working(STARTING_CUSTOM);
				problem = custom.start();
			}
			if (problem == null)
			{
				return true;
			}
			remember(settings, null);
			remembered = null;
		}
		for (; ; )
		{
			Answer answer = box.ask(problem, custom.unavailable(), remembered != null);
			if (answer == Answer.CLOSED)
			{
				return false;
			}
			if (!answer.custom)
			{
				remember(settings, answer.remember ? STANDARD : null);
				return false;
			}
			box.working("Getting the Custom Client ready...");
			problem = custom.unavailable() != null ? "The Custom Client is not available on this PC." : custom.start();
			if (problem == null)
			{
				remember(settings, answer.remember ? CUSTOM : null);
				return true;
			}
		}
	}

	/** The remembered choice (STANDARD or CUSTOM), or null when the player is to be asked. */
	static String remembered(File settings)
	{
		if (!settings.isFile())
		{
			return null;
		}
		Properties p = new Properties();
		try (InputStream in = Files.newInputStream(settings.toPath()))
		{
			p.load(in);
		}
		catch (IOException | IllegalArgumentException unreadable)
		{
			return null;
		}
		String v = p.getProperty(KEY, "").trim().toLowerCase();
		return v.equals(STANDARD) || v.equals(CUSTOM) ? v : null;
	}

	/** Keeps the choice, or forgets it when choice is null. Other lines in the file stay. A failure only means being asked again. */
	static void remember(File settings, String choice)
	{
		Properties p = new Properties();
		try
		{
			if (settings.isFile())
			{
				try (InputStream in = Files.newInputStream(settings.toPath()))
				{
					p.load(in);
				}
			}
			if (choice == null)
			{
				if (p.remove(KEY) == null)
				{
					return;
				}
			}
			else
			{
				p.setProperty(KEY, choice);
			}
			File dir = settings.getAbsoluteFile().getParentFile();
			if (dir != null)
			{
				dir.mkdirs();
			}
			try (OutputStream out = Files.newOutputStream(settings.toPath()))
			{
				p.store(out, "OldBlood launcher settings");
			}
		}
		catch (IOException | IllegalArgumentException e)
		{
			// asked again next time
		}
	}
}

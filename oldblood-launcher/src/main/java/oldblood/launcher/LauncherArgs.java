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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * What the launcher is started with. Its own arguments are taken out here and are never given to the
 * client, nor to another launcher: a launcher that takes over after an update may be an OLDER one
 * (the server went back a version) that doesn't know them and would hand them to the client.
 * What must survive a hand-over travels as -Doldblood.choose / -Doldblood.standard instead, which an
 * older launcher and the client both ignore.
 */
final class LauncherArgs
{
	/** A launcher gives these to the new launcher it starts after updating itself. */
	static final String REPLACE = "--oldblood-replace=";
	static final String WAIT = "--oldblood-wait=";
	/** Asks which client to start even when a choice is remembered. */
	static final String CHOOSE = "--choose";
	/** Answers "Standard Client" for this start: no box, nothing remembered, nothing forgotten. For scripts and tests. */
	static final String STANDARD = "--standard";
	static final String CHOOSE_PROPERTY = "oldblood.choose";
	static final String STANDARD_PROPERTY = "oldblood.standard";

	final String replace;
	final long waitFor;
	final boolean choose;
	final boolean standard;
	/** Everything else, for the client (e.g. --safe-mode). Never holds --choose or --standard. */
	final List<String> passOn;

	private LauncherArgs(String replace, long waitFor, boolean choose, boolean standard, List<String> passOn)
	{
		this.replace = replace;
		this.waitFor = waitFor;
		this.choose = choose;
		this.standard = standard;
		this.passOn = passOn;
	}

	/** @param property the system properties (System::getProperty) */
	static LauncherArgs parse(String[] args, Function<String, String> property)
	{
		String replace = null;
		long waitFor = -1;
		boolean choose = "true".equalsIgnoreCase(property.apply(CHOOSE_PROPERTY));
		boolean standard = "true".equalsIgnoreCase(property.apply(STANDARD_PROPERTY));
		List<String> passOn = new ArrayList<>();
		for (String arg : args)
		{
			if (arg.startsWith(REPLACE))
			{
				replace = arg.substring(REPLACE.length());
			}
			else if (arg.startsWith(WAIT))
			{
				try
				{
					waitFor = Long.parseLong(arg.substring(WAIT.length()));
				}
				catch (NumberFormatException e)
				{
					waitFor = -1;
				}
			}
			else if (arg.equalsIgnoreCase(CHOOSE))
			{
				choose = true;
			}
			else if (arg.equalsIgnoreCase(STANDARD))
			{
				standard = true;
			}
			else
			{
				passOn.add(arg);
			}
		}
		return new LauncherArgs(replace, waitFor, choose, standard, passOn);
	}

	/** Whether a setting given to this launcher as -Doldblood.x is the launcher's own, and so not for the client. */
	static boolean launcherOnly(String key)
	{
		return key.equals(CHOOSE_PROPERTY) || key.equals(STANDARD_PROPERTY) || key.equals("oldblood.customUrl");
	}

	/**
	 * The command that hands over to another launcher jar (newer or older): the oldblood.* settings,
	 * the two wishes as settings, the jar, the two hand-over arguments and the client's arguments.
	 */
	static List<String> handOver(String java, List<String[]> settings, String jar, String replaceTarget, long pid,
		boolean choose, boolean standard, List<String> passOn)
	{
		List<String> command = new ArrayList<>();
		command.add(java);
		for (String[] s : settings)
		{
			if (!s[0].equals(CHOOSE_PROPERTY) && !s[0].equals(STANDARD_PROPERTY))
			{
				command.add("-D" + s[0] + "=" + s[1]);
			}
		}
		if (choose)
		{
			command.add("-D" + CHOOSE_PROPERTY + "=true");
		}
		if (standard)
		{
			command.add("-D" + STANDARD_PROPERTY + "=true");
		}
		command.add("-jar");
		command.add(jar);
		command.add(REPLACE + replaceTarget);
		command.add(WAIT + pid);
		for (String arg : passOn)
		{
			if (!arg.equalsIgnoreCase(CHOOSE) && !arg.equalsIgnoreCase(STANDARD))
			{
				command.add(arg);
			}
		}
		return command;
	}
}

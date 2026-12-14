/*
 * Copyright (c) 2016-2017, Adam <Adam@sigterm.info>
 * Copyright (c) 2018, Tomas Slusny <slusnucky@gmail.com>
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
package net.runelite.client.rs;

import java.net.MalformedURLException;
import java.net.URL;
import javax.swing.SwingUtilities;
import lombok.RequiredArgsConstructor;
import net.runelite.api.ClientConfiguration;
import net.runelite.client.RuntimeConfig;
import net.runelite.client.RuntimeConfigLoader;
import net.runelite.client.oldblood.OldBlood;
import net.runelite.client.ui.FatalErrorDialog;

@RequiredArgsConstructor
class RSAppletStub implements ClientConfiguration
{
	private final RSConfig config;
	private final RuntimeConfigLoader runtimeConfigLoader;

	@Override
	public URL getCodeBase()
	{
		try
		{
			return new URL(config.getCodeBase());
		}
		catch (MalformedURLException ex)
		{
			return null;
		}
	}

	@Override
	public String getParameter(String name)
	{
		return config.getAppletProperties().get(name);
	}

	@Override
	public void onError(String code)
	{
		try
		{
			RuntimeConfig rtc = runtimeConfigLoader.get();
			if (rtc.showOutageMessage())
			{
				return;
			}
		}
		catch (Exception e)
		{
		}

		// OldBlood: these are about the OldBlood server, not Jagex's
		if (code.equals("error_game_js5connect"))
		{
			SwingUtilities.invokeLater(() ->
				new FatalErrorDialog("OldBlood is unable to connect to the OldBlood game server at " + OldBlood.host() + ". " +
					"The server might be offline or restarting; try again in a minute. If it is online, then either a " +
					"firewall is blocking OldBlood, or you don't have internet access.")
					.setTitle("OldBlood", "Unable to connect to the game server")
					.addHelpButtons()
					.open());
		}
		else if (code.equals("error_game_js5io"))
		{
			SwingUtilities.invokeLater(() ->
				new FatalErrorDialog("OldBlood is unable to download game updates from the OldBlood server. " +
					"This is likely due to a firewall blocking the connection. Try disabling your firewall, or use " +
					"a different network.")
					.setTitle("OldBlood", "Unable to connect to the game server")
					.addHelpButtons()
					.open());
		}
		else if (code.equals("error_game_invalidhost"))
		{
			SwingUtilities.invokeLater(() ->
				new FatalErrorDialog("The game refused the OldBlood server's address (" + OldBlood.host() + "), so it " +
					"could not start. This is a fault in this OldBlood version, not on your PC: please tell the OldBlood " +
					"team, and send them the client log (Open logs folder).")
					.setTitle("OldBlood", "The game could not start")
					.addHelpButtons()
					.open());
		}
		else if (code.equals("error_game_crash"))
		{
			SwingUtilities.invokeLater(() ->
				new FatalErrorDialog("The game has crashed. Crashes are most commonly caused by plugin hub plugins. " +
					"If you see this often, try starting OldBlood in safe mode to rule plugins out. The client log file " +
					"has more information about the crash.")
					.setTitle("OldBlood", "The game has crashed")
					.addHelpButtons()
					.open());
		}
		else
		{
			SwingUtilities.invokeLater(() ->
				new FatalErrorDialog("The game has crashed with the message: " + code)
					.setTitle("OldBlood", "The game has crashed")
					.addHelpButtons()
					.open());
		}
	}
}
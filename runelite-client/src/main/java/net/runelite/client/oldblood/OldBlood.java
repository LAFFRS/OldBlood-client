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
package net.runelite.client.oldblood;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;

/**
 * Where the OldBlood server is. The address comes from ONE setting, {@code oldblood.host}: the
 * build bundles runelite-client/oldblood.properties, and the launcher passes the same value as a
 * system property (which wins). Everything else (the jav_config, the gateway's port and login key,
 * the HD download) is asked from that host's HTTP port.
 */
@Slf4j
public final class OldBlood
{
	public static final String HOST_PROPERTY = "oldblood.host";
	public static final String HTTP_PORT_PROPERTY = "oldblood.httpPort";
	public static final String WEBSITE_PROPERTY = "oldblood.website";

	/**
	 * OldBlood's own folder (~/.oldblood): the client's settings and caches, the launcher's downloads
	 * and the HD add-on all live here, apart from the player's real RuneLite (~/.runelite).
	 */
	public static final File DIR = RuneLite.RUNELITE_DIR;

	/**
	 * The RuneLite Plugin Hub is off: OldBlood starts fresh, with only its own built-in plugins (and
	 * the OldBlood HD add-on, which has its own download). Nothing is fetched from the Hub, nothing
	 * listed in a profile's installed Hub plugins is loaded, and the Plugin Hub tab is hidden.
	 */
	public static final boolean PLUGIN_HUB = false;

	private static final Properties BUNDLED = new Properties();

	static
	{
		try (InputStream in = OldBlood.class.getResourceAsStream("oldblood.properties"))
		{
			if (in != null)
			{
				BUNDLED.load(in);
			}
		}
		catch (IOException e)
		{
			log.warn("unable to read the bundled oldblood.properties", e);
		}
	}

	private OldBlood()
	{
	}

	private static String setting(String key, String fallback)
	{
		String value = System.getProperty(key);
		if (value == null || value.trim().isEmpty())
		{
			value = BUNDLED.getProperty(key);
		}
		return value == null || value.trim().isEmpty() ? fallback : value.trim();
	}

	/** The server's host name, e.g. localhost or something.duckdns.org. */
	public static String host()
	{
		return setting(HOST_PROPERTY, "oldblood.duckdns.org");
	}

	public static int httpPort()
	{
		try
		{
			return Integer.parseInt(setting(HTTP_PORT_PROPERTY, "43705"));
		}
		catch (NumberFormatException e)
		{
			return 43705;
		}
	}

	/** http://host:port, with no trailing slash. */
	public static String httpBase()
	{
		String host = host();
		if (host.indexOf(':') >= 0 && !host.startsWith("["))
		{
			host = "[" + host + "]"; // an IPv6 literal
		}
		return "http://" + host + ":" + httpPort();
	}

	/** The website, with no trailing slash: the loading tips are among its files. */
	public static String website()
	{
		return setting(WEBSITE_PROPERTY, "https://old-blood.co.uk").replaceAll("/+$", "");
	}

	public static String javConfigUrl()
	{
		return httpBase() + "/gateway/jav_config.ws";
	}

	/** A file under the server's client-files resource, e.g. {@code api("gateway")}. */
	public static String api(String path)
	{
		return httpBase() + "/api/client-files/" + path;
	}
}

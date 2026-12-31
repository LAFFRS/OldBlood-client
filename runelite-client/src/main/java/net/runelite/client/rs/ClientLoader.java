/*
 * Copyright (c) 2016-2017, Adam <Adam@sigterm.info>
 * Copyright (c) 2018, Tomas Slusny <slusnucky@gmail.com>
 * Copyright (c) 2019 Abex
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

import com.google.common.base.Strings;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.RuntimeConfigLoader;
import net.runelite.client.oldblood.OldBlood;
import net.runelite.client.ui.FatalErrorDialog;
import net.runelite.client.ui.SplashScreen;
import net.runelite.http.api.RuneLiteAPI;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

@Slf4j
@SuppressWarnings({"deprecation"})
public class ClientLoader implements Supplier<Client>
{
	private static final int NUM_ATTEMPTS = 6;

	private final OkHttpClient okHttpClient;
	private final ClientConfigLoader clientConfigLoader;
	private final RuntimeConfigLoader runtimeConfigLoader;
	private final String javConfigUrl;

	private Object client;

	public ClientLoader(OkHttpClient okHttpClient, RuntimeConfigLoader runtimeConfigLoader, String javConfigUrl)
	{
		this.okHttpClient = okHttpClient;
		this.clientConfigLoader = new ClientConfigLoader(okHttpClient);
		this.runtimeConfigLoader = runtimeConfigLoader;
		this.javConfigUrl = javConfigUrl;
	}

	@Override
	public synchronized Client get()
	{
		if (client == null)
		{
			client = doLoad();
		}

		if (client instanceof Throwable)
		{
			throw new RuntimeException((Throwable) client);
		}
		return (Client) client;
	}

	private Object doLoad()
	{
		try
		{
			SplashScreen.stage(0, null, "Fetching client config");
			RSConfig config = downloadConfig();
			pointAtOldBlood(config);

			SplashScreen.stage(.2, null, "Fetching the OldBlood login key");
			GatewayInfo gateway = fetchGatewayInfo();

			SplashScreen.stage(.3, "Starting", "Starting OldBlood");

			Client rs = loadClient(config, gateway);

			SplashScreen.stage(.4, null, "Starting core classes");

			return rs;
		}
		catch (OutageException e)
		{
			return e;
		}
		catch (IOException | ClassNotFoundException | InstantiationException | IllegalAccessException | SecurityException e)
		{
			log.error("Error loading RS!", e);

			if (!checkOutages())
			{
				SwingUtilities.invokeLater(() -> FatalErrorDialog.showNetErrorWindow("loading the client", e));
			}
			return e;
		}
	}

	private RSConfig downloadConfig() throws IOException
	{
		// OldBlood: only ever the OldBlood server's jav_config; never Jagex's worlds or RuneLite's backup config.
		HttpUrl url = HttpUrl.get(javConfigUrl);
		IOException err = null;
		for (int attempt = 0; attempt < NUM_ATTEMPTS; attempt++)
		{
			try
			{
				RSConfig config = clientConfigLoader.fetch(url);

				if (Strings.isNullOrEmpty(config.getCodeBase()) || Strings.isNullOrEmpty(config.getInitialJar()) || Strings.isNullOrEmpty(config.getInitialClass()))
				{
					throw new IOException("Invalid or missing jav_config");
				}

				return config;
			}
			catch (IOException e)
			{
				log.info("Failed to get jav_config from host \"{}\" ({})", url.host(), e.getMessage());
				err = e;
				try
				{
					Thread.sleep(1000L * (attempt + 1));
				}
				catch (InterruptedException ie)
				{
					Thread.currentThread().interrupt();
					break;
				}
			}
		}

		throw new IOException("Cannot reach the OldBlood server at " + url.host() + ":" + url.port()
			+ ". Is it online? (" + (err == null ? "no answer" : err.getMessage()) + ")", err);
	}

	/**
	 * OldBlood: the game connects to the one OldBlood host setting, whatever address the server's
	 * jav_config names (its PUBLIC_HOST may be unset, which means 127.0.0.1). The OSRS client only
	 * accepts a Jagex domain or an IP address as its codebase ("invalidhost" otherwise), so the host
	 * name is looked up here, at every start: moving the server only needs its DNS record changed.
	 * URLs in the applet parameters that named the old host (the world list) follow the name.
	 */
	private static void pointAtOldBlood(RSConfig config) throws IOException
	{
		String host = OldBlood.host();
		String address = ipv4(host);
		HttpUrl codebase = HttpUrl.parse(config.getCodeBase());
		String oldHost = codebase == null ? null : codebase.host();
		config.setCodebase(codebase == null
			? "http://" + address + "/"
			: codebase.newBuilder().host(address).build().toString());
		if (oldHost != null)
		{
			for (Map.Entry<String, String> e : config.getAppletProperties().entrySet())
			{
				HttpUrl value = HttpUrl.parse(e.getValue());
				if (value != null && value.host().equals(oldHost))
				{
					e.setValue(value.newBuilder().host(host).build().toString());
				}
			}
		}
		log.info("OldBlood host {} ({}; jav_config named {})", host, address, oldHost);
	}

	private static String ipv4(String host) throws IOException
	{
		try
		{
			for (InetAddress a : InetAddress.getAllByName(host))
			{
				if (a instanceof Inet4Address)
				{
					return a.getHostAddress();
				}
			}
		}
		catch (UnknownHostException e)
		{
			throw new IOException("Cannot find the OldBlood server's address " + host + ". Check your internet connection.", e);
		}
		throw new IOException("The OldBlood server's address " + host + " has no IPv4 address.");
	}

	/** The gateway's game port and public login key, from the OldBlood server (or -D overrides). */
	private GatewayInfo fetchGatewayInfo() throws IOException
	{
		GatewayInfo info = new GatewayInfo();
		String url = OldBlood.api("gateway");
		IOException err = null;
		for (int attempt = 0; attempt < 3 && info.modulus == null; attempt++)
		{
			try (Response response = okHttpClient.newCall(new Request.Builder().url(url).build()).execute())
			{
				if (!response.isSuccessful() || response.body() == null)
				{
					throw new IOException("server answered " + response.code());
				}
				GatewayInfo fetched = RuneLiteAPI.GSON.fromJson(response.body().charStream(), GatewayInfo.class);
				if (fetched != null)
				{
					info = fetched;
				}
				if (info.modulus == null)
				{
					throw new IOException("the server has no gateway login key yet (start the gateway once)");
				}
			}
			catch (IOException | RuntimeException e)
			{
				err = e instanceof IOException ? (IOException) e : new IOException(e);
				log.info("Failed to get the gateway login key from {} ({})", url, e.getMessage());
			}
		}

		String modulus = System.getProperty("oldblood.modulus");
		if (!Strings.isNullOrEmpty(modulus))
		{
			info.modulus = modulus.trim();
		}
		String port = System.getProperty("oldblood.gatewayPort");
		if (!Strings.isNullOrEmpty(port))
		{
			info.port = Integer.parseInt(port.trim());
		}
		if (info.modulus == null || !info.modulus.matches("[0-9a-fA-F]{64,}") || info.port <= 0 || info.port > 65535)
		{
			throw new IOException("Cannot get the OldBlood login key from " + url
				+ (err == null ? "" : " (" + err.getMessage() + ")"), err);
		}
		return info;
	}

	/** GET /api/client-files/gateway: {"port": 43595, "modulus": "abc..."}. */
	private static class GatewayInfo
	{
		int port;
		String modulus;
	}

	private Client loadClient(RSConfig config, GatewayInfo gateway) throws ClassNotFoundException, IllegalAccessException, InstantiationException
	{
		String initialClass = config.getInitialClass();
		OldBloodClassLoader loader = new OldBloodClassLoader(ClientLoader.class.getClassLoader(), gateway.modulus, gateway.port);
		Class<?> clientClass = loader.loadClass(initialClass);

		Client rs = (Client) clientClass.newInstance();
		CartSeats.setClient(rs);
		BodyColours.add(loader);
		rs.setConfiguration(new RSAppletStub(config, runtimeConfigLoader));

		log.info("injected-client {}, OldBlood gateway port {}", rs.getBuildID(), gateway.port);

		return rs;
	}

	private static class OutageException extends RuntimeException
	{
		private OutageException(Throwable cause)
		{
			super(cause);
		}
	}

	private boolean checkOutages()
	{
		// OldBlood: RuneLite's outage notices are about Jagex's servers, not the OldBlood server.
		return false;
	}
}

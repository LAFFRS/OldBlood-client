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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class GameWindowTest
{
	private static final String SHOWN = "2026-12-28 11:47:28 GMT [main] INFO  net.runelite.client.RuneLite - Client initialization took 2675ms. Uptime: 3371ms\n";
	private static final String STARTING = "2026-12-28 11:47:25 GMT [main] INFO  net.runelite.client.RuneLite - RuneLite 1.13.10 starting up, args: none\n";

	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();
	private File log;

	@Before
	public void log()
	{
		log = new File(folder.getRoot(), "client.log");
	}

	private void write(String text) throws Exception
	{
		Files.write(log.toPath(), text.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
	}

	@Test
	public void theVeryFirstStartHasNoLogYet() throws Exception
	{
		GameWindow w = new GameWindow(log);
		assertFalse(w.shown());
		write(STARTING);
		assertFalse(w.shown());
		write(SHOWN);
		assertTrue(w.shown());
	}

	@Test
	public void anEarlierStartDoesNotCount() throws Exception
	{
		write(STARTING + SHOWN);
		GameWindow w = new GameWindow(log);
		assertFalse(w.shown());
		write(STARTING);
		assertFalse(w.shown());
		write(SHOWN);
		assertTrue(w.shown());
	}

	@Test
	public void aNewDaysLogIsReadFromItsBeginning() throws Exception
	{
		write(STARTING + SHOWN + STARTING + SHOWN);
		GameWindow w = new GameWindow(log);
		Files.delete(log.toPath());
		assertFalse(w.shown());
		write(STARTING + SHOWN);
		assertTrue(w.shown());
	}

	@Test
	public void onceShownItStaysShown() throws Exception
	{
		GameWindow w = new GameWindow(log);
		write(SHOWN);
		assertTrue(w.shown());
		Files.delete(log.toPath());
		assertTrue(w.shown());
	}
}

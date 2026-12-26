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
package net.runelite.client.rs;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.nio.file.Files;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** The game's disk cache keeps the models OldBlood adds, whose ids lie past the first 1 MiB of the model index. */
public class IndexFileLimitTest
{
	/** The highest model id in OldBlood's cache when this was written. */
	private static final int HIGHEST_MODEL = 372_052;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private static byte[] classFile(String name) throws IOException
	{
		try (InputStream in = IndexFileLimitTest.class.getResourceAsStream("/" + name + ".class"))
		{
			return in.readAllBytes();
		}
	}

	private static OldBloodClassLoader loader()
	{
		return new OldBloodClassLoader(IndexFileLimitTest.class.getClassLoader(), "00", OldBloodClassLoader.JAGEX_GAME_PORT);
	}

	@Test
	public void raisesTheLimitWhereTheIndexFilesAreOpened() throws IOException
	{
		// After a new injected client, look for the classes that open "main_file_cache.idx255".
		for (String name : new String[]{"mv", "ll"})
		{
			OldBloodClassLoader loader = loader();
			byte[] patched = loader.patch(classFile(name));
			assertEquals(name, 1, loader.getIndexFilePatches());
			loader.patch(patched);
			assertEquals(name + " has no 1 MiB limit left", 1, loader.getIndexFilePatches());
		}
	}

	@Test
	public void leavesOtherUsesOfTheNumberAlone() throws IOException
	{
		// wq divides the memory size by 1 MiB.
		OldBloodClassLoader loader = loader();
		byte[] original = classFile("wq");
		assertArrayEquals(original, loader.patch(original));
		assertEquals(0, loader.getIndexFilePatches());
	}

	@Test
	public void aFullModelIndexSurvivesTheNextStart() throws Exception
	{
		assertTrue(HIGHEST_MODEL * 6L + 6 <= OldBloodClassLoader.INDEX_FILE_MAX);
		File index = folder.newFile("main_file_cache.idx7");
		Files.write(index.toPath(), new byte[HIGHEST_MODEL * 6 + 6]);
		open(index, OldBloodClassLoader.INDEX_FILE_MAX);
		assertEquals(HIGHEST_MODEL * 6L + 6, index.length());
		// What the game did before: a file over its limit is deleted as it is opened.
		open(index, OldBloodClassLoader.JAGEX_INDEX_FILE_MAX);
		assertEquals(0, index.length());
	}

	/** Opens a file as the game does at its start. */
	private static void open(File file, long max) throws Exception
	{
		Constructor<?> init = Class.forName("abs").getDeclaredConstructor(File.class, String.class, long.class);
		init.setAccessible(true);
		Object opened = init.newInstance(file, "rw", max);
		opened.getClass().getMethod("ax", int.class).invoke(opened, 0);
	}
}

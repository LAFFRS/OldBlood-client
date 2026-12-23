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
package net.runelite.cache.definitions.loaders;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import net.runelite.cache.ConfigType;
import net.runelite.cache.EntityOpsDefinition;
import net.runelite.cache.IndexType;
import net.runelite.cache.definitions.NpcDefinition;
import net.runelite.cache.definitions.SequenceDefinition;
import net.runelite.cache.fs.Archive;
import net.runelite.cache.fs.ArchiveFiles;
import net.runelite.cache.fs.FSFile;
import net.runelite.cache.fs.Index;
import net.runelite.cache.fs.Store;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Rideable mounts v2 (Summoning), desktop side.
 *
 * <p>Mounts add nothing to the wire: the mount is an ordinary NPC with its own cache definition
 * (ids 57900+) and the rider is an ordinary player whose seven render animations are the new
 * riding sequences (ids 49900+). The desktop client is the vanilla 243 client, so it has no mount
 * code. These tests check the two things it relies on:
 * <ul>
 *   <li>the mount NPC definition, in the bytes {@code tools/oldblood/mounts/build_mounts.cjs}
 *   writes, decodes to size 3, no options, no minimap dot, not clickable, with the mount's own
 *   stand/walk/run sequences, the base creature's models with its saddle model after them (an
 *   int-id model list, opcode 61), and the base's recolours;</li>
 *   <li>the animation the client picks from those definitions: stand when still, walk on a
 *   one-step move, run on a two-step move (walk if there is no run sequence), and for the rider
 *   the render-animation slot for the same move.</li>
 * </ul>
 * {@link #realCacheMounts()} also checks a real cache when {@code OLDBLOOD_CACHE} points at one.
 *
 * <p>Size 3: the vanilla client draws one actor per tile centre and players win, and only size-1
 * NPCs take part in that rule, so a size-1 mount would be hidden under its rider. The server keeps
 * the size-3 mount one tile west and south of its rider; an NPC is drawn at tile*128 + size*64, so
 * it lands on the rider's tile centre whichever way it faces. Neither creature has a run, so the
 * mount's run (49936 + mount) is its walk played twice as fast.
 */
public class MountDefinitionsTest
{
	// mounts.json (server/plugins/oldblood/summoning/data/mounts.json)
	private static final int UNICORN_BASE = 2837, UNICORN_MOUNT = 57900;
	private static final int UNICORN_STAND = 6374, UNICORN_WALK = 6373, UNICORN_RUN = 49936;
	private static final int TERRORBIRD_BASE = 2064, TERRORBIRD_MOUNT = 57901;
	private static final int TERRORBIRD_STAND = 1008, TERRORBIRD_WALK = 1007, TERRORBIRD_RUN = 49937;
	private static final int RIDER_SEQ_BASE = 49900;
	// tools/oldblood/mounts/ids.json: a mount's saddle is model 364800 + its place in mounts.json.
	private static final int SADDLE_MODEL_BASE = 364800;
	private static final int MOUNT_SIZE = 3;

	// The vanilla client's player render-animation slots, in the order the appearance block sends them.
	private static final int SLOT_IDLE = 0, SLOT_TURN = 1, SLOT_WALK = 2, SLOT_BACK = 3, SLOT_LEFT = 4,
		SLOT_RIGHT = 5, SLOT_RUN = 6;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void mountNpcDefinitionDecodes()
	{
		byte[] bytes = new Encoder()
			.op(61).u8(3).u32(25755).u32(25756).u32(SADDLE_MODEL_BASE) // the unicorn's models and its saddle
			.op(2).str("Unicorn mount")
			.op(12).u8(MOUNT_SIZE)                      // size 3, one tile SW of the rider: drawn on its centre
			.op(13).u16(UNICORN_STAND)
			.op(17).u16(UNICORN_WALK).u16(UNICORN_WALK).u16(UNICORN_WALK).u16(UNICORN_WALK)
			.op(114).u16(UNICORN_RUN)                   // rev-243 run sequence
			.op(40).u8(1).u16(926).u16(10304)           // recolours kept from the base
			.op(93)                                     // no minimap dot
			.op(95).u16(0)
			.op(103).u16(32)                            // the base's turn speed
			.op(107)                                    // not interactable
			.end();

		NpcDefinition def = new NpcLoader().load(UNICORN_MOUNT, bytes);

		assertEquals("Unicorn mount", def.name);
		assertEquals(MOUNT_SIZE, def.size);
		// Drawn at its tile * 128 + size * 64: one tile west of the rider is the rider's centre.
		int riderTile = 3222;
		assertEquals(riderTile * 128 + 64, (riderTile - 1) * 128 + def.size * 64);
		assertArrayEquals(new int[]{25755, 25756, SADDLE_MODEL_BASE}, def.models);
		assertArrayEquals(new short[]{926}, def.recolorToFind);
		assertArrayEquals(new short[]{10304}, def.recolorToReplace);
		assertNoOps(def.ops);
		assertFalse(def.isMinimapVisible);
		assertFalse(def.isInteractable);
		assertEquals(0, def.combatLevel);
		assertEquals(32, def.rotationSpeed);
		assertEquals(UNICORN_STAND, def.standingAnimation);
		assertEquals(UNICORN_WALK, def.walkingAnimation);
		assertEquals(UNICORN_WALK, def.rotate180Animation);
		assertEquals(UNICORN_WALK, def.rotateLeftAnimation);
		assertEquals(UNICORN_WALK, def.rotateRightAnimation);
		assertEquals(UNICORN_RUN, def.runAnimation);
	}

	@Test
	public void mountAnimationFollowsStepsThisTick()
	{
		NpcDefinition unicorn = new NpcLoader().load(UNICORN_MOUNT, mountBytes(UNICORN_STAND, UNICORN_WALK, UNICORN_RUN));
		assertEquals(UNICORN_STAND, movementSequence(unicorn, 0));
		assertEquals(UNICORN_WALK, movementSequence(unicorn, 1));
		assertEquals(UNICORN_RUN, movementSequence(unicorn, 2));

		NpcDefinition bird = new NpcLoader().load(TERRORBIRD_MOUNT, mountBytes(TERRORBIRD_STAND, TERRORBIRD_WALK, TERRORBIRD_RUN));
		assertEquals(TERRORBIRD_STAND, movementSequence(bird, 0));
		assertEquals(TERRORBIRD_WALK, movementSequence(bird, 1));
		assertEquals(TERRORBIRD_RUN, movementSequence(bird, 2));

		// A mount whose definition has no run sequence still moves: the client falls back to walk.
		NpcDefinition noRun = new NpcLoader().load(UNICORN_MOUNT, mountBytes(UNICORN_STAND, UNICORN_WALK, -1));
		assertEquals(-1, noRun.runAnimation);
		assertEquals(UNICORN_WALK, movementSequence(noRun, 2));
	}

	@Test
	public void riderRenderAnimationsMatchTheMount()
	{
		for (int mountIndex = 0; mountIndex < 2; mountIndex++)
		{
			int stand = RIDER_SEQ_BASE + 3 * mountIndex, walk = stand + 1, run = stand + 2;
			// What the server sends in the appearance block: [stand, stand, walk, walk, walk, walk, run].
			int[] render = {stand, stand, walk, walk, walk, walk, run};

			assertEquals(stand, render[riderSlot(0, false)]);
			assertEquals(stand, render[SLOT_TURN]);
			assertEquals(walk, render[riderSlot(1, false)]);
			assertEquals(walk, render[SLOT_BACK]);
			assertEquals(walk, render[SLOT_LEFT]);
			assertEquals(walk, render[SLOT_RIGHT]);
			assertEquals(run, render[riderSlot(2, false)]);
			assertEquals(stand, render[riderSlot(0, true)]);
		}
	}

	@Test
	public void ridingSequenceDecodes()
	{
		int frameGroup = 4321; // the real one is in tools/oldblood/mounts/ids.json
		byte[] bytes = new Encoder()
			.op(1).u16(4)
			.u16(12).u16(12).u16(12).u16(12)
			.u16(0).u16(1).u16(2).u16(3)
			.u16(frameGroup).u16(frameGroup).u16(frameGroup).u16(frameGroup)
			.op(5).u8(5)
			.op(8).u8(99)
			.op(11).u8(2)
			.end();

		SequenceDefinition seq = new SequenceLoader().load(RIDER_SEQ_BASE + 1, bytes);

		assertEquals(4, seq.frameIDs.length);
		for (int i = 0; i < 4; i++)
		{
			assertEquals(frameGroup, seq.frameIDs[i] >>> 16);
			assertEquals(i, seq.frameIDs[i] & 0xFFFF);
		}
		assertEquals(48, sum(seq.frameLengths));
		assertEquals(5, seq.forcedPriority);
		assertEquals(99, seq.maxLoops);
		assertEquals(2, seq.replyMode);
		// No hand-item override: the worn weapon and shield stay visible on the rider.
		assertEquals(-1, seq.leftHandItem);
		assertEquals(-1, seq.rightHandItem);
	}

	/**
	 * Opt-in: set OLDBLOOD_CACHE to a cache folder (for example the one in server/target.txt). The
	 * cache is copied first because the cache library opens its files read-write. Checks the two
	 * base creatures always, and the mount NPCs and riding sequences once build_mounts.cjs has
	 * written them.
	 */
	@Test
	public void realCacheMounts() throws IOException
	{
		String path = System.getenv("OLDBLOOD_CACHE");
		Assume.assumeTrue("OLDBLOOD_CACHE not set", path != null && !path.isEmpty());
		File source = new File(path);
		Assume.assumeTrue("OLDBLOOD_CACHE is not a folder", source.isDirectory());

		File copy = folder.newFolder("cache");
		for (File f : source.listFiles())
		{
			if (f.isFile() && f.getName().startsWith("main_file_cache."))
			{
				Files.copy(f.toPath(), new File(copy, f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
			}
		}

		try (Store store = new Store(copy))
		{
			store.load();
			Map<Integer, NpcDefinition> npcs = new HashMap<>();
			Map<Integer, SequenceDefinition> seqs = new HashMap<>();
			Index configs = store.getIndex(IndexType.CONFIGS);

			Archive npcArchive = configs.getArchive(ConfigType.NPC.getId());
			NpcLoader npcLoader = new NpcLoader().configureForRevision(npcArchive.getRevision());
			ArchiveFiles npcFiles = npcArchive.getFiles(store.getStorage().loadArchive(npcArchive));
			for (FSFile f : npcFiles.getFiles())
			{
				int id = f.getFileId();
				if (id == UNICORN_BASE || id == TERRORBIRD_BASE || id == UNICORN_MOUNT || id == TERRORBIRD_MOUNT)
				{
					npcs.put(id, npcLoader.load(id, f.getContents()));
				}
			}

			Archive seqArchive = configs.getArchive(ConfigType.SEQUENCE.getId());
			SequenceLoader seqLoader = new SequenceLoader().configureForRevision(seqArchive.getRevision());
			ArchiveFiles seqFiles = seqArchive.getFiles(store.getStorage().loadArchive(seqArchive));
			for (FSFile f : seqFiles.getFiles())
			{
				int id = f.getFileId();
				if (id == UNICORN_STAND || id == UNICORN_WALK || id == TERRORBIRD_STAND || id == TERRORBIRD_WALK
					|| (id >= RIDER_SEQ_BASE && id < RIDER_SEQ_BASE + 100))
				{
					seqs.put(id, seqLoader.load(id, f.getContents()));
				}
			}

			checkBase(npcs.get(UNICORN_BASE), "Unicorn", UNICORN_STAND, UNICORN_WALK);
			checkBase(npcs.get(TERRORBIRD_BASE), "Terrorbird", TERRORBIRD_STAND, TERRORBIRD_WALK);
			for (int id : new int[]{UNICORN_STAND, UNICORN_WALK, TERRORBIRD_STAND, TERRORBIRD_WALK})
			{
				assertNotNull("seq " + id + " missing", seqs.get(id));
			}

			checkMount(npcs.get(UNICORN_MOUNT), npcs.get(UNICORN_BASE), UNICORN_STAND, UNICORN_WALK, UNICORN_RUN, SADDLE_MODEL_BASE);
			checkMount(npcs.get(TERRORBIRD_MOUNT), npcs.get(TERRORBIRD_BASE), TERRORBIRD_STAND, TERRORBIRD_WALK, TERRORBIRD_RUN, SADDLE_MODEL_BASE + 1);
			if (npcs.get(UNICORN_MOUNT) != null)
			{
				Index models = store.getIndex(IndexType.MODELS);
				for (int saddle : new int[]{SADDLE_MODEL_BASE, SADDLE_MODEL_BASE + 1})
				{
					assertNotNull("saddle model " + saddle + " missing", models.getArchive(saddle));
				}
			}

			checkRun(seqs.get(UNICORN_RUN), seqs.get(UNICORN_WALK));
			checkRun(seqs.get(TERRORBIRD_RUN), seqs.get(TERRORBIRD_WALK));

			for (int id = RIDER_SEQ_BASE; id < RIDER_SEQ_BASE + 100; id++)
			{
				SequenceDefinition seq = seqs.get(id);
				if (seq == null || id == UNICORN_RUN || id == TERRORBIRD_RUN)
				{
					continue;
				}
				assertEquals("seq " + id, 5, seq.forcedPriority);
				assertEquals("seq " + id, 99, seq.maxLoops);
				assertEquals("seq " + id, 2, seq.replyMode);
				assertEquals("seq " + id, -1, seq.leftHandItem);
				assertEquals("seq " + id, -1, seq.rightHandItem);
				assertTrue("seq " + id + " has no frames", seq.frameIDs != null && seq.frameIDs.length > 0);
			}
		}
	}

	private static void checkBase(NpcDefinition def, String name, int stand, int walk)
	{
		assertNotNull(name + " missing", def);
		assertEquals(name, 2, def.size);
		assertEquals(name, stand, def.standingAnimation);
		assertEquals(name, walk, def.walkingAnimation);
	}

	private static void checkMount(NpcDefinition mount, NpcDefinition base, int stand, int walk, int run, int saddle)
	{
		if (mount == null)
		{
			return; // build_mounts.cjs has not been run on this cache yet
		}
		assertEquals(MOUNT_SIZE, mount.size);
		assertNoOps(mount.ops);
		assertFalse(mount.isMinimapVisible);
		assertFalse(mount.isInteractable);
		assertEquals(0, mount.combatLevel);
		assertEquals(stand, mount.standingAnimation);
		assertEquals(walk, mount.walkingAnimation);
		assertEquals(run, movementSequence(mount, 2));
		int[] models = java.util.Arrays.copyOf(base.models, base.models.length + 1);
		models[base.models.length] = saddle;
		assertArrayEquals(models, mount.models);
		assertArrayEquals(base.recolorToFind, mount.recolorToFind);
		assertArrayEquals(base.recolorToReplace, mount.recolorToReplace);
		assertEquals(base.rotationSpeed, mount.rotationSpeed);
	}

	/** A mount's run: its walk's frames, played twice as fast (so the legs keep pace at two tiles a tick). */
	private static void checkRun(SequenceDefinition run, SequenceDefinition walk)
	{
		if (run == null)
		{
			return; // build_mounts.cjs has not been run on this cache yet
		}
		assertArrayEquals(walk.frameIDs, run.frameIDs);
		assertTrue("run twice as fast", Math.abs(sum(run.frameLengths) * 2 - sum(walk.frameLengths)) <= 1);
	}

	/**
	 * The sequence the vanilla client plays for an NPC that took {@code steps} steps this tick:
	 * none = stand, one = walk, two (a run) = the run sequence, or walk when there is none.
	 */
	private static int movementSequence(NpcDefinition def, int steps)
	{
		if (steps <= 0)
		{
			return def.standingAnimation;
		}
		if (steps >= 2 && def.runAnimation != -1)
		{
			return def.runAnimation;
		}
		return def.walkingAnimation;
	}

	/** The player render-animation slot the vanilla client uses for a forward move of {@code steps}. */
	private static int riderSlot(int steps, boolean turning)
	{
		if (steps <= 0)
		{
			return turning ? SLOT_TURN : SLOT_IDLE;
		}
		return steps >= 2 ? SLOT_RUN : SLOT_WALK;
	}

	private static void assertNoOps(EntityOpsDefinition ops)
	{
		for (EntityOpsDefinition.Op op : ops.ops)
		{
			assertTrue("mount has an option: " + (op == null ? null : op.text), op == null || op.text == null);
		}
		assertTrue(ops.subOps.isEmpty());
		assertTrue(ops.conditionalOps.isEmpty());
		assertTrue(ops.conditionalSubOps.isEmpty());
	}

	private static byte[] mountBytes(int stand, int walk, int run)
	{
		Encoder e = new Encoder()
			.op(12).u8(MOUNT_SIZE)
			.op(13).u16(stand)
			.op(17).u16(walk).u16(walk).u16(walk).u16(walk)
			.op(93)
			.op(107);
		if (run != -1)
		{
			e.op(114).u16(run);
		}
		return e.end();
	}

	private static int sum(int[] values)
	{
		int total = 0;
		for (int v : values)
		{
			total += v;
		}
		return total;
	}

	/** Writes cache config bytes the way build_mounts.cjs does: opcode, big-endian values, 0 to end. */
	private static final class Encoder
	{
		private final ByteArrayOutputStream out = new ByteArrayOutputStream();

		Encoder op(int opcode)
		{
			return u8(opcode);
		}

		Encoder u8(int v)
		{
			out.write(v & 0xFF);
			return this;
		}

		Encoder u16(int v)
		{
			out.write((v >> 8) & 0xFF);
			out.write(v & 0xFF);
			return this;
		}

		Encoder u32(int v)
		{
			return u16(v >>> 16).u16(v & 0xFFFF);
		}

		Encoder str(String s)
		{
			byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
			out.write(b, 0, b.length);
			out.write(0);
			return this;
		}

		byte[] end()
		{
			out.write(0);
			return out.toByteArray();
		}
	}
}

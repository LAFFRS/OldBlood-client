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
package net.runelite.client.plugins.gpu.particles;

import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GraphicsObject;
import net.runelite.api.IndexDataBase;
import net.runelite.api.Actor;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Projectile;
import net.runelite.api.kit.KitType;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;

/**
 * Feeds {@link ParticleScene718} from the RuneLite client each frame (client thread, before the scene is
 * drawn): the spotanims on players and NPCs, the graphics objects on tiles of the top-level world view, and
 * the worn items (capes) with particles on every player there.
 *
 * - The animated graphic: {@link ActorSpotAnim#getModel()} / {@link GraphicsObject#getModel()}, the same
 *   model the client merges into the actor (or draws on the tile) at the graphic's current frame, already
 *   scaled by the spotanim definition. The actor spotanim's model is also already lifted by the spotanim's
 *   height (the client offsets it by -height before handing it out), so no height is added here.
 * - The resting pose for matching: the spotanim definition's model id (config group 13, read here) loaded
 *   with {@link Client#loadModelData(int)}; un-animated, unscaled, same vertex order.
 * - Placement: the actor's local location, {@link Perspective#getTileHeight} for the ground under it (as the
 *   client draws actors) and {@link net.runelite.api.Actor#getCurrentOrientation()}; graphics objects at their
 *   local location and {@link GraphicsObject#getZ()} with no turn.
 * - Worn items: every slot of {@link PlayerComposition#getEquipmentId(KitType)} (capes, the Trifernal gloves),
 *   their faces in the player's model space (standing pose), placed as the player's spotanims are. Each corner
 *   is matched to the nearest vertex of the player's model the first time the item is seen while the player
 *   is not doing an animation, and keeps its offset from it; every frame it is put where
 *   {@link Player#getModel()} (the animated model the client draws) has that vertex, so a fist's sparks stay on
 *   the fist and a cape's follow the cape. Until matched, the standing pose; nothing for a player first seen on a
 *   mount (their cape is far above where it is on foot: matched there, its flames would stay by the ground).
 * - Projectiles: {@link Client#getProjectiles()} once they have set off, the authored faces centred on
 *   {@link Projectile#getX()}/{@link Projectile#getY()} at height {@link Projectile#getZ()}, turned by
 *   {@link Projectile#getOrientation()}; the effect ends as the projectile lands.
 *
 * Not yet (as the browser): actors in sub world views (boats).
 */
@Slf4j
public final class ParticleTracker718
{
	private static final int CONFIG_SPOTANIM = 13;

	private final Client client;
	private final ParticleScene718 scene;
	private final Map<Integer, ParticleScene718.Vertices> restCache = new HashMap<>();
	/** Per wearer and equipment slot: the item's corners matched to vertices of its model (see trackWorn). */
	private final Map<Player, WornMatch[]> wornMatches = new java.util.WeakHashMap<>();
	private static final KitType[] SLOTS = KitType.values();
	/** The riding poses' sequences (tools/oldblood/mounts/ids.json: riderSeqs to tuningSeqs). */
	private static final int RIDER_SEQ_FIRST = 49900;
	private static final int RIDER_SEQ_LAST = 49997;

	/** The scene's key for one worn item's effect on one player. */
	private static final class WornKey
	{
		final Player player;
		final int slot;

		WornKey(Player player, int slot)
		{
			this.player = player;
			this.slot = slot;
		}

		@Override
		public boolean equals(Object o)
		{
			return o instanceof WornKey && ((WornKey) o).player == player && ((WornKey) o).slot == slot;
		}

		@Override
		public int hashCode()
		{
			return System.identityHashCode(player) * 31 + slot;
		}
	}

	private static final class WornMatch
	{
		final int id;
		final int vertexCount;
		final int[][] vertices;
		final double[] offsets;
		final double[] posed;

		WornMatch(int id, int vertexCount, int[][] vertices, double[] offsets)
		{
			this.id = id;
			this.vertexCount = vertexCount;
			this.vertices = vertices;
			this.offsets = offsets;
			this.posed = new double[offsets.length];
		}
	}
	private boolean warned;

	public ParticleTracker718(Client client)
	{
		this.client = client;
		Particle718Data.Library library = new Particle718Data.Library(this::loadConfig);
		this.scene = new ParticleScene718(library, this::restModel, Math::random);
	}

	public ParticleScene718 scene()
	{
		return scene;
	}

	private byte[] loadConfig(int group, int file)
	{
		IndexDataBase index = client.getIndexConfig();
		if (index == null)
		{
			return null;
		}
		try
		{
			return index.loadData(group, file);
		}
		catch (RuntimeException e)
		{
			return null; // a missing group (no effectors yet) reads as empty
		}
	}

	/** The spotanim's un-animated model, or null. */
	private ParticleScene718.Vertices restModel(int spotId)
	{
		if (restCache.containsKey(spotId))
		{
			return restCache.get(spotId);
		}
		ParticleScene718.Vertices v = null;
		try
		{
			int modelId = spotAnimModelId(loadConfig(CONFIG_SPOTANIM, spotId));
			ModelData md = modelId >= 0 ? client.loadModelData(modelId) : null;
			if (md != null && md.getVerticesCount() > 0)
			{
				int n = md.getVerticesCount();
				v = new ParticleScene718.Vertices(n, md.getVerticesX().clone(), md.getVerticesY().clone(), md.getVerticesZ().clone());
			}
		}
		catch (RuntimeException e)
		{
			log.debug("[particles718] no resting model for graphic {}", spotId, e);
		}
		restCache.put(spotId, v);
		return v;
	}

	/** The model id of a spotanim definition (opcode 1 u16, opcode 3 i32), or -1. Stops at an opcode it does not know. */
	static int spotAnimModelId(byte[] data)
	{
		if (data == null)
		{
			return -1;
		}
		int p = 0;
		int model = -1;
		while (p < data.length)
		{
			int op = data[p++] & 0xff;
			switch (op)
			{
				case 0:
					return model;
				case 1:
					model = ((data[p] & 0xff) << 8) | (data[p + 1] & 0xff);
					p += 2;
					break;
				case 3:
					model = ((data[p] & 0xff) << 24) | ((data[p + 1] & 0xff) << 16) | ((data[p + 2] & 0xff) << 8) | (data[p + 3] & 0xff);
					p += 4;
					break;
				case 2:
				case 4:
				case 5:
				case 6:
				case 42:
					p += 2;
					break;
				case 7:
				case 8:
					p += 1;
					break;
				case 9:
					while (p < data.length && data[p] != 0)
					{
						p++;
					}
					p++;
					break;
				case 10:
					break;
				case 40:
				case 41:
					p += 1 + (data[p] & 0xff) * 4;
					break;
				default:
					return model;
			}
		}
		return model;
	}

	private static ParticleScene718.Vertices vertices(Model m)
	{
		return new ParticleScene718.Vertices(m.getVerticesCount(), m.getVerticesX(), m.getVerticesY(), m.getVerticesZ());
	}

	/** Reports every playing graphic with particles and steps the effects to {@code nowMs}. Returns the particle count. */
	public int update(long nowMs)
	{
		scene.begin(nowMs);
		try
		{
			WorldView wv = client.getTopLevelWorldView();
			if (wv != null)
			{
				int gameCycle = client.getGameCycle();
				for (Player player : wv.players())
				{
					if (player == null)
					{
						continue;
					}
					trackSpotAnims(player);
					trackWorn(player);
				}
				for (NPC npc : wv.npcs())
				{
					if (npc != null)
					{
						trackSpotAnims(npc);
					}
				}
				for (Projectile p : client.getProjectiles())
				{
					if (p == null || gameCycle < p.getStartCycle() || !scene.hasParticles(p.getId()))
					{
						continue;
					}
					scene.trackFaces(p, p.getId(), scene.library().graphic(p.getId()), null, p.getX(), p.getZ(), p.getY(), p.getOrientation(), true);
				}
				for (GraphicsObject go : wv.getGraphicsObjects())
				{
					if (go == null || go.finished() || gameCycle < go.getStartCycle() || !scene.hasParticles(go.getId()))
					{
						continue;
					}
					LocalPoint lp = go.getLocation();
					Model m = go.getModel();
					if (lp == null || m == null)
					{
						continue;
					}
					scene.track(go, go.getId(), go.getStartCycle(), vertices(m), lp.getX(), go.getZ(), lp.getY(), 0);
				}
			}
		}
		catch (RuntimeException e)
		{
			// Never let an effect break a frame: draw what is already playing and carry on.
			if (!warned)
			{
				warned = true;
				log.warn("[particles718] tracking failed", e);
			}
		}
		return scene.finish();
	}

	private void trackSpotAnims(Actor actor)
	{
		LocalPoint lp = null;
		int ground = 0;
		for (ActorSpotAnim spot : actor.getSpotAnims())
		{
			if (!scene.hasParticles(spot.getId()))
			{
				continue;
			}
			Model m = spot.getModel();
			if (m == null)
			{
				continue; // not started yet
			}
			if (lp == null)
			{
				lp = actor.getLocalLocation();
				if (lp == null)
				{
					return;
				}
				ground = Perspective.getTileHeight(client, lp, actor.getWorldLocation().getPlane());
			}
			scene.track(spot, spot.getId(), spot.getStartCycle(), vertices(m), lp.getX(), ground, lp.getY(), actor.getCurrentOrientation());
		}
	}

	private void trackWorn(Player player)
	{
		PlayerComposition comp = player.getPlayerComposition();
		LocalPoint lp = player.getLocalLocation();
		if (comp == null || comp.getTransformedNpcId() != -1 || lp == null)
		{
			return;
		}
		boolean female = comp.getGender() == 1;
		int ground = Integer.MIN_VALUE;
		for (int slot = 0; slot < SLOTS.length; slot++)
		{
			int itemId = comp.getEquipmentId(SLOTS[slot]);
			Particle718Data.WornEmitters worn = itemId >= 0 ? scene.library().worn(itemId) : null;
			if (worn == null)
			{
				continue;
			}
			Particle718Data.GraphicEmitter[] emitters = female && worn.female.length > 0 ? worn.female : worn.male;
			if (emitters.length == 0)
			{
				continue;
			}
			int id = -1 - (itemId * 2 + (female ? 1 : 0));
			if (isRiding(player.getIdlePoseAnimation()) && !isMatched(player, slot, id))
			{
				continue;
			}
			if (ground == Integer.MIN_VALUE)
			{
				ground = Perspective.getTileHeight(client, lp, player.getWorldLocation().getPlane());
			}
			scene.trackFaces(new WornKey(player, slot), id, emitters, posedWorn(player, slot, id, emitters), lp.getX(), ground, lp.getY(), player.getCurrentOrientation(), false);
		}
	}

	/** Whether this idle pose is a rider's on a mount. */
	static boolean isRiding(int idlePose)
	{
		return idlePose >= RIDER_SEQ_FIRST && idlePose <= RIDER_SEQ_LAST;
	}

	/** Whether this item was matched to the player's model on foot, and the model still has those vertices. */
	private boolean isMatched(Player player, int slot, int id)
	{
		WornMatch[] matches = wornMatches.get(player);
		WornMatch match = matches == null ? null : matches[slot];
		if (match == null || match.id != id)
		{
			return false;
		}
		Model m = player.getModel();
		return m != null && m.getVerticesCount() >= match.vertexCount;
	}

	/** The worn faces where the player's animated model has them now, or null (no model yet). */
	private double[] posedWorn(Player player, int slot, int id, Particle718Data.GraphicEmitter[] emitters)
	{
		Model m = player.getModel();
		if (m == null || m.getVerticesCount() <= 0)
		{
			return null;
		}
		ParticleScene718.Vertices v = vertices(m);
		WornMatch[] matches = wornMatches.computeIfAbsent(player, p -> new WornMatch[SLOTS.length]);
		WornMatch match = matches[slot];
		// Matched again for a new item, or a model that lost vertices (a new look); spotanims add theirs at the end.
		if (match == null || match.id != id || v.count < match.vertexCount)
		{
			if (player.getAnimation() != -1)
			{
				return null; // matched in the standing (or walking) pose, not mid-emote
			}
			int[][] vs = ParticleScene718.matchEmitterVertices(v, emitters);
			double[] offsets = new double[emitters.length * 9];
			for (int e = 0; e < emitters.length; e++)
			{
				for (int k = 0; k < 3; k++)
				{
					int o = e * 9 + k * 3, i = vs[e][k];
					offsets[o] = emitters[e].tri[k][0] - v.x[i];
					offsets[o + 1] = emitters[e].tri[k][1] - v.y[i];
					offsets[o + 2] = emitters[e].tri[k][2] - v.z[i];
				}
			}
			match = new WornMatch(id, v.count, vs, offsets);
			matches[slot] = match;
		}
		for (int e = 0; e < emitters.length; e++)
		{
			for (int k = 0; k < 3; k++)
			{
				int o = e * 9 + k * 3, i = match.vertices[e][k];
				match.posed[o] = v.x[i] + match.offsets[o];
				match.posed[o + 1] = v.y[i] + match.offsets[o + 1];
				match.posed[o + 2] = v.z[i] + match.offsets[o + 2];
			}
		}
		return match.posed;
	}

	/** Forgets every effect (the option went off). */
	public void clear()
	{
		scene.clear();
		restCache.clear();
		wornMatches.clear();
	}
}

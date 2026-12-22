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
 * - Worn items: the cape in {@link PlayerComposition#getEquipmentId(KitType)}, its faces in the player's model
 *   space (standing pose), placed as the player's spotanims are; they do not follow the animation.
 *
 * Not yet (as the browser): projectiles, actors in sub world views (boats).
 */
@Slf4j
public final class ParticleTracker718
{
	private static final int CONFIG_SPOTANIM = 13;

	private final Client client;
	private final ParticleScene718 scene;
	private final Map<Integer, ParticleScene718.Vertices> restCache = new HashMap<>();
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
		if (comp == null || comp.getTransformedNpcId() != -1)
		{
			return;
		}
		int itemId = comp.getEquipmentId(KitType.CAPE);
		Particle718Data.WornEmitters worn = itemId >= 0 ? scene.library().worn(itemId) : null;
		if (worn == null)
		{
			return;
		}
		boolean female = comp.getGender() == 1;
		Particle718Data.GraphicEmitter[] emitters = female && worn.female.length > 0 ? worn.female : worn.male;
		LocalPoint lp = player.getLocalLocation();
		if (emitters.length == 0 || lp == null)
		{
			return;
		}
		int ground = Perspective.getTileHeight(client, lp, player.getWorldLocation().getPlane());
		scene.trackStatic(player, -1 - (itemId * 2 + (female ? 1 : 0)), emitters, lp.getX(), ground, lp.getY(), player.getCurrentOrientation());
	}

	/** Forgets every effect (the option went off). */
	public void clear()
	{
		scene.clear();
		restCache.clear();
	}
}

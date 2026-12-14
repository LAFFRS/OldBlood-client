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
package net.runelite.client.plugins.oldblood;

import com.google.inject.Provides;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Hitsplat;
import net.runelite.api.ItemComposition;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.events.BeforeRender;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.PostItemComposition;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.game.SpriteOverride;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Text;

/**
 * OldBlood's display options, from the old OldBlood client and the browser client: pre-EoC (Necrotic)
 * health bars, x10 hitsplats and HP orb (667 "Constitution"), and pre-EoC hit marks. Everything is drawn
 * on this player's screen only; damage, HP, max hits and every interface stay as they are.
 * Also always: the Minigame Teleport spell shows as OldBlood's "Teleports" spell (it opens the server's
 * OldBlood Teleports menu), as the browser client's teleportsSpell.ts does.
 */
@Slf4j
@PluginDescriptor(
	name = "OldBlood",
	description = "OldBlood display options: pre-EoC health bars, x10 hits and HP, pre-EoC hitsplats",
	tags = {"oldblood", "x10", "health", "hitsplat", "constitution", "pre-eoc"}
)
public class OldBloodPlugin extends Plugin
{
	/** The HP orb's number: minimap orbs (160:10) and the orbs shown without the minimap (895:8). */
	static final int[] HP_ORB_TEXT = {InterfaceID.ORBS << 16 | 10, InterfaceID.ORBS_NOMAP << 16 | 8};

	/** Necrotic's 56 pixel health bar in place of the stock 30 pixel one (health bar 0). */
	@RequiredArgsConstructor
	@Getter
	enum BarOverride implements SpriteOverride
	{
		FRONT(2176, "bar_front.png"),
		BACK(2177, "bar_back.png");

		private final int spriteId;
		private final String fileName;
	}

	/** Minigame Teleport's spell obj in each spellbook: standard, ancient, lunar, arceuus. */
	static final int[] TELEPORTS_SPELL_OBJS = {33138, 33139, 33140, 33141};
	/** Spell obj params: name, description, icon sprites (on, off, large on, large off). */
	static final int PARAM_NAME = 601;
	static final int PARAM_DESCRIPTION = 602;
	static final int[] PARAM_SPRITES = {597, 598};
	static final int[] PARAM_SPRITES_LARGE = {599, 600};
	/** The Ourania Teleport icon (a gold-ringed portal), small and large; "off" uses it too (no cooldown). */
	static final int TELEPORTS_ICON = 586;
	static final int TELEPORTS_ICON_LARGE = 1981;
	static final String TELEPORTS_NAME = "Teleports";
	static final String TELEPORTS_DESCRIPTION = "Opens the Teleports menu: training spots, Slayer, bosses, minigames, "
		+ "skilling, cities and the Wilderness. Requires no runes.";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private OldBloodConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private SpriteManager spriteManager;

	@Inject
	private OverlayManager overlayManager;

	/** The game frames' top-level groups (fixed, resizable, resizable bottom line): their Settings button. */
	static final int[] FRAME_GROUPS = {548, 161, 164};

	private final OldHitOverlay hitOverlay = new OldHitOverlay();
	private boolean hintShown;
	private boolean barsOn;
	private boolean orbX10;
	/** Each actor class's int[4] hitsplat arrays (values, types, end cycles...), found by reflection. */
	private final Map<Class<?>, List<Field>> hitArrays = new ConcurrentHashMap<>();
	/** Which of those holds the hitsplat values, once seen. */
	private Field hitValues;

	@Provides
	OldBloodConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(OldBloodConfig.class);
	}

	@Override
	protected void startUp()
	{
		overlayManager.add(hitOverlay);
		clientThread.invoke(() ->
		{
			applyBars();
			client.getItemCompositionCache().reset(); // reload the spell objs with the Teleports params
		});
	}

	/** The Minigame Teleport spell becomes OldBlood's Teleports spell, in every spellbook. */
	@Subscribe
	public void onPostItemComposition(PostItemComposition event)
	{
		ItemComposition item = event.getItemComposition();
		for (int id : TELEPORTS_SPELL_OBJS)
		{
			if (item.getId() == id)
			{
				teleportsSpell(item);
				return;
			}
		}
	}

	static void teleportsSpell(ItemComposition item)
	{
		item.setValue(PARAM_NAME, TELEPORTS_NAME);
		item.setValue(PARAM_DESCRIPTION, TELEPORTS_DESCRIPTION);
		for (int p : PARAM_SPRITES)
		{
			item.setValue(p, TELEPORTS_ICON);
		}
		for (int p : PARAM_SPRITES_LARGE)
		{
			item.setValue(p, TELEPORTS_ICON_LARGE);
		}
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(hitOverlay);
		hitOverlay.clear();
		clientThread.invoke(() ->
		{
			setBars(false);
			restoreOrb();
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (!OldBloodConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		clientThread.invoke(() ->
		{
			applyBars();
			if (!config.oldHits())
			{
				hitOverlay.clear();
			}
			if (!config.x10())
			{
				restoreOrb();
			}
		});
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			hitOverlay.clear();
		}
		else if (!hintShown)
		{
			hintShown = true;
			clientThread.invokeLater(() -> say("OldBlood options (health bars, x10 hits, old hitsplats): right-click the Settings button, or type ::oldblood."));
		}
	}

	/** The old OldBlood client's in-game options: right-click the Settings button to switch them. */
	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		boolean settings = false;
		for (MenuEntry e : event.getMenuEntries())
		{
			int group = e.getParam1() >>> 16;
			String option = Text.removeTags(e.getOption());
			if (("Settings".equalsIgnoreCase(option) || "Options".equalsIgnoreCase(option))
				&& (group == FRAME_GROUPS[0] || group == FRAME_GROUPS[1] || group == FRAME_GROUPS[2]))
			{
				settings = true;
				break;
			}
		}
		if (!settings)
		{
			return;
		}
		addOption("Old hitsplats: " + (config.oldHits() ? "ON" : "OFF"), () -> flip("oldHits", "Pre-EoC hitsplats"));
		addOption("x10 hits and HP: " + (config.x10() ? "ON" : "OFF"), () -> flip("x10", "x10 hits and HP"));
		addOption("Old health bars: " + (config.necroticBars() ? "ON" : "OFF"), () -> flip("necroticBars", "Pre-EoC health bars"));
	}

	private void addOption(String option, Runnable action)
	{
		client.createMenuEntry(1)
			.setOption("<col=ff981f>OldBlood</col> " + option)
			.setTarget("")
			.setType(MenuAction.RUNELITE)
			.onClick(e -> action.run());
	}

	private void flip(String key, String label)
	{
		boolean on = !isOn(key);
		configManager.setConfiguration(OldBloodConfig.GROUP, key, on);
		say(label + " " + onOff(on) + ".");
	}

	/** ::hpbars, ::x10, ::oldhits flip their option; ::oldblood lists them. Never sent to the server. */
	@Subscribe
	public void onCommandExecuted(CommandExecuted event)
	{
		String command = event.getCommand().toLowerCase();
		String[][] toggles = {
			{"hpbars", "necroticBars", "Pre-EoC health bars"},
			{"x10", "x10", "x10 hits and HP"},
			{"oldhits", "oldHits", "Pre-EoC hitsplats"},
		};
		if (command.equals("oldblood"))
		{
			for (String[] t : toggles)
			{
				say(t[2] + ": " + onOff(isOn(t[1])) + " (::" + t[0] + " to switch)");
			}
			return;
		}
		for (String[] t : toggles)
		{
			if (command.equals(t[0]))
			{
				flip(t[1], t[2]);
				return;
			}
		}
	}

	private boolean isOn(String key)
	{
		switch (key)
		{
			case "necroticBars":
				return config.necroticBars();
			case "x10":
				return config.x10();
			default:
				return config.oldHits();
		}
	}

	private static String onOff(boolean on)
	{
		return on ? "<col=00ff00>on</col>" : "<col=ff0000>off</col>";
	}

	private void say(String message)
	{
		client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, null);
	}

	private void applyBars()
	{
		setBars(config.necroticBars());
	}

	private void setBars(boolean on)
	{
		if (on == barsOn)
		{
			return;
		}
		barsOn = on;
		if (on)
		{
			spriteManager.addSpriteOverrides(BarOverride.values());
		}
		else
		{
			spriteManager.removeSpriteOverrides(BarOverride.values());
		}
		client.resetHealthBarCaches();
	}

	/** x10 HP orb: the orb's number is drawn as boosted HP x10 while the option is on. */
	@Subscribe
	public void onBeforeRender(BeforeRender event)
	{
		if (!config.x10() || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		String text = String.valueOf(client.getBoostedSkillLevel(Skill.HITPOINTS) * 10);
		for (int id : HP_ORB_TEXT)
		{
			Widget w = client.getWidget(id);
			if (w != null && !text.equals(w.getText()))
			{
				w.setText(text);
				orbX10 = true;
			}
		}
	}

	private void restoreOrb()
	{
		if (!orbX10 || client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		orbX10 = false;
		String text = String.valueOf(client.getBoostedSkillLevel(Skill.HITPOINTS));
		for (int id : HP_ORB_TEXT)
		{
			Widget w = client.getWidget(id);
			if (w != null)
			{
				w.setText(text);
			}
		}
	}

	/**
	 * x10 and pre-EoC hitsplats. The game keeps an actor's four latest hitsplats in int[4] arrays; the
	 * slot is the one whose end cycle matches this hitsplat. x10 multiplies the shown value there; the
	 * pre-EoC marks end the stock hitsplat at once (end cycle 0) and draw the old mark instead.
	 */
	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		boolean x10 = config.x10();
		boolean old = config.oldHits();
		Hitsplat hit = event.getHitsplat();
		Actor actor = event.getActor();
		if ((!x10 && !old) || actor == null || hit == null)
		{
			return;
		}
		try
		{
			List<Field> arrays = hitArrays.computeIfAbsent(actor.getClass(), OldBloodPlugin::intArrayFields);
			int slot = -1;
			int[] cycles = null;
			for (Field f : arrays)
			{
				int[] a = (int[]) f.get(actor);
				if (a == null || a.length != 4)
				{
					continue;
				}
				for (int i = 0; i < 4; i++)
				{
					if (a[i] == hit.getDisappearsOnGameCycle())
					{
						slot = i;
						cycles = a;
						break;
					}
				}
				if (cycles != null)
				{
					break;
				}
			}
			int type = hit.getHitsplatType();
			int amount = hit.getAmount();
			if (old && OldHits.isOldStyleType(type))
			{
				hitOverlay.add(mark(actor, type, amount * (x10 ? 10 : 1)));
				if (cycles != null && slot >= 0)
				{
					cycles[slot] = 0; // the old mark replaces the stock one
				}
				return;
			}
			if (!x10 || slot < 0 || amount <= 0)
			{
				return;
			}
			if (hitValues == null)
			{
				Field found = null;
				int matches = 0;
				for (Field f : arrays)
				{
					int[] a = (int[]) f.get(actor);
					if (a != null && a != cycles && a.length == 4 && a[slot] == amount)
					{
						found = f;
						matches++;
					}
				}
				if (matches != 1)
				{
					return; // not sure which array holds the values yet: wait for a clearer hit
				}
				hitValues = found;
			}
			if (hitValues.getDeclaringClass().isInstance(actor))
			{
				int[] values = (int[]) hitValues.get(actor);
				if (values != null && values.length == 4 && values[slot] == amount)
				{
					values[slot] = amount * 10;
				}
			}
		}
		catch (ReflectiveOperationException | RuntimeException e)
		{
			log.debug("unable to change a hitsplat", e);
		}
	}

	private OldHitOverlay.Mark mark(Actor actor, int type, int amount)
	{
		int colour = OldHits.colour(type);
		int icon = OldHits.NO_ICON;
		Player me = client.getLocalPlayer();
		if ((colour == OldHits.RED || colour == OldHits.ORANGE) && OldHits.isMine(type) && actor != me)
		{
			icon = OldHits.styleIcon(client.getVarbitValue(VarbitID.COMBAT_WEAPON_CATEGORY));
		}
		boolean poisonLike = colour == OldHits.GREEN || colour == OldHits.YELLOW || colour == OldHits.PURPLE;
		return new OldHitOverlay.Mark(actor, amount, colour, icon, !poisonLike && OldHits.isOthers(type), System.currentTimeMillis());
	}

	static List<Field> intArrayFields(Class<?> type)
	{
		List<Field> fields = new ArrayList<>();
		for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass())
		{
			for (Field f : c.getDeclaredFields())
			{
				if (f.getType() == int[].class && !Modifier.isStatic(f.getModifiers()))
				{
					try
					{
						f.setAccessible(true);
						fields.add(f);
					}
					catch (RuntimeException ignored)
					{
						// not readable
					}
				}
			}
		}
		return fields;
	}
}

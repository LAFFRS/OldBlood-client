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
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.inject.Inject;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Actor;
import net.runelite.api.ChatLineBuffer;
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
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.OverheadTextChanged;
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
import net.runelite.client.plugins.realweather.ServerWeather;
import net.runelite.client.plugins.realweather.WeatherState;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Text;

/**
 * OldBlood's display options, from the old OldBlood client and the browser client: pre-EoC (Necrotic)
 * health bars, x10 hitsplats and HP orb (667 "Constitution"), and pre-EoC hit marks. Everything is drawn
 * on this player's screen only; damage, HP, max hits and every interface stay as they are. On a server that has the
 * looks itself (::hitsplats, HitsplatLook: the 2011 or the OSRS look as a whole) those three stand aside whatever they
 * are set to, so nothing is shown x10 twice or half in each look.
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

	@Inject
	private VoiceKeys voiceKeys;

	/** The game frames' top-level groups (fixed, resizable, resizable bottom line): their Settings button. */
	static final int[] FRAME_GROUPS = {548, 161, 164};

	private final OldHitOverlay hitOverlay = new OldHitOverlay();
	private final ShopLabelOverlay shopLabelOverlay = new ShopLabelOverlay();
	private final OwnChatCopy ownChatCopy = new OwnChatCopy();
	private boolean hintShown;
	private boolean barsOn;
	private boolean orbX10;
	/** The server's own look for hits and hitpoints, as last seen (0: it has none). */
	private int serverLook;

	@Provides
	OldBloodConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(OldBloodConfig.class);
	}

	@Override
	protected void startUp()
	{
		overlayManager.add(hitOverlay);
		overlayManager.add(shopLabelOverlay);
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
		try
		{
			handlePostItemComposition(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onPostItemComposition", e); // never let a display option break the game
		}
	}

	private void handlePostItemComposition(PostItemComposition event)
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
		overlayManager.remove(shopLabelOverlay);
		shopLabelOverlay.clear();
		clientThread.invoke(() ->
		{
			setBars(false);
			restoreOrb();
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		try
		{
			handleConfigChanged(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onConfigChanged", e); // never let a display option break the game
		}
	}

	private void handleConfigChanged(ConfigChanged event)
	{
		if (!OldBloodConfig.GROUP.equals(event.getGroup()))
		{
			return;
		}
		clientThread.invoke(() ->
		{
			applyOptions();
		});
	}

	private void applyOptions()
	{
		applyBars();
		if (!config.oldHits() || serverLook != 0)
		{
			hitOverlay.clear();
		}
		if (!config.x10() || serverLook != 0)
		{
			restoreOrb();
		}
	}

	/** Whether the server has a look of its own for hits and hitpoints; applies a change of it. Client thread. */
	private boolean serverHasLook()
	{
		int look = HitsplatLook.of(client.getVarps());
		if (look != serverLook)
		{
			serverLook = look;
			applyOptions();
		}
		return look != 0;
	}

	/**
	 * A name label over an NPC (the home's ::shopnames, marked by the server with ShopLabelOverlay.TAG): drawn small and
	 * just over the head by ShopLabelOverlay, so the game's own bold line above the head is blanked. Other overhead
	 * text is left alone.
	 */
	@Subscribe
	public void onOverheadTextChanged(OverheadTextChanged event)
	{
		try
		{
			if (shopLabelOverlay.offer(event.getActor(), event.getOverheadText(), System.currentTimeMillis()))
			{
				event.getActor().setOverheadText("");
			}
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onOverheadTextChanged", e);
		}
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event)
	{
		shopLabelOverlay.forget(event.getNpc());
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		try
		{
			handleGameStateChanged(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onGameStateChanged", e); // never let a display option break the game
		}
	}

	private void handleGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			voiceKeys.set(null); // ended with the login; the next world sends its own, if it has voice
		}
		if (event.getGameState() != GameState.LOGGED_IN)
		{
			hitOverlay.clear();
			shopLabelOverlay.clear();
			ownChatCopy.clear();
		}
		else if (!hintShown)
		{
			hintShown = true;
			// the server's look arrives a moment after the player, and with one these options aren't used
			final long after = System.currentTimeMillis() + 5000;
			// once the local player exists (other plugins read it when a chat message arrives)
			clientThread.invokeLater(() ->
			{
				if (client.getGameState() != GameState.LOGGED_IN)
				{
					return true;
				}
				if (client.getLocalPlayer() == null || System.currentTimeMillis() < after)
				{
					return false;
				}
				if (!serverHasLook())
				{
					say("OldBlood options (health bars, x10 hits, old hitsplats): right-click the Settings button, or type ::oldblood.");
				}
				return true;
			});
		}
	}

	/**
	 * The server's world weather comes the same way (ServerWeather): kept for Real Weather and hidden.
	 * On a world with voice chat the server sends this login's voice key as a game message: it is
	 * kept for OldBlood Voice (which may be switched on later) and taken out of the chatbox here,
	 * in the plugin that is always on, so nobody sees it whether they use voice or not.
	 * The plain copy of an own public line with OldBlood's chat icons (OwnChatCopy) is taken out too.
	 */
	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		try
		{
			if (event.getType() != ChatMessageType.GAMEMESSAGE)
			{
				Player self = client.getLocalPlayer();
				if (self != null && ownChatCopy.offer(event.getType(), event.getName(), event.getMessage(),
					self.getName(), client.getGameCycle()))
				{
					hideChatLine(event);
				}
				return;
			}
			ServerWeather weather = ServerWeather.fromMessage(event.getMessage(), System.currentTimeMillis());
			String key = weather == null ? VoiceProtocol.keyFromMessage(event.getMessage()) : null;
			if (weather == null && key == null)
			{
				// an unknown "[weather] " line (a newer server) is hidden too
				if (event.getMessage() == null || !event.getMessage().startsWith(ServerWeather.PREFIX))
				{
					return;
				}
			}
			if (weather != null)
			{
				WeatherState.setServer(weather); // the world weather, for Real Weather (plugins.realweather)
			}
			if (key != null)
			{
				voiceKeys.set(key);
			}
			hideChatLine(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onChatMessage", e); // never let a display option break the game
		}
	}

	private void hideChatLine(ChatMessage event)
	{
		ChatLineBuffer buffer = client.getChatLineMap().get(event.getType().getType());
		if (buffer != null)
		{
			buffer.removeMessageNode(event.getMessageNode());
			client.refreshChat();
		}
	}

	/** The old OldBlood client's in-game options: right-click the Settings button to switch them. */
	@Subscribe
	public void onMenuOpened(MenuOpened event)
	{
		try
		{
			handleMenuOpened(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onMenuOpened", e); // never let a display option break the game
		}
	}

	private void handleMenuOpened(MenuOpened event)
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
		if (!settings || serverHasLook()) // the server's ::hitsplats, also in its ::settings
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

	/** ::hpbars, ::x10, ::oldhits flip their option; ::oldblood lists them. The server's ::hitsplats has them too. */
	@Subscribe
	public void onCommandExecuted(CommandExecuted event)
	{
		try
		{
			handleCommandExecuted(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onCommandExecuted", e); // never let a display option break the game
		}
	}

	private void handleCommandExecuted(CommandExecuted event)
	{
		String command = event.getCommand().toLowerCase();
		if (serverHasLook())
		{
			if (command.equals("oldblood"))
			{
				say("Hitsplats, health bars and Hitpoints: <col=00ff00>" + (serverLook == HitsplatLook.LOOK_2011 ? "2011, x10" : "OSRS")
					+ "</col> (::new or ::old to switch)");
			}
			return; // the other three are the server's to answer
		}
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
		setBars(config.necroticBars() && serverLook == 0);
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
		try
		{
			handleBeforeRender(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onBeforeRender", e); // never let a display option break the game
		}
	}

	private void handleBeforeRender(BeforeRender event)
	{
		// Asked every frame, so this is also where a switch of the server's look is noticed.
		if (client.getGameState() != GameState.LOGGED_IN || serverHasLook() || !config.x10())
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
		orbX10 = false; // as the game draws it: x10 itself in the server's 2011 look
		String text = String.valueOf(HitsplatLook.shown(client.getVarps(), client.getBoostedSkillLevel(Skill.HITPOINTS)));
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
	 * x10 and pre-EoC hitsplats. Revision 243 keeps an actor's hitsplats in a list of Hitsplat objects; the
	 * one just added is found there (same type, amount and end cycle). x10 multiplies its amount; the
	 * pre-EoC marks take it out of the list (so the game draws nothing) and draw the old mark instead.
	 */
	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		try
		{
			handleHitsplatApplied(event);
		}
		catch (RuntimeException | LinkageError e)
		{
			log.warn("OldBlood: {} failed", "onHitsplatApplied", e); // never let a display option break the game
		}
	}

	private void handleHitsplatApplied(HitsplatApplied event)
	{
		boolean x10 = config.x10();
		boolean old = config.oldHits();
		Hitsplat hit = event.getHitsplat();
		Actor actor = event.getActor();
		if (serverHasLook() || (!x10 && !old) || actor == null || hit == null
			|| !HitsplatLook.ownOptions(serverLook, hit.getHitsplatType()))
		{
			return;
		}
		int type = hit.getHitsplatType();
		int amount = hit.getAmount();
		boolean oldStyle = old && OldHits.isOldStyleType(type);
		try
		{
			List<Object> list = hitsplatList(actor);
			Hitsplat stored = list == null ? null : storedHitsplat(list, hit);
			if (oldStyle)
			{
				hitOverlay.add(mark(actor, type, amount * (x10 ? 10 : 1)));
				if (stored != null)
				{
					list.remove(stored); // the old mark replaces the game's own
				}
				return;
			}
			if (x10 && amount > 0)
			{
				setAmount(stored != null ? stored : hit, amount * 10);
			}
		}
		catch (ReflectiveOperationException | RuntimeException e)
		{
			log.debug("unable to change a hitsplat", e);
		}
	}

	/** Each actor class's hitsplat list field. */
	private final Map<Class<?>, Field> hitsplatLists = new ConcurrentHashMap<>();
	/** The hitsplat class's amount field, and its multiplier's inverse (the game stores amount x inverse). */
	private Field amountField;
	private int amountStoreMul;

	@SuppressWarnings("unchecked")
	private List<Object> hitsplatList(Actor actor) throws IllegalAccessException
	{
		Field f = hitsplatLists.get(actor.getClass());
		if (f == null)
		{
			for (Class<?> c = actor.getClass(); c != null && c != Object.class && f == null; c = c.getSuperclass())
			{
				for (Field field : c.getDeclaredFields())
				{
					if (Modifier.isStatic(field.getModifiers()) || !List.class.isAssignableFrom(field.getType()))
					{
						continue;
					}
					field.setAccessible(true);
					Object value = field.get(actor);
					if (value instanceof List && !((List<?>) value).isEmpty() && ((List<?>) value).get(0) instanceof Hitsplat)
					{
						f = field;
						break;
					}
				}
			}
			if (f == null)
			{
				return null;
			}
			hitsplatLists.put(actor.getClass(), f);
		}
		return (List<Object>) f.get(actor);
	}

	/** The stored hitsplat for this event: the same object, or the last one with the same type, amount and end. */
	static Hitsplat storedHitsplat(List<Object> list, Hitsplat hit)
	{
		Hitsplat match = null;
		for (Object o : list)
		{
			if (o == hit)
			{
				return hit;
			}
			if (o instanceof Hitsplat)
			{
				Hitsplat h = (Hitsplat) o;
				if (h.getHitsplatType() == hit.getHitsplatType() && h.getAmount() == hit.getAmount()
					&& h.getDisappearsOnGameCycle() == hit.getDisappearsOnGameCycle())
				{
					match = h;
				}
			}
		}
		return match;
	}

	/**
	 * Sets a hitsplat's amount. The game stores it times a multiplier's inverse in one int field; both are
	 * found once by writing 1 to each field in turn and reading getAmount() back.
	 */
	private void setAmount(Hitsplat hit, int amount) throws IllegalAccessException
	{
		if (amountField == null || !amountField.getDeclaringClass().isInstance(hit))
		{
			int before = hit.getAmount();
			amountField = null;
			for (Class<?> c = hit.getClass(); c != null && c != Object.class && amountField == null; c = c.getSuperclass())
			{
				for (Field f : c.getDeclaredFields())
				{
					if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class)
					{
						continue;
					}
					f.setAccessible(true);
					int was = f.getInt(hit);
					f.setInt(hit, 1);
					int mul = hit.getAmount();
					f.setInt(hit, was);
					if (mul != before && (mul & 1) == 1)
					{
						amountField = f;
						amountStoreMul = inverse(mul);
						break;
					}
				}
			}
			if (amountField == null)
			{
				return;
			}
		}
		amountField.setInt(hit, amount * amountStoreMul);
	}

	/** The inverse of an odd number modulo 2^32 (Newton's method). */
	static int inverse(int odd)
	{
		int x = odd;
		for (int i = 0; i < 5; i++)
		{
			x *= 2 - odd * x;
		}
		return x;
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
}

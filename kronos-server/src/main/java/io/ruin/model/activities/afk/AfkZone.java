package io.ruin.model.activities.afk;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCAction;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.LoginListener;
import io.ruin.model.inter.dialogue.NPCDialogue;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.actions.impl.pet.Pet;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Direction;
import io.ruin.model.map.Position;
import io.ruin.model.map.object.GameObject;
import io.ruin.model.map.object.actions.ObjectAction;
import io.ruin.model.skills.magic.spells.modern.ModernTeleport;
import io.ruin.model.stat.StatType;
import lombok.extern.slf4j.Slf4j;

import java.util.*;

/**
 * The Karn AFK Sanctuary (user 2026-11-21; rebuilt 2026-11-28 as its own island, "new park, mix"): map square 4937,
 * 1216-1279 x 4672-4735 (cache stage 67 PatchAfkPark), a hedged garden island in open sea with no way in or out but
 * teleports. Everything on it is a static map loc: fourteen non-depleting skilling stations ({@link AfkStation}, level
 * 50, no tools or supplies) on stone pads along three garden rows and a north row, the Karn arrival plaza in the south
 * (Edgeville portal, two bank chests, the AFK Leaderboard), the Surge's court in the middle. Only the AFK Masters are
 * spawned here.
 * <ul>
 * <li>Access: {@code ::afk} / {@code ::afkzone} / {@code ::afkskilling}, the Sanctuary portal + AFK Master east of the home
 * plaza (portal 3102,3506, Master 3101,3506). All of them need AFK time or an unlimited rank ({@link #mayEnter}); leaving is
 * always free (the Home portal on the island's plaza, or the AFK Master's Travel).</li>
 * <li>An action every {@link #ACTION_TICKS} ticks (1,500 an hour): XP from 30,000/hr at level 50 to 66,000/hr at 99
 * ({@link #xpPerAction}) and 1 Karn AFK token, both x(1 + donator bonus); outfit +10% XP; Double XP and the AFK skiller
 * scroll each x2. Each tick of station skilling spends one tick of AFK time ({@link AfkTime}).</li>
 * <li>Guards: one active AFK account per IP / hardware id ({@link #sameOwner}); one session per player, its payout clock
 * can't be reset by re-clicking or switching stations ({@link #LAST_PAY}); moving ends it; 25 minutes without input ends it
 * and logs the player out ({@link AfkIdle}).</li>
 * <li>Auto-resume: a player who logs out mid-session and logs back in on the same tile resumes after 60 seconds.</li>
 * </ul>
 * Everything runs on the game thread: the world events below and the click handlers; the maps are never touched from
 * another thread.
 */
@Slf4j
public final class AfkZone {

	private AfkZone() {
	}

	/** the island's map square (stage 67): sea all round, so this is exactly the reachable Sanctuary */
	public static final Bounds ZONE = new Bounds(1216, 4672, 1279, 4735, 0);
	/** the middle of the arrival plaza, just north of the Edgeville portal (::afk, the portals and Travel arrive here) */
	public static final Position ENTRANCE = new Position(1247, 4684, 0);
	static final Position HOME_ARRIVAL = new Position(3101, 3499, 0);
	static final int MASTER = 30269, WISP_NPC = 30270, HOME_PORTAL = 63335, EXIT_PORTAL = 63336, BOARD = 63341;
	public static final int TOKENS = 42816;
	static final int ACTION_TICKS = 4, ACTIONS_PER_HOUR = 6000 / ACTION_TICKS;
	static final int PET_CHANCE = 25_000;
	static final int RESUME_DELAY = 100;

	/** userId -> the player with an active session */
	static final Map<Integer, Player> ACTIVE = new LinkedHashMap<>();
	/** userId -> the tick of their last payout (re-clicking never brings the next one closer) */
	private static final Map<Integer, Long> LAST_PAY = new HashMap<>();

	public static boolean inZone(Player p) {
		return p.getPosition().inBounds(ZONE);
	}

	public static void register() {
		for (AfkStation s : AfkStation.VALUES)
			ObjectAction.register(s.objectId, 1, (p, obj) -> start(p, s, obj));
		ObjectAction.register(HOME_PORTAL, 1, (p, obj) -> travelIn(p));
		ObjectAction.register(EXIT_PORTAL, 1, (p, obj) -> travelHome(p));
		ObjectAction.register(BOARD, 1, (p, obj) -> AfkLedger.open(p));
		NPCAction.register(MASTER, "Talk-to", (p, n) -> talk(p, n));
		NPCAction.register(MASTER, "Trade", (p, n) -> AfkShop.open(p));
		NPCAction.register(MASTER, "AFK-time", (p, n) -> AfkTime.check(p));
		NPCAction.register(MASTER, "Travel", (p, n) -> {
			io.ruin.model.map.route.routes.TargetRoute.reset(p);
			if (inZone(p))
				travelHome(p);
			else
				travelIn(p);
		});
		AfkItems.register();
		AfkShop.register();
		AfkLedger.register();
		LoginListener.register(AfkZone::login);
		World.startEvent(e -> {
			e.delay(5); // the maps are in
			furnish();
			AfkSurge.schedule();
			while (true) {
				e.delay(1);
				try {
					tick();
					AfkSurge.tick();
					if (io.ruin.Server.currentTick() % 3 == 0)
						AfkHud.tick();
					if (io.ruin.Server.currentTick() % AfkLedger.REFRESH_TICKS == 0)
						AfkLedger.refresh();
				} catch (Throwable t) {
					log.error("AFK Sanctuary tick failed", t);
				}
			}
		});
	}

	/** the stations, banks, portal, leaderboard and decor are all in the map (stage 67): only the NPCs and the home portal */
	private static void furnish() {
		try {
			// the plaza: the AFK Master beside the Edgeville portal, facing north up the plaza (user 2026-11-28)
			new NPC(MASTER).spawn(1249, 4680, 0, Direction.NORTH, 0);
			// home: the Sanctuary portal at 3102,3506 with the AFK Master beside it facing south (user 2026-11-28)
			GameObject.spawn(HOME_PORTAL, 3102, 3506, 0, 10, 0);
			new NPC(MASTER).spawn(3101, 3506, 0, Direction.SOUTH, 0);
		} catch (Exception ex) {
			log.error("Unable to furnish the AFK Sanctuary", ex);
		}
	}

	/* ------------------------------------------------------------------ travel */

	public static void command(Player p) {
		travelIn(p);
	}

	private static String cannotTravel(Player p) {
		if (p.wildernessLevel > 20 || p.pvpAttackZone)
			return "You can't teleport from here.";
		if (p.getCombat().isDefending(10) || p.getCombat().isAttacking(10))
			return "You can't teleport while in combat.";
		if (p.inDynamicMap || p.boat != null)
			return "You can't teleport out of an instance from here.";
		if (p.isLocked())
			return "You're busy.";
		return null;
	}

	static void travelIn(Player p) {
		if (!mayEnter(p))
			return;
		teleport(p, ENTRANCE, "You arrive at the Karn AFK Sanctuary.");
	}

	/** entry (gate, commands, portals, the AFK Master) needs AFK time or an unlimited rank; staff always */
	static boolean mayEnter(Player p) {
		if (AfkTime.hasTime(p) || p.isAdmin())
			return true;
		p.sendMessage(Color.DARK_RED.wrap("You need AFK time to enter the Sanctuary. Vote (::vote) or buy time from the AFK Master."));
		return false;
	}

	static void travelHome(Player p) {
		teleport(p, HOME_ARRIVAL, null);
	}

	private static void teleport(Player p, Position to, String arrived) {
		String why = cannotTravel(p);
		if (why != null) {
			p.sendMessage(why);
			return;
		}
		stop(p, null);
		p.getMovement().startTeleport(event -> {
			ModernTeleport.playEffect(event, p);
			p.getMovement().teleport(to.getX(), to.getY(), to.getZ());
			if (arrived != null)
				p.sendMessage(Color.DARK_RED.wrap(arrived) + " AFK time: " + AfkTime.format(p) + ".");
		});
	}

	private static void talk(Player p, NPC n) {
		p.dialogue(new NPCDialogue(n, "Welcome, traveller. Rest your hands and let the Sanctuary work for you: level 50 in a skill"
				+ " opens its station. Votes keep your AFK time topped up."),
			new OptionsDialogue("AFK Master",
				new Option("Open the Token Shop.", () -> AfkShop.open(p)),
				new Option("Check or buy AFK time.", () -> AfkTime.check(p)),
				new Option(inZone(p) ? "Take me home." : "Take me to the AFK Sanctuary.", () -> {
					if (inZone(p))
						travelHome(p);
					else
						travelIn(p);
				}),
				new Option("How does it work?", () -> p.dialogue(new NPCDialogue(n,
					"Click a station to work it: XP and Karn AFK tokens every few seconds, no tools needed. Every 25 minutes a"
						+ " Fallen Astral Core lands in the centre: siphon it for triple tokens and a reward cache.")))));
	}

	/* ------------------------------------------------------------------ sessions */

	static void start(Player p, AfkStation station, GameObject obj) {
		AfkSession current = p.afkSession;
		if (current != null && current.station == station && current.tile.equals(p.getPosition()))
			return; // already at it: repeated clicks change nothing
		if (!inZone(p)) {
			p.sendMessage("Nothing interesting happens.");
			return;
		}
		if (station.isCore()) {
			if (!AfkSurge.active()) {
				p.sendMessage("The core has already faded.");
				return;
			}
		} else {
			int level = p.getStats().get(station.skill).fixedLevel;
			if (level < AfkStation.LEVEL) {
				p.sendMessage("You need level " + AfkStation.LEVEL + " " + station.skill.name() + " to use the " + station.label + ".");
				return;
			}
			if (!AfkTime.hasTime(p)) {
				p.sendMessage(Color.DARK_RED.wrap("You have no AFK time left. Vote (::vote) or buy time from the AFK Master."));
				return;
			}
		}
		Player other = altActive(p);
		if (other != null) {
			p.sendMessage(Color.DARK_RED.wrap("Another account on your connection is already AFK skilling here. Only one account per"
				+ " player may use the Sanctuary at a time."));
			return;
		}
		if (!p.getInventory().hasRoomFor(TOKENS)) {
			p.sendMessage("You need a free inventory slot for your Karn AFK tokens.");
			return;
		}
		if (current != null)
			ACTIVE.remove(p.getUserId());
		long now = io.ruin.Server.currentTick();
		long next = Math.max(now + ACTION_TICKS, LAST_PAY.getOrDefault(p.getUserId(), 0L) + ACTION_TICKS);
		AfkSession s = new AfkSession(station, p.getPosition().copy(), now, next);
		p.afkSession = s;
		ACTIVE.put(p.getUserId(), p);
		p.afkLastInputMs = System.currentTimeMillis();
		if (obj != null)
			p.face(obj);
		else
			p.face(station.x, station.y);
		p.animate(station.anim);
		p.sendMessage(station.startMessage);
		AfkHud.refresh(p);
	}

	/** ends the player's session (no-op without one); {@code message} null = silent */
	static void stop(Player p, String message) {
		AfkSession s = p.afkSession;
		ACTIVE.remove(p.getUserId());
		if (s == null)
			return;
		p.afkSession = null;
		if (p.isOnline()) {
			p.animate(-1);
			if (message != null)
				p.sendMessage(message);
			AfkHud.refresh(p);
		}
	}

	static void stopCore() {
		for (Player p : new ArrayList<>(ACTIVE.values()))
			if (p.afkSession != null && p.afkSession.station.isCore())
				stop(p, Color.DARK_RED.wrap("The Fallen Astral Core collapses into stardust."));
	}

	static void tick() {
		if (ACTIVE.isEmpty())
			return;
		long now = io.ruin.Server.currentTick();
		for (Player p : new ArrayList<>(ACTIVE.values())) {
			AfkSession s = p.afkSession;
			if (s == null || !p.isOnline()) {
				ACTIVE.remove(p.getUserId());
				continue;
			}
			if (!p.getPosition().equals(s.tile) || p.getCombat().isDead()) {
				stop(p, null);
				continue;
			}
			if (AfkIdle.idle(p)) {
				stop(p, Color.DARK_RED.wrap("You have been idle for 25 minutes and drift off..."));
				p.forceLogout();
				continue;
			}
			p.afkTicksTotal++;
			if (s.station.isCore()) {
				if (!AfkSurge.active()) {
					stop(p, null);
					continue;
				}
				AfkSurge.contribute(p);
			} else if (!AfkTime.spend(p)) {
				stop(p, Color.DARK_RED.wrap("Your AFK time has run out. Vote (::vote) or buy more from the AFK Master."));
				continue;
			}
			if (now >= s.nextPayTick) {
				s.nextPayTick = now + ACTION_TICKS;
				LAST_PAY.put(p.getUserId(), now);
				pay(p, s);
			}
		}
	}

	private static void pay(Player p, AfkSession s) {
		StatType skill = s.station.isCore() ? lowestSkill(p) : s.station.skill;
		double xp = xpPerAction(p, skill);
		// tokens first: no room / a full stack ends the session before anything is paid
		double owed = (s.station.isCore() ? 3 : 1) * (1 + AfkTime.bonus(p)) + s.tokenCarry;
		int tokens = (int) owed;
		int have = p.getInventory().getAmount(TOKENS);
		if ((long) have + tokens > Integer.MAX_VALUE) {
			stop(p, "Your Karn AFK token stack is full. Spend some at the AFK Master.");
			return;
		}
		if (tokens > 0 && p.getInventory().add(TOKENS, tokens) != tokens) {
			stop(p, "You need a free inventory slot for your Karn AFK tokens.");
			return;
		}
		s.tokenCarry = owed - tokens;
		s.tokens += tokens;
		p.afkTokensEarned += tokens;
		if (p.getStats().get(skill).experience >= io.ruin.model.stat.Stat.MAX_XP && !s.maxedWarned) {
			// addXp caps at Stat.MAX_XP: a maxed skill gains nothing and the client shows no XP drop (user 2026-11-21)
			s.maxedWarned = true;
			p.sendMessage(Color.DARK_RED.wrap("Your " + skill.name() + " experience is maxed: the Sanctuary still pays you tokens."));
		}
		p.getStats().addXp(skill, xp, false);
		s.xp += (long) xp;
		p.afkXpEarned += (long) xp;
		s.actions++;
		p.animate(s.station.anim);
		if (Random.rollDie(PET_CHANCE))
			Pet.CRIMSON_WISP.unlock(p, WISP_NPC);
	}

	/** 30,000 XP/hr at level 50 up to 66,000 at 99, one action's share, with the bonuses */
	static double xpPerAction(Player p, StatType skill) {
		int level = Math.min(99, Math.max(AfkStation.LEVEL, p.getStats().get(skill).fixedLevel));
		double perHour = 30_000 + 36_000.0 * (level - AfkStation.LEVEL) / (99 - AfkStation.LEVEL);
		double mult = 1 + AfkTime.bonus(p) + AfkItems.outfitBonus(p, skill);
		if (p.doubleExpTimer.isDelayed() || p.expBonus.isDelayed())
			mult *= 2;
		if (p.afkSkillerTimer.isDelayed())
			mult *= 2;
		return perHour / ACTIONS_PER_HOUR * mult;
	}

	/** the Surge's bonus skill: the player's lowest of the fourteen station skills */
	static StatType lowestSkill(Player p) {
		StatType best = null;
		int bestLevel = Integer.MAX_VALUE;
		for (AfkStation s : AfkStation.VALUES) {
			if (s.skill == null)
				continue;
			int level = p.getStats().get(s.skill).fixedLevel;
			if (level < bestLevel) {
				best = s.skill;
				bestLevel = level;
			}
		}
		return best;
	}

	/* ------------------------------------------------------------------ anti-alt */

	static Player altActive(Player p) {
		for (Player other : ACTIVE.values())
			if (other != p && other.isOnline() && sameOwner(p, other))
				return other;
		return null;
	}

	/**
	 * Same connection or same machine: the IP, or the client's hardware id (Karn's MAC / device fingerprint; placeholder
	 * "unknown..." ids never match, HWIDManager.isHwidValid). Account UUIDs are per account, so they can't tie alts.
	 */
	static boolean sameOwner(Player a, Player b) {
		if (a.getIp() != null && !a.getIp().isEmpty() && a.getIp().equals(b.getIp()))
			return true;
		return io.ruin.network.HWIDManager.isHwidValid(a.hwid) && a.hwid.equals(b.hwid);
	}

	static int activeCount() {
		return ACTIVE.size();
	}

	/* ------------------------------------------------------------------ login / logout */

	/** Player.finish (logout): remember a station session for auto-resume */
	public static void onLogout(Player p) {
		AfkSession s = p.afkSession;
		AfkLedger.record(p);
		ACTIVE.remove(p.getUserId());
		LAST_PAY.remove(p.getUserId());
		if (s != null && !s.station.isCore()) {
			p.afkResumeStation = s.station.ordinal();
			p.afkResumeX = s.tile.getX();
			p.afkResumeY = s.tile.getY();
			p.afkResumeZ = s.tile.getZ();
		}
		p.afkSession = null;
	}

	private static void login(Player p) {
		p.afkLastInputMs = System.currentTimeMillis();
		AfkItems.restoreTimers(p);
		int idx = p.afkResumeStation;
		p.afkResumeStation = -1;
		if (idx < 0 || idx >= AfkStation.VALUES.length)
			return;
		AfkStation station = AfkStation.VALUES[idx];
		int x = p.afkResumeX, y = p.afkResumeY, z = p.afkResumeZ;
		if (!p.getPosition().equals(x, y, z))
			return;
		p.sendMessage(Color.DARK_RED.wrap("Stay where you are: your " + station.label + " session resumes in 60 seconds."));
		World.startEvent(e -> {
			e.delay(RESUME_DELAY);
			if (p.isOnline() && p.afkSession == null && p.getPosition().equals(x, y, z))
				start(p, station, null);
		});
	}
}

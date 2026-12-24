package io.ruin.model.activities.bosses;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.activities.ActivityTimer;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.StepType;
import io.ruin.model.map.*;
import io.ruin.model.skills.prayer.Prayer;
import io.ruin.model.stat.StatType;
import io.ruin.utility.Misc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vardorvis (post-quest), OSRS mechanics on Karn's HP pool: every OSRS HP threshold (out of 700) is applied as a
 * percentage of max HP.
 * <p>
 * Melee auto every 5 ticks (32 -> 43 as his HP falls, 75% blocked by Protect from Melee); his Strength rises and his
 * Defence falls linearly with HP. Every auto and special heals him for half the damage dealt. Specials: Swinging Axes
 * (from the arena edges, first after three autos), Darting Spikes, and below 570/700 the Head Gaze. Strangle is not
 * implemented (it needs the spore-clicking interface).
 */
public class Vardorvis extends NPCCombat {
	private static final int headNPCId = 12226;
	private static final int axeNPCId = 12227;
	private static final int largeTendrilNPCId = 12225;

	private static final int MELEE_ANIM = 10341;
	private static final int MELEE_MAX_FULL_HP = 32, MELEE_MAX_LOW_HP = 43;
	private static final int DEFENCE_FULL_HP = 215, DEFENCE_LOW_HP = 145, STRENGTH_FULL_HP = 270, STRENGTH_LOW_HP = 360;
	private static final int AXE_MAX = 35, SPIKE_MAX = 25, BLEED_DAMAGE = 3, BLEED_TICKS = 14;
	private static final int HEAD_PRAYER_DRAIN = 10, HEAD_SLASH_TICKS = 3;

	/* OSRS thresholds out of 700 HP */
	private static final double ONE_AXE_ABOVE = 690 / 700.0, HEAD_BELOW = 570 / 700.0, ONE_DART_ABOVE = 500 / 700.0,
		ENRAGE_BELOW = 231 / 700.0, THREE_DARTS_BELOW = 130 / 700.0;

	Bounds headSpawnBounds;

	public boolean damagedPlayer = false;
	public boolean timerStarted = false;

	List<NPC> axes = new ArrayList<>();

	/** bumped on every death so a pending event from the previous fight never fires into the next one */
	private int fightId = 0;
	private int autosDone = 0;
	private int autosSinceAxes = 0;
	private int attacksSinceHead = 0;
	private int nextAttackDelay = 5;

	@Override
	public void init() {
		headSpawnBounds = new Bounds(npc.getPosition().getRegion().baseX + 38, npc.getPosition().getRegion().baseY + 23, npc.getPosition().getRegion().baseX + 44, npc.getPosition().getRegion().baseY + 29, 0);
		npc.respawnListener = n -> resetFight();
	}

	private void resetFight() {
		fightId++;
		autosDone = 0;
		autosSinceAxes = 0;
		attacksSinceHead = 0;
		axes.forEach(NPC::remove);
		axes.clear();
	}

	@Override
	public void follow() {
		if (npc.getId() == 12223)
			follow(1);
	}

	private double hpRatio() {
		return npc.getMaxHp() <= 0 ? 0 : Math.max(0, Math.min(1, (double) npc.getHp() / npc.getMaxHp()));
	}

	/** explicit adjacency: withinDistance(1) isn't one for him (DumbRoute routes him absolutely, no routeEntity) */
	private boolean inMeleeRange() {
		if (target == null || npc.getHeight() != target.getHeight())
			return false;
		Position closest = Misc.getClosestPosition(npc, target);
		return Math.max(Math.abs(closest.getX() - target.getAbsX()), Math.abs(closest.getY() - target.getAbsY())) == 1;
	}

	/** linear between the full-HP and the 0-HP value */
	private int scaled(int fullHp, int lowHp) {
		return (int) Math.round(lowHp + (fullHp - lowHp) * hpRatio());
	}

	@Override
	public boolean attack() {
		if (npc.getId() == 12228 || target == null || target.player == null)
			return false;
		if (!timerStarted) {
			timerStarted = true;
			target.player.vardorvisTimer = new ActivityTimer();
		}
		if (!inMeleeRange())
			return false;
		Player player = target.player;
		int delay = 5;

		// first axes after three autos, then a special in place of an auto now and then
		boolean axesDue = autosDone >= 3 && autosSinceAxes >= (hpRatio() < ENRAGE_BELOW ? 3 : 4);
		if (axesDue && axes.isEmpty()) {
			autosSinceAxes = 0;
			swingingAxes();
			if (hpRatio() < HEAD_BELOW && Random.get(hpRatio() < ENRAGE_BELOW ? 1 : 2) == 0)
				headGaze(player);
		} else if (autosDone >= 3 && Random.get(5) == 0) {
			delay += dartingSpikes(player);
		} else if (hpRatio() < HEAD_BELOW && attacksSinceHead >= (hpRatio() < ENRAGE_BELOW ? 4 : 6) && Random.get(2) == 0) {
			headGaze(player);
		}
		meleeAttack(player);
		autosDone++;
		autosSinceAxes++;
		attacksSinceHead++;
		nextAttackDelay = delay;
		return true;
	}

	@Override
	protected void afterAttack() {
		updateLastAttack(nextAttackDelay); // darts push his next auto back a tick each
	}

	@Override
	public void process() {
		if (npc.getId() == 12228 || npc.getHp() < 1)
			return;
		// OSRS: Strength 270 -> 360 and Defence 215 -> 145 as his HP falls
		getStat(StatType.Defence).currentLevel = scaled(DEFENCE_FULL_HP, DEFENCE_LOW_HP);
		getStat(StatType.Strength).currentLevel = scaled(STRENGTH_FULL_HP, STRENGTH_LOW_HP);
	}

	private void healFromDamage(Hit hit) {
		hit.postDamage(t -> {
			if (hit.damage > 1 && npc.getHp() > 0 && !isDead())
				npc.incrementHp(hit.damage / 2);
		});
	}

	protected Hit meleeAttack(Player player) {
		npc.animate(MELEE_ANIM);
		int maxDamage = scaled(MELEE_MAX_FULL_HP, MELEE_MAX_LOW_HP);
		boolean prayed = player.getPrayer().isActive(Prayer.PROTECT_FROM_MELEE);
		if (prayed)
			maxDamage = maxDamage / 4; // protection blocks 75%
		else
			damagedPlayer = true;
		Hit hit = new Hit(npc, AttackStyle.SLASH).randDamage(maxDamage).ignorePrayer();
		healFromDamage(hit);
		player.hit(hit);
		return hit;
	}

	private List<Player> getPlayers() {
		return npc.getPosition().getRegion().players;
	}

	/* ------------------------------------------------------------------ darting spikes */

	/** @return the ticks his next auto is delayed by (one per dart) */
	private int dartingSpikes(Player player) {
		double r = hpRatio();
		int darts = r > ONE_DART_ABOVE ? 1 : r > THREE_DARTS_BELOW ? 2 : 3;
		int id = fightId;
		npc.addEvent(e -> {
			for (int i = 0; i < darts; i++) {
				if (id != fightId || npc.getHp() < 1 || player.getCombat().isDead())
					return;
				spawnSpike(player.getPosition().copy(), id);
				e.delay(1);
			}
		});
		return darts;
	}

	private void spawnSpike(Position position, int id) {
		World.sendGraphics(2510, 0, 0, position);
		npc.addEvent(event -> {
			event.delay(3);
			if (id != fightId || npc.getHp() < 1)
				return;
			World.sendGraphics(2518, 0, 0, position);
			for (Player player : getPlayers()) {
				if (player.getPosition().equals(position)) {
					damagedPlayer = true;
					Hit hit = new Hit(npc).randDamage(SPIKE_MAX).ignorePrayer().ignoreDefence();
					healFromDamage(hit);
					player.hit(hit);
				}
			}
		});
	}

	/* ------------------------------------------------------------------ swinging axes */

	private void swingingAxes() {
		double r = hpRatio();
		int count = r > ONE_AXE_ABOVE ? 1 : r >= ENRAGE_BELOW ? (Random.get(2) == 0 ? 3 : 2) : 3;
		List<Direction> directions = new ArrayList<>(List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST,
			Direction.NORTH_EAST, Direction.NORTH_WEST, Direction.SOUTH_EAST, Direction.SOUTH_WEST));
		for (int i = 0; i < count && !directions.isEmpty(); i++) {
			Direction dir = Random.get(directions);
			directions.remove(dir);
			sendAxeFromDirection(dir);
		}
	}

	private void sendAxeFromDirection(Direction dir) {
		int bx = npc.getPosition().getRegion().baseX, by = npc.getPosition().getRegion().baseY;
		switch (dir) {
			case EAST -> throwAxe(bx + 47, by + 26, Direction.WEST, bx + 46, by + 26, -9, 0);
			case WEST -> throwAxe(bx + 35, by + 26, Direction.EAST, bx + 36, by + 26, 9, 0);
			case NORTH -> throwAxe(bx + 41, by + 32, Direction.SOUTH, bx + 41, by + 31, 0, -9);
			case SOUTH -> throwAxe(bx + 41, by + 20, Direction.NORTH, bx + 41, by + 21, 0, 9);
			case SOUTH_WEST -> throwAxe(bx + 36, by + 21, Direction.NORTH_EAST, bx + 37, by + 22, 9, 9);
			case SOUTH_EAST -> throwAxe(bx + 46, by + 21, Direction.NORTH_WEST, bx + 45, by + 22, -9, 9);
			case NORTH_WEST -> throwAxe(bx + 36, by + 31, Direction.SOUTH_EAST, bx + 37, by + 30, 9, -9);
			case NORTH_EAST -> throwAxe(bx + 46, by + 31, Direction.SOUTH_WEST, bx + 45, by + 30, -9, -9);
			default -> {
			}
		}
	}

	private void throwAxe(int tendrilX, int tendrilY, Direction face, int axeX, int axeY, int stepX, int stepY) {
		int id = fightId;
		NPC largeTendril = new NPC(largeTendrilNPCId).spawn(tendrilX, tendrilY, 0, face, 0);
		largeTendril.animate(10364);
		World.startEvent(event -> { // a world event, so the spawned tendril/axe are always cleaned up
			event.delay(1);
			largeTendril.animate(10365);
			event.delay(2);
			largeTendril.remove();
			if (id != fightId || npc.getHp() < 1 || npc.isRemoved())
				return;
			NPC axe = new NPC(axeNPCId).spawn(axeX, axeY, 0, face, 0);
			axes.add(axe);
			axe.step(stepX, stepY, StepType.WALK);
			Set<Player> struck = new HashSet<>();
			for (int t = 0; t < 10; t++) {
				if (id != fightId || npc.getHp() < 1 || npc.isRemoved())
					break;
				for (Player p : getPlayers()) {
					if (!struck.contains(p) && !p.getCombat().isDead() && p.getPosition().equals(axe.getPosition())) {
						struck.add(p);
						axeHit(p);
					}
				}
				event.delay(1);
			}
			axes.remove(axe);
			axe.remove();
		});
	}

	private void axeHit(Player p) {
		damagedPlayer = true;
		int max = p.getPrayer().isActive(Prayer.PROTECT_FROM_MELEE) ? AXE_MAX / 2 : AXE_MAX;
		Hit hit = new Hit(npc).randDamage(max).ignorePrayer().ignoreDefence();
		healFromDamage(hit);
		p.hit(hit);
		// bleed: 3 damage every 3 ticks for 14 ticks, every tick while the player runs
		p.addEvent(e -> {
			Position last = p.getPosition().copy();
			for (int t = 1; t <= BLEED_TICKS; t++) {
				e.delay(1);
				if (p.getCombat().isDead() || p.getHp() < 1 || !p.getPosition().isWithinDistance(npc.getPosition(), 32))
					return;
				boolean ran = p.getPosition().distance(last) >= 2;
				last = p.getPosition().copy();
				if (ran || t % 3 == 0)
					p.hit(new Hit().fixedDamage(BLEED_DAMAGE));
			}
		});
	}

	/* ------------------------------------------------------------------ head gaze */

	Projectile projectile = new Projectile(2521, 60, 31, 35, 35, 10, 0, 32);

	private void headGaze(Player player) {
		attacksSinceHead = 0;
		int id = fightId;
		NPC head = new NPC(headNPCId).spawn(headSpawnBounds.randomPosition());
		head.face(player);
		player.sendMessage(Color.RED.wrap("Vardorvis' head gazes upon you..."));
		World.startEvent(event -> {
			event.delay(1);
			int delay = projectile.send(head, player);
			head.remove();
			event.delay(World.getTicks(delay) + 1);
			if (id != fightId || npc.getHp() < 1 || npc.isRemoved() || player.getCombat().isDead())
				return;
			if (!player.getPrayer().isActive(Prayer.PROTECT_FROM_MISSILES)) {
				// OSRS: no damage; 10 prayer points and overheads disabled for 3 ticks
				damagedPlayer = true;
				player.getPrayer().drain(HEAD_PRAYER_DRAIN);
				player.getPrayer().deactivateProtectionPrayer();
				player.getPrayer().slashDelay.delay(HEAD_SLASH_TICKS);
			}
		});
	}
}

package io.ruin.model.activities.bosses;

import io.ruin.api.utils.Random;
import io.ruin.model.World;
import io.ruin.model.activities.ActivityTimer;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Direction;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.stat.StatType;
import io.ruin.utility.Misc;

import java.util.ArrayList;
import java.util.List;

/**
 * The Whisperer (post-quest), OSRS numbers on Karn's HP pool.
 * <p>
 * Every regular attack (10 ticks) is a volley of three projectiles, ranged (max 40) or magic (max 36), each fully
 * blocked by the matching protection prayer: all one style at the start, M-M-R / R-R-M after one special, M-R-M / R-M-R
 * after three. Four shadow tentacles follow each volley, surfacing four tiles from the player and converging on the
 * tile they were on (20 damage, at most one hit), in an X - or a + once two specials have happened. An adjacent player
 * is hit twice by melee (max 42, the second mirrors the first, prayer ignored). At 0 HP she heals 140/900 of her max HP,
 * restores her drained stats and enrages: one projectile every 2 ticks, R-R-M-M..., one tentacle per attack.
 * <p>
 * Not implemented (they need the sanity bar, the Shadow Realm layer and their interfaces): Corrupted Seeds, Screech,
 * Soul Siphon and the post-special binding. Their HP thresholds (80/55/30%) still advance the volley pattern.
 */
public class Whisperer extends NPCCombat {

	private final Projectile rangedProjectile = new Projectile(2444, 80, 33, 0, 100, 8, 255, 0).regionBased();
	private final Projectile magicProjectile = new Projectile(2445, 80, 33, 0, 100, 8, 255, 0).regionBased();

	private static final int ATTACK_ANIM = 10235, TENTACLE_ID = 12208;
	private static final int RANGED_MAX = 40, MAGIC_MAX = 36, MELEE_MAX = 42, TENTACLE_DAMAGE = 20;
	private static final int ATTACK_SPEED = 10, ENRAGE_SPEED = 2;
	private static final double ENRAGE_HEAL = 140 / 900.0;
	private static final double[] SPECIAL_THRESHOLDS = { 0.80, 0.55, 0.30 };

	public boolean damagedPlayer = false;
	public boolean timerStarted = false;

	private boolean enraged = false;
	private int specialsPassed = 0;
	private int enrageAttacks = 0;
	private int nextAttackDelay = ATTACK_SPEED;
	/** bumped on every reset so a pending event from the previous fight never fires into the next one */
	private int fightId = 0;

	@Override
	public void init() {
	}

	@Override
	public void process() {
	}

	@Override
	public void follow() {
		follow(10);
	}

	@Override
	public int getAggressionRange() {
		return 40;
	}

	@Override
	public int getAttackBoundsRange() {
		return 40;
	}

	public void resetVariables() {
		fightId++;
		damagedPlayer = false;
		timerStarted = false;
		enraged = false;
		specialsPassed = 0;
		enrageAttacks = 0;
	}

	private double hpRatio() {
		return npc.getMaxHp() <= 0 ? 0 : (double) npc.getHp() / npc.getMaxHp();
	}

	@Override
	public boolean attack() {
		if (target == null || target.player == null)
			return false;
		Player player = target.player;
		if (!timerStarted) {
			timerStarted = true;
			player.whispererTimer = new ActivityTimer();
		}
		while (specialsPassed < SPECIAL_THRESHOLDS.length && hpRatio() <= SPECIAL_THRESHOLDS[specialsPassed])
			specialsPassed++;

		if (enraged) {
			// R, R, M, M, ...
			boolean ranged = (enrageAttacks++ / 2) % 2 == 0;
			npc.animate(ATTACK_ANIM);
			sendProjectile(player, ranged, 0);
			soloTentacle(player);
			nextAttackDelay = ENRAGE_SPEED;
			return true;
		}
		if (adjacent(player)) {
			meleeAttack(player);
		} else {
			boolean[] styles = volleyStyles();
			npc.animate(ATTACK_ANIM);
			for (int i = 0; i < 3; i++)
				sendProjectile(player, styles[i], i);
			tentacles(player, specialsPassed >= 2 && Random.get(1) == 0);
		}
		nextAttackDelay = ATTACK_SPEED;
		return true;
	}

	@Override
	protected void afterAttack() {
		updateLastAttack(nextAttackDelay); // enrage attacks every 2 ticks
	}

	/** @return true for ranged, false for magic, per projectile */
	private boolean[] volleyStyles() {
		boolean first = Random.get(1) == 0;
		if (specialsPassed == 0)
			return new boolean[] { first, first, first };
		if (specialsPassed < 3)
			return new boolean[] { first, first, !first };
		return new boolean[] { first, !first, first };
	}

	private boolean adjacent(Player player) {
		Position closest = Misc.getClosestPosition(npc, player);
		return player.getHeight() == npc.getHeight()
			&& Math.max(Math.abs(closest.getX() - player.getAbsX()), Math.abs(closest.getY() - player.getAbsY())) == 1;
	}

	private void sendProjectile(Player player, boolean ranged, int index) {
		int id = fightId;
		npc.addEvent(e -> {
			if (index > 0)
				e.delay(index);
			int delay = (ranged ? rangedProjectile : magicProjectile).send(npc, player);
			e.delay(World.getTicks(delay) + 1);
			if (id != fightId || npc.getHp() < 1 || isDead() || player.getCombat().isDead())
				return;
			Hit hit = new Hit(npc, ranged ? AttackStyle.RANGED : AttackStyle.MAGIC).randDamage(ranged ? RANGED_MAX : MAGIC_MAX);
			hit.postDamage(t -> {
				if (hit.damage > 0)
					damagedPlayer = true;
			});
			player.hit(hit);
		});
	}

	private void meleeAttack(Player player) {
		int id = fightId;
		npc.animate(ATTACK_ANIM);
		int damage = Random.get(MELEE_MAX);
		player.hit(new Hit(npc, AttackStyle.SLASH).fixedDamage(damage).ignorePrayer().ignoreDefence());
		if (damage > 0)
			damagedPlayer = true;
		npc.addEvent(e -> {
			e.delay(1);
			if (id != fightId || npc.getHp() < 1 || player.getCombat().isDead())
				return;
			player.hit(new Hit(npc, AttackStyle.SLASH).fixedDamage(damage).ignorePrayer().ignoreDefence());
		});
	}

	/* ------------------------------------------------------------------ tentacles */

	/** tentacles never surface on the arena's edge tiles (the map handler's blocked ring) or under her */
	private boolean validTentacleTile(Position p) {
		Position spawn = npc.spawnPosition;
		int dx = p.getX() - spawn.getX(), dy = p.getY() - spawn.getY();
		if (dx < -7 || dx > 6 || dy < -6 || dy > 15)
			return false;
		int size = npc.getSize();
		return !(p.getX() >= npc.getAbsX() && p.getX() < npc.getAbsX() + size && p.getY() >= npc.getAbsY() && p.getY() < npc.getAbsY() + size);
	}

	private void tentacles(Player player, boolean plus) {
		int[][] dirs = plus ? new int[][] { { -1, 0 }, { 1, 0 }, { 0, 1 }, { 0, -1 } } : new int[][] { { -1, -1 }, { 1, 1 }, { -1, 1 }, { 1, -1 } };
		spawnTentacles(player, dirs);
	}

	private void soloTentacle(Player player) {
		int[][] all = { { -1, 0 }, { 1, 0 }, { 0, 1 }, { 0, -1 }, { -1, -1 }, { 1, 1 }, { -1, 1 }, { 1, -1 } };
		List<int[]> options = new ArrayList<>();
		Position c = player.getPosition();
		for (int[] d : all)
			if (validTentacleTile(c.translated(d[0] * 4, d[1] * 4)))
				options.add(d);
		if (!options.isEmpty())
			spawnTentacles(player, new int[][] { Random.get(options) });
	}

	private void spawnTentacles(Player player, int[][] dirs) {
		int id = fightId;
		Position centre = player.getPosition().copy();
		List<NPC> spawned = new ArrayList<>();
		List<Position> path = new ArrayList<>();
		path.add(centre);
		for (int[] d : dirs) {
			Position origin = centre.translated(d[0] * 4, d[1] * 4);
			if (!validTentacleTile(origin))
				continue;
			NPC tentacle = new NPC(TENTACLE_ID).spawn(origin.getX(), origin.getY(), origin.getZ(), faceToward(-d[0], -d[1]), 0);
			tentacle.animate(10263);
			spawned.add(tentacle);
			for (int i = 0; i < 4; i++)
				path.add(origin.translated(-d[0] * i, -d[1] * i));
		}
		if (spawned.isEmpty())
			return;
		// a world event so the tentacles are always removed, even if she despawns mid-attack
		World.startEvent(e -> {
			e.delay(2);
			spawned.forEach(t -> t.animate(10266));
			for (Position p : path)
				World.sendGraphics(2449, 0, 0, p);
			World.sendGraphics(2450, 0, 9, centre);
			e.delay(1);
			spawned.forEach(NPC::remove);
			if (id != fightId || npc.getHp() < 1 || npc.isRemoved() || player.getCombat().isDead())
				return;
			// only one tentacle can hit at a time
			for (Position p : path) {
				if (player.getPosition().equals(p)) {
					player.hit(new Hit(npc).fixedDamage(TENTACLE_DAMAGE).ignorePrayer().ignoreDefence());
					damagedPlayer = true;
					break;
				}
			}
		});
	}

	private static Direction faceToward(int dx, int dy) {
		if (dx == 0)
			return dy > 0 ? Direction.NORTH : Direction.SOUTH;
		if (dy == 0)
			return dx > 0 ? Direction.EAST : Direction.WEST;
		if (dx > 0)
			return dy > 0 ? Direction.NORTH_EAST : Direction.SOUTH_EAST;
		return dy > 0 ? Direction.NORTH_WEST : Direction.SOUTH_WEST;
	}

	/* ------------------------------------------------------------------ enrage */

	@Override
	public void startDeath(Hit killHit) {
		if (!enraged) {
			// OSRS: at 0 HP she heals 140 (of 900), restores her drained stats and enrages instead of dying
			enraged = true;
			enrageAttacks = 0;
			npc.clearHits();
			npc.setHp(Math.max(1, (int) Math.round(npc.getMaxHp() * ENRAGE_HEAL)));
			for (StatType stat : new StatType[] { StatType.Attack, StatType.Defence, StatType.Strength, StatType.Ranged, StatType.Magic })
				getStat(stat).currentLevel = getStat(stat).fixedLevel;
			npc.animate(ATTACK_ANIM);
			updateLastAttack(ENRAGE_SPEED);
			return;
		}
		super.startDeath(killHit);
	}
}

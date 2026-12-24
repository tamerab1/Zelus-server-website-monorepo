package io.ruin.model.activities.bosses;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.activities.ActivityTimer;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.Entity;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Direction;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.map.Tile;
import io.ruin.model.map.object.GameObject;
import io.ruin.model.skills.prayer.Prayer;
import io.ruin.utility.Misc;
import io.ruin.utility.TickDelay;

import java.util.*;

/**
 * The Leviathan (post-quest), OSRS numbers on Karn's HP pool.
 * <p>
 * Volleys of orbs (magic 32, ranged 24, melee 50, each fully blocked by its protection prayer) that speed up through
 * seven stages: 3-tick M/R, 2-tick M/R, 2-tick all, 1-tick M/R, 1-tick all, then all styles with faster projectiles
 * (2 ticks, then 1 tick to react). Each volley ends in a roar (up to 7) and a debris set that lands on the player's
 * tile (25 if you don't move) and stays for the fight. Bite (50, prayer blocks) when adjacent. Specials alternate
 * (random first): Lightning Barrage (35 conal spews + orbs, up to 20) and Smoke Blast (10 boulders one a tick, 25 and
 * a shove each, then an explosion of up to 60 unless you stand directly behind a boulder); he takes 33% less damage
 * during them. Below 20% he enrages: magic/ranged orbs every 2 ticks.
 * <p>
 * Not implemented: the shadow-spell stun / weak-point and the abyssal pathfinder. Specials therefore start on HP
 * (the existing thresholds, as a share of max HP) instead of on a stun.
 */
public class Leviathan extends NPCCombat {

	private static final int BITE_MAX = 50, MELEE_ORB_MAX = 50, RANGED_ORB_MAX = 24, MAGIC_ORB_MAX = 32, ROAR_MAX = 7,
		DEBRIS_MAX = 25, SMOKE_BOULDER_MAX = 25, SMOKE_EXPLOSION_MAX = 60, LIGHTNING_MAX = 20;
	private static final int DEBRIS_ID = 47590, ROAR_ANIM = 10282;
	private static final double ENRAGE_BELOW = 0.20;
	/** existing special thresholds (2500 and 1300 of the old 2500 pool), kept as a share of max HP */
	private static final double FIRST_SPECIAL_BELOW = 1.0, SECOND_SPECIAL_BELOW = 0.52;

	/** per volley stage (1-7): ticks between orbs, styles in use, orbs in the volley, orb flight speed (0 normal) */
	private static final int[] STAGE_DELAY = { 3, 2, 2, 1, 1, 1, 1 };
	private static final int[] STAGE_STYLES = { 2, 2, 3, 2, 3, 3, 3 };
	private static final int[] STAGE_COUNT = { 6, 8, 8, 12, 12, 12, 12 };
	private static final int[] STAGE_SPEED = { 0, 0, 0, 0, 0, 1, 2 };

	private final Projectile[][] orbs = {
		{ new Projectile(2489, 137, 25, 30, 56, 10, 15, 220), new Projectile(2489, 137, 25, 30, 36, 6, 15, 220), new Projectile(2489, 137, 25, 20, 20, 4, 15, 220) },
		{ new Projectile(2487, 137, 25, 30, 56, 10, 15, 220), new Projectile(2487, 137, 25, 30, 36, 6, 15, 220), new Projectile(2487, 137, 25, 20, 20, 4, 15, 220) },
		{ new Projectile(2488, 137, 25, 30, 56, 10, 15, 220), new Projectile(2488, 137, 25, 30, 36, 6, 15, 220), new Projectile(2488, 137, 25, 20, 20, 4, 15, 220) },
	};

	public int rallyTickDelay = 3;
	public int totalRallyStyles = 2;
	public int rallyCount = 6;
	/** the volley stage, 1-7 */
	public int order = 1;
	TickDelay meleeAttackDelay = new TickDelay();

	private Bounds[] BOSS_AREA;
	Bounds eastBounds;
	Bounds westBounds;
	Bounds southBounds;
	Bounds northBounds;
	Bounds northEastBounds;
	Bounds northWestBounds;
	Bounds southEastBounds;
	Bounds southWestBounds;

	public boolean inSpecial = false;
	public boolean inRally = false;
	public boolean unconventionalFailed = false;
	public int specialsDone = 0;

	public boolean damagedPlayer = false;

	private boolean timerStarted = false;
	private boolean enraged = false;
	private Boolean nextSpecialLightning = null;
	/** bumped on every respawn so a pending event from the previous fight never fires into the next one */
	private int fightId = 0;

	List<GameObject> rocks = new ArrayList<>();

	@Override
	public void init() {
		npc.hitListener = new HitListener().postDefend(this::postDefend).postDamage(this::postDamage);
		npc.deathEndListener = (entity, killer, killHit) -> clearDebris();
		npc.respawnListener = n -> {
			fightId++;
			clearDebris();
			timerStarted = false;
			enraged = false;
			nextSpecialLightning = null;
		};
		BOSS_AREA = new Bounds[] {
				new Bounds(new Position(npc.getPosition().getRegion().baseX + 24, npc.getPosition().getRegion().baseY + 26, 0),
						new Position(npc.getPosition().getRegion().baseX + 28, npc.getPosition().getRegion().baseY + 47, 0), 0),
				new Bounds(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 40, 0),
						new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 47, 0), 0),
				new Bounds(new Position(npc.getPosition().getRegion().baseX + 38, npc.getPosition().getRegion().baseY + 27, 0),
						new Position(npc.getPosition().getRegion().baseX + 43, npc.getPosition().getRegion().baseY + 47, 0), 0),
				new Bounds(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 25, 0),
						new Position(npc.getPosition().getRegion().baseX + 36, npc.getPosition().getRegion().baseY + 33, 0), 0)

		};
		northBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 30, npc.getPosition().getRegion().baseY + 40, 0),
				new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 47, 0), 0);
		northEastBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 36, npc.getPosition().getRegion().baseY + 40, 0),
				new Position(npc.getPosition().getRegion().baseX + 45, npc.getPosition().getRegion().baseY + 47, 0), 0);
		eastBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 33, 0),
				new Position(npc.getPosition().getRegion().baseX + 44, npc.getPosition().getRegion().baseY + 40, 0), 0);
		southEastBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 27, 0),
				new Position(npc.getPosition().getRegion().baseX + 46, npc.getPosition().getRegion().baseY + 32, 0), 0);
		southBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 22, 0),
				new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 34, 0), 0);
		southWestBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 22, npc.getPosition().getRegion().baseY + 26, 0),
				new Position(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 33, 0), 0);
		westBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 21, npc.getPosition().getRegion().baseY + 33, 0),
				new Position(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 39, 0), 0);
		northWestBounds = new Bounds(
				new Position(npc.getPosition().getRegion().baseX + 20, npc.getPosition().getRegion().baseY + 40, 0),
				new Position(npc.getPosition().getRegion().baseX + 30, npc.getPosition().getRegion().baseY + 47, 0), 0);

	}

	/** Removes every debris boulder; also called by the map handler when the instance closes mid-fight. */
	public void clearDebris() {
		rocks.forEach(GameObject::remove);
		rocks.clear();
	}

	private void postDamage(Hit hit) {
		if (hit.attackStyle == null || !hit.attackStyle.isRanged())
			unconventionalFailed = true;
	}

	private void postDefend(Hit hit) {
		if (inSpecial && hit.damage > 0)
			hit.damage = (int) (hit.damage * 0.67); // OSRS: 33% less damage taken during a special
	}

	private double hpRatio() {
		return npc.getMaxHp() <= 0 ? 0 : (double) npc.getHp() / npc.getMaxHp();
	}

	/** true when the fight this event belongs to is over, or its player has gone */
	private boolean aborted(int id, Player player) {
		return id != fightId || npc.getHp() < 1 || isDead() || npc.isRemoved() || player.getCombat().isDead()
			|| player.getHeight() != npc.getHeight() || !player.getPosition().isWithinDistance(npc.getPosition(), 32);
	}

	@Override
	public void follow() {

	}

	@Override
	public boolean attack() {
		if (target == null || target.player == null)
			return false;
		Player player = target.player;
		if (!timerStarted) {
			timerStarted = true;
			player.leviathanTimer = new ActivityTimer();
		}
		if (inSpecial)
			return true;
		if (adjacent(player) && meleeAttackDelay.finished() && Random.get(3) == 0) {
			bite(player);
			return true;
		}
		if (inRally)
			return true;
		if (!enraged && hpRatio() < ENRAGE_BELOW) {
			enraged = true;
			for (Player p : npc.getPosition().getRegion().players)
				p.sendMessage(Color.RED.wrap("The Leviathan becomes enraged!"));
			roarRockFall(player, false);
			return true;
		}
		sendOrbRally(player);
		return true;
	}

	private boolean adjacent(Player player) {
		Position closest = Misc.getClosestPosition(npc, player);
		return player.getHeight() == npc.getHeight()
			&& Math.max(Math.abs(closest.getX() - player.getAbsX()), Math.abs(closest.getY() - player.getAbsY())) == 1;
	}

	private void bite(Player player) {
		meleeAttackDelay.delay(4);
		npc.animate(10284);
		Hit hit = new Hit(npc, AttackStyle.CRUSH).randDamage(BITE_MAX).ignoreDefence();
		hit.postDamage(t -> {
			if (hit.damage > 0)
				damagedPlayer = true;
		});
		player.hit(hit);
	}

	@Override
	public void process() {
		if (target != null && target.isPlayer()) {
			if (target.player.getHp() > 25)
				unconventionalFailed = true;
		}
	}

	/* ------------------------------------------------------------------ volleys */

	private void applyStage() {
		int i = Math.max(1, Math.min(7, order)) - 1;
		rallyTickDelay = STAGE_DELAY[i];
		totalRallyStyles = STAGE_STYLES[i];
		rallyCount = STAGE_COUNT[i];
	}

	private void sendOrbRally(Player player) {
		if (inSpecial || inRally)
			return;
		inRally = true;
		int id = fightId;
		int delay, styles, count, speed;
		if (enraged) { // OSRS: magic and ranged orbs every 2 ticks
			delay = 2;
			styles = 2;
			count = 8;
			speed = 0;
		} else {
			applyStage();
			delay = rallyTickDelay;
			styles = totalRallyStyles;
			count = rallyCount;
			speed = STAGE_SPEED[Math.max(1, Math.min(7, order)) - 1];
		}
		npc.addEvent(e -> {
			for (int i = 0; i < count; i++) {
				e.delay(delay);
				if (aborted(id, player)) {
					inRally = false;
					return;
				}
				sendOrb(player, Random.get(1, styles), speed);
			}
			e.delay(3);
			if (aborted(id, player)) {
				inRally = false;
				return;
			}
			roarRockFall(player, true);
		});
	}

	/** @param style 1 magic, 2 ranged, 3 melee */
	private void sendOrb(Player player, int style, int speed) {
		int id = fightId;
		npc.animate(10281);
		npc.graphics(style == 1 ? 2483 : style == 2 ? 2484 : 2485, 0, 0);
		int duration = orbs[style - 1][speed].send(npc, player);
		npc.addEvent(e -> {
			e.delay(World.getTicks(duration) + 1);
			if (aborted(id, player))
				return;
			AttackStyle attackStyle = style == 1 ? AttackStyle.MAGIC : style == 2 ? AttackStyle.RANGED : AttackStyle.CRUSH;
			int max = style == 1 ? MAGIC_ORB_MAX : style == 2 ? RANGED_ORB_MAX : MELEE_ORB_MAX;
			Hit hit = new Hit(npc, attackStyle).randDamage(max).ignoreDefence();
			hit.postDamage(t -> {
				if (hit.damage > 0)
					damagedPlayer = true;
			});
			player.hit(hit);
		});
	}

	/** The roar after a volley: chip damage and a debris set that stays for the fight. */
	private void roarRockFall(Player player, boolean advanceStage) {
		inRally = true;
		int id = fightId;
		npc.animate(ROAR_ANIM);
		player.hit(new Hit(npc).randDamage(ROAR_MAX).ignoreDefence().ignorePrayer());
		if (advanceStage && order < 7)
			order++;
		List<Position> rockSpawnPositions = new ArrayList<>();
		for (int i = 0; i < 13; i++) {
			Position randomPos = BOSS_AREA[Random.get(BOSS_AREA.length - 1)].randomPosition();
			World.sendGraphics(2480, 0, 0, randomPos);
			rockSpawnPositions.add(randomPos);
		}
		npc.addEvent(e -> {
			e.delay(2);
			if (aborted(id, player)) {
				inRally = false;
				return;
			}
			for (Position position : rockSpawnPositions)
				dropDebris(position, player, DEBRIS_MAX);
			Position targetPosition = player.getPosition().copy();
			World.sendGraphics(2480, 0, 0, targetPosition);
			e.delay(2);
			if (aborted(id, player)) {
				inRally = false;
				return;
			}
			dropDebris(targetPosition, player, DEBRIS_MAX);
			e.delay(2);
			inRally = false;
			if (aborted(id, player) || enraged)
				return;
			double r = hpRatio();
			if ((specialsDone == 0 && r < FIRST_SPECIAL_BELOW) || (specialsDone == 1 && r < SECOND_SPECIAL_BELOW)) {
				specialsDone++;
				if (nextSpecialLightning == null)
					nextSpecialLightning = Random.get(1) == 0;
				if (nextSpecialLightning)
					lightningSpecial(player);
				else
					rockSpecial(player);
				nextSpecialLightning = !nextSpecialLightning;
			}
		});
	}

	private boolean hasRock(Position position) {
		for (GameObject rock : rocks)
			if (!rock.isRemoved() && rock.getPosition().equals(position))
				return true;
		return false;
	}

	private void dropDebris(Position position, Player player, int max) {
		if (player.getPosition().equals(position)) {
			player.hit(new Hit(npc).randDamage(max).ignoreDefence().ignorePrayer());
			damagedPlayer = true;
		}
		if (!hasRock(position))
			rocks.add(new GameObject(DEBRIS_ID, position.getX(), position.getY(), position.getZ(), 10, 0).spawn());
	}

	/* ------------------------------------------------------------------ smoke blast */

	Projectile rockThrowProjectile = new Projectile(2472, 187, 0, 30, 56, 13, 33, 220);

	private void rockSpecial(Player player) {
		if (inSpecial)
			return;
		inSpecial = true;
		int id = fightId;
		for (Player p : npc.getPosition().getRegion().players)
			p.sendMessage(Color.RED.wrap("The Leviathan begins to spit out debris...."));
		npc.addEvent(e -> {
			int lastLanding = 0;
			for (int i = 0; i < 10; i++) {
				if (aborted(id, player)) {
					inSpecial = false;
					return;
				}
				Position targetPos = player.getPosition().copy();
				npc.animate(10288);
				int flight = World.getTicks(rockThrowProjectile.send(npc, targetPos)) + 1;
				lastLanding = flight;
				npc.addEvent(land -> {
					land.delay(flight);
					if (aborted(id, player))
						return;
					if (player.getPosition().equals(targetPos)) {
						player.hit(new Hit(npc).randDamage(SMOKE_BOULDER_MAX).ignoreDefence().ignorePrayer());
						damagedPlayer = true;
						shove(player);
					}
					if (!hasRock(targetPos))
						rocks.add(new GameObject(DEBRIS_ID, targetPos.getX(), targetPos.getY(), targetPos.getZ(), 10, 0).spawn());
				});
				e.delay(1);
			}
			e.delay(lastLanding + 5);
			if (aborted(id, player)) {
				inSpecial = false;
				return;
			}
			for (Bounds bounds : BOSS_AREA)
				for (Position pos : bounds.getAllPositions())
					World.sendGraphics(1243, 0, 0, pos);
			if (!behindBoulder(player)) {
				player.hit(new Hit(npc).randDamage(SMOKE_EXPLOSION_MAX).ignoreDefence().ignorePrayer());
				damagedPlayer = true;
			}
			inSpecial = false;
		});
	}

	/** OSRS smoke blast: safe only directly behind a boulder, i.e. with one between you and him */
	private boolean behindBoulder(Player player) {
		int size = npc.getSize();
		Position centre = npc.getPosition().translated(size / 2, size / 2);
		Direction toBoss = Direction.getDirection(player.getPosition(), centre);
		return hasRock(player.getPosition().translated(toBoss.deltaX, toBoss.deltaY));
	}

	/** pushed to a random open tile of the 3x3 around the player */
	private void shove(Player player) {
		List<Position> options = new ArrayList<>();
		Position p = player.getPosition();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				if (dx == 0 && dy == 0)
					continue;
				Position o = p.translated(dx, dy);
				if (!hasClipping(o.getX(), o.getY()) && !hasRock(o))
					options.add(o);
			}
		}
		if (!options.isEmpty()) {
			Position o = Random.get(options);
			player.getMovement().teleport(o.getX(), o.getY(), o.getZ());
		}
	}

	/* ------------------------------------------------------------------ lightning barrage */

	Projectile lightningBallProjectile = new Projectile(2506, 137, 0, 30, 56, 10, 15, 220);

	private void sendLightningBall(Position randomPos, Player player) {
		int id = fightId;
		int delay = lightningBallProjectile.send(npc, randomPos);
		npc.addEvent(e -> {
			e.delay(World.getTicks(delay) + 1);
			World.sendGraphics(2504, 0, 0, randomPos);
			if (aborted(id, player))
				return;
			if (player.getPosition().equals(randomPos)) {
				damagedPlayer = true;
				player.hit(new Hit(npc).randDamage(LIGHTNING_MAX).ignoreDefence().ignorePrayer());
			}
		});
	}

	private void lightningSpecial(Player player) {
		if (inSpecial)
			return;
		inSpecial = true;
		int id = fightId;
		for (Player p : npc.getPosition().getRegion().players)
			p.sendMessage(Color.RED.wrap("The Leviathan charges up a lightning attack..."));
		npc.addEvent(e -> {
			npc.animate(10285);
			e.delay(1);
			npc.animate(10286);
			for (int i = 0; i < 35; i++) {
				if (aborted(id, player)) {
					inSpecial = false;
					return;
				}
				int lightningBallsSent = 0;
				int attempts = 0;
				while (lightningBallsSent < 8 && attempts++ < 64) {
					Position randomPos = BOSS_AREA[Random.get(BOSS_AREA.length - 1)].randomPosition();
					if (randomPos.distance(npc.getPosition()) < 2)
						continue;
					sendLightningBall(randomPos, player);
					lightningBallsSent++;
				}
				npc.face(player);
				List<Position> lightningPositions = new ArrayList<>();
				Position pp = player.getPosition();
				if (pp.inBounds(eastBounds)) {
					lightningPositions = getEastLightningPositions(player);
				} else if (pp.inBounds(westBounds)) {
					lightningPositions = getWestLightningPositions(player);
				} else if (pp.inBounds(southBounds)) {
					lightningPositions = getSouthLightningPositions(player);
				} else if (pp.inBounds(northBounds)) {
					lightningPositions = getNorthLightningPositions(player);
				} else if (pp.inBounds(northEastBounds)) {
					lightningPositions = getNorthEastLightningPositions(player);
				} else if (pp.inBounds(northWestBounds)) {
					lightningPositions = getNorthWestLightningPositions(player);
				} else if (pp.inBounds(southEastBounds)) {
					lightningPositions = getSouthEastLightningPositions(player);
				} else if (pp.inBounds(southWestBounds)) {
					lightningPositions = getSouthWestLightningPositions(player);
				}
				e.delay(2);
				if (aborted(id, player)) {
					inSpecial = false;
					return;
				}
				int rotations = 0;
				boolean struck = false;
				for (Position pos : lightningPositions) {
					rotations++;
					World.sendGraphics(2503, 0, rotations, pos);
					if (!struck && player.getPosition().equals(pos)) {
						struck = true;
						damagedPlayer = true;
						player.hit(new Hit(npc).randDamage(LIGHTNING_MAX).ignoreDefence().ignorePrayer());
					}
				}
			}
			inSpecial = false;
		});
	}

	public double dot(Position pointA, Position pointB) {
		return pointA.getX() * pointB.getX() + pointA.getY() * pointB.getY();
	}

	private List<Position> getEastLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		positions.add(startingTile);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() + 1, startingTile.getY() + i, startingTile.getZ()));
		}
		positions.add(new Position(startingTile.getX() + 2, startingTile.getY(), startingTile.getZ()));
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() + 3, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 4, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 1; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 5, startingTile.getY() + i, startingTile.getZ()));
			positions.add(new Position(startingTile.getX() + 6, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 1; i < 5; i++) {
			positions.add(new Position(startingTile.getX() + 7, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 1; i < 6; i++) {
			positions.add(new Position(startingTile.getX() + 8, startingTile.getY() + i, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getWestLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		positions.add(startingTile);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() - 1, startingTile.getY() + i, startingTile.getZ()));
		}
		positions.add(new Position(startingTile.getX() - 2, startingTile.getY(), startingTile.getZ()));
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() - 3, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 4, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 1; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 5, startingTile.getY() + i, startingTile.getZ()));
			positions.add(new Position(startingTile.getX() - 6, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 1; i < 5; i++) {
			positions.add(new Position(startingTile.getX() - 7, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 1; i < 6; i++) {
			positions.add(new Position(startingTile.getX() - 8, startingTile.getY() + i, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getSouthLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		positions.add(startingTile);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 1, startingTile.getZ()));
		}
		positions.add(new Position(startingTile.getX(), startingTile.getY() - 2, startingTile.getZ()));
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 3, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 4, startingTile.getZ()));
		}
		for (int i = 1; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 5, startingTile.getZ()));
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 6, startingTile.getZ()));
		}
		for (int i = 1; i < 5; i++) {
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 7, startingTile.getZ()));
		}
		for (int i = 1; i < 6; i++) {
			positions.add(new Position(startingTile.getX() + i, startingTile.getY() - 8, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getNorthLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		positions.add(startingTile);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 1, startingTile.getZ()));
		}
		positions.add(new Position(startingTile.getX(), startingTile.getY() + 2, startingTile.getZ()));
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 3, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 4, startingTile.getZ()));
		}
		for (int i = 1; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 5, startingTile.getZ()));
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 6, startingTile.getZ()));
		}
		for (int i = 1; i < 5; i++) {
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 7, startingTile.getZ()));
		}
		for (int i = 1; i < 6; i++) {
			positions.add(new Position(startingTile.getX() - i, startingTile.getY() + 8, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getSouthWestLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX(), startingTile.getY() - i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 1, startingTile.getY() - i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 2, startingTile.getY() - 1 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 3, startingTile.getY() - 2 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 4, startingTile.getY() - 3 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 5, startingTile.getY() - 3 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 5, startingTile.getY() - 4 - i, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getSouthEastLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX(), startingTile.getY() - i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 1, startingTile.getY() - i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 2, startingTile.getY() - 1 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 3, startingTile.getY() - 2 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 4, startingTile.getY() - 3 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 5, startingTile.getY() - 3 - i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 5, startingTile.getY() - 4 - i, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getNorthEastLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX(), startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 1, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 2, startingTile.getY() + 1 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 3, startingTile.getY() + 2 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 4, startingTile.getY() + 3 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() + 5, startingTile.getY() + 3 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() + 5, startingTile.getY() + 4 + i, startingTile.getZ()));
		}
		return positions;
	}

	private List<Position> getNorthWestLightningPositions(Entity target) {
		List<Position> positions = new ArrayList<>();
		Position startingTile = getLightningStartPosition(target);
		for (int i = 0; i < 2; i++) {
			positions.add(new Position(startingTile.getX(), startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 1, startingTile.getY() + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 2, startingTile.getY() + 1 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 3, startingTile.getY() + 2 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 4, startingTile.getY() + 3 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 4; i++) {
			positions.add(new Position(startingTile.getX() - 5, startingTile.getY() + 3 + i, startingTile.getZ()));
		}
		for (int i = 0; i < 3; i++) {
			positions.add(new Position(startingTile.getX() - 5, startingTile.getY() + 4 + i, startingTile.getZ()));
		}
		return positions;
	}

	private Position getClosestStartPoint(Entity target) {
		Position playerPos = target.getPosition().copy();
		Position closestPos = null;
		int closestDistance = Integer.MAX_VALUE;
		for (Position pos : getLightningStartingPositions()) {
			int distance = pos.distance(playerPos);
			if (distance < closestDistance) {
				closestDistance = distance;
				closestPos = pos;
			}
		}

		return closestPos;
	}

	private Position getLightningStartPosition(Entity target) {
		// Get the direction from the boss to the player
		Direction directionToPlayer = Direction.getDirection(npc.getPosition(), target.getPosition());

		boolean nextTileHasClipping = true;
		Position startPos = target.getPosition().copy();
		int distance = getClosestDistanceToStartPoint(target);
		if (startPos.inBounds(eastBounds))
			return new Position(startPos.getX() - distance, startPos.getY(), startPos.getZ());
		if (startPos.inBounds(westBounds))
			return new Position(startPos.getX() + distance, startPos.getY(), startPos.getZ());
		if (startPos.inBounds(southBounds))
			return new Position(startPos.getX(), startPos.getY() + distance, startPos.getZ());
		if (startPos.inBounds(northBounds))
			return new Position(startPos.getX(), startPos.getY() - distance, startPos.getZ());
		if (startPos.inBounds(northEastBounds))
			return new Position(startPos.getX() - distance, startPos.getY() - distance, startPos.getZ());
		if (startPos.inBounds(northWestBounds))
			return new Position(startPos.getX() + distance, startPos.getY() - distance, startPos.getZ());
		if (startPos.inBounds(southEastBounds))
			return new Position(startPos.getX() - distance, startPos.getY() + distance, startPos.getZ());
		if (startPos.inBounds(southWestBounds))
			return new Position(startPos.getX() + distance, startPos.getY() + distance, startPos.getZ());

		return startPos;
	}

	private boolean hasClipping(int x, int y) {
		return Tile.get(x, y, npc.getPosition().getZ(), true).clipping != 0;
	}

	private int getClosestDistanceToStartPoint(Entity target) {
		Position playerPos = target.getPosition().copy();
		int closestDistance = Integer.MAX_VALUE;
		for (Position pos : getLightningStartingPositions()) {
			int distance = pos.distance(playerPos);
			if (distance < closestDistance) {
				closestDistance = distance;
			}
		}
		return closestDistance;
	}

	private List<Position> getLightningPositionsForDirection(Direction patternDirection, Entity target) {
		// Create a map to store the lightning positions for each direction
		Map<Direction, List<Position>> lightningPositions = new HashMap<>();

		// Define the lightning positions for each direction
		lightningPositions.put(Direction.NORTH, getNorthLightningPositions(target));
		lightningPositions.put(Direction.EAST, getEastLightningPositions(target));
		lightningPositions.put(Direction.SOUTH, getSouthLightningPositions(target));
		lightningPositions.put(Direction.WEST, getWestLightningPositions(target));
		lightningPositions.put(Direction.NORTH_EAST, getNorthEastLightningPositions(target));
		lightningPositions.put(Direction.NORTH_WEST, getNorthWestLightningPositions(target));
		lightningPositions.put(Direction.SOUTH_EAST, getSouthEastLightningPositions(target));
		lightningPositions.put(Direction.SOUTH_WEST, getSouthWestLightningPositions(target));

		// Return the lightning positions for the specified direction
		return lightningPositions.get(patternDirection);
	}

	boolean isDiagonalMatch(Direction dir1, Direction dir2) {
		// Check if the two directions are diagonally opposite
		return (dir1 == Direction.NORTH_EAST && dir2 == Direction.SOUTH_WEST) ||
				(dir1 == Direction.NORTH_WEST && dir2 == Direction.SOUTH_EAST) ||
				(dir1 == Direction.SOUTH_EAST && dir2 == Direction.NORTH_WEST) ||
				(dir1 == Direction.SOUTH_WEST && dir2 == Direction.NORTH_EAST);
	}

	boolean isInLineWithPlayer(Position position, Player player) {
		// Check if the position is in line with the player's X or Y coordinate
		return position.getX() == player.getPosition().getX() || position.getY() == player.getPosition().getY();
	}

	List<Position> getLightningStartingPositions() {
		List<Position> positions = new ArrayList<>();
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 35, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 36, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 38, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 39, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 39, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 36, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 34, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 33, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 32, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 30, npc.getPosition().getRegion().baseY + 40, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 39, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 38, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 37, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 36, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 35, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 34, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 33, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 30, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 32, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 33, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 34, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 36, npc.getPosition().getRegion().baseY + 32, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 33, 0));
		positions.add(new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 34, 0));
		return positions;
	}
}

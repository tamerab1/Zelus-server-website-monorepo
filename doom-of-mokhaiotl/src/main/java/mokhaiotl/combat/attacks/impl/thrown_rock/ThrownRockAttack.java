package mokhaiotl.combat.attacks.impl.thrown_rock;

import core.api.Random;
import io.ruin.model.World;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.map.object.GameObject;
import mokhaiotl.combat.attacks.Attack;
import mokhaiotl.combat.attacks.impl.standard.StandardAttack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Rock Throw: a rock flies up and explodes 7 ticks later over the tile the player stood on.
 * The explosion disables overhead prayers, drops debris (up to 21 each, the player's own tile becomes
 * a solid rock) and launches 1 (delve 1), 2 (delves 2-3) or 3 (delve 4+) alternating magic/ranged
 * orbs one tick apart. Delve 8+ throws two identical rocks, and the first rock's orbs wait for the
 * second rock to explode.
 *
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-30
 */
public class ThrownRockAttack implements Attack {

	private static final int EXPLODE_TICKS = 7;
	private static final int SECOND_ROCK_DELAY = 2;
	private static final int ROCK_MAX_HIT = 21;
	private static final int DEBRIS_COUNT = 6;
	private static final int SOLID_ROCK_ID = 57286;

	private static final Projectile RANGED_ROCK_PROJECTILE = new Projectile(
		3384, 96, 128, 32, 128, 5, 30, 240
	).regionBased();

	private static final Projectile MAGIC_ROCK_PROJECTILE = new Projectile(
		3385, 96, 128, 32, 128, 5, 30, 240
	).regionBased();

	private static final Projectile RANGED_PROJECTILE = new Projectile(
		3380, 10, 30, 45, 96, 10, 20, 240
	).regionBased();

	private static final Projectile MAGIC_PROJECTILE = new Projectile(
		3379, 10, 30, 45, 96, 10, 20, 240
	).regionBased();

	private static final List<Integer> DEBRIS_PROJECTILE_IDS = List.of(
		3388, 3389, 3390, 3391, 3392, 3393, 3394, 3395,
		3396, 3397, 3398, 3399, 3400, 3401, 3402, 3403
	);

	@Override
	public void invoke(Player target, NPCCombat mokhaiotl) {
		var delveLevel = target.get("MOKHAIOTL_DELVE_LEVEL", 1);
		var magicFirst = Random.get() < 0.5;
		// Debris of the second rock never lands on a tile the first rock already targeted
		Set<Position> usedDebrisTiles = ConcurrentHashMap.newKeySet();
		if (delveLevel >= 8) {
			throwRock(target, mokhaiotl, delveLevel, magicFirst, usedDebrisTiles, SECOND_ROCK_DELAY);
			World.startEvent(SECOND_ROCK_DELAY, event -> {
				if (!isOver(mokhaiotl))
					throwRock(target, mokhaiotl, delveLevel, magicFirst, usedDebrisTiles, 0);
			});
		}
		else
			throwRock(target, mokhaiotl, delveLevel, magicFirst, usedDebrisTiles, 0);
	}

	private void throwRock(Player target, NPCCombat mokhaiotl, int delveLevel, boolean magicFirst,
						   Set<Position> usedDebrisTiles, int orbDelay) {
		var npc = mokhaiotl.getNpc();
		npc.animate(12411);
		var rockDestination = target.getPosition().copy();
		(magicFirst ? MAGIC_ROCK_PROJECTILE : RANGED_ROCK_PROJECTILE).send(npc.getCentrePosition(), rockDestination);

		World.startEvent(event -> {
			event.delay(EXPLODE_TICKS);
			if (isOver(mokhaiotl))
				return;
			target.getPrayer().deactivateProtectionPrayer();

			// the player's tile is marked for the solid rock, the rest of the debris lands around it
			var solidRockTile = target.getPosition().copy();
			var debrisTiles = pickDebrisTiles(rockDestination, solidRockTile, usedDebrisTiles);
			var landingDelay = 0;
			for (var tile : debrisTiles) {
				var delay = getDebrisProjectile(Random.get(DEBRIS_PROJECTILE_IDS)).send(rockDestination, tile);
				World.sendGraphics(3404, 0, delay, tile);
				landingDelay = Math.max(landingDelay, delay);
			}
			fireOrbs(target, mokhaiotl, delveLevel, magicFirst, rockDestination, orbDelay);

			event.delay(World.getTicks(landingDelay));
			if (isOver(mokhaiotl))
				return;
			for (var tile : debrisTiles) {
				if (target.getPosition().isAtPosition(tile)) {
					target.hit(new Hit(npc).randDamage(ROCK_MAX_HIT).ignoreDefence().ignorePrayer());
					break;
				}
			}
			var rock = GameObject.spawn(SOLID_ROCK_ID, solidRockTile, 10, Random.get(0, 3));
			if (Objects.nonNull(target.currentDynamicMap))
				target.currentDynamicMap.addSpawnedObject(rock);
		});
	}

	private void fireOrbs(Player target, NPCCombat mokhaiotl, int delveLevel, boolean magicFirst, Position source,
						  int orbDelay) {
		var orbs = delveLevel >= 4 ? 3 : delveLevel >= 2 ? 2 : 1;
		var maxHit = StandardAttack.getMaxHit(delveLevel, false);
		World.startEvent(event -> {
			if (orbDelay > 0)
				event.delay(orbDelay);
			for (int i = 0; i < orbs; i++) {
				if (isOver(mokhaiotl))
					return;
				// the orbs never repeat a style in a row
				var magic = (i % 2 == 0) == magicFirst;
				StandardAttack.fireOrb(target,
					magic ? AttackStyle.MAGIC : AttackStyle.RANGED,
					magic ? MAGIC_PROJECTILE : RANGED_PROJECTILE,
					source, mokhaiotl.getNpc(), maxHit);
				event.delay(1);
			}
		});
	}

	private List<Position> pickDebrisTiles(Position rockDestination, Position solidRockTile, Set<Position> usedDebrisTiles) {
		var candidates = new ArrayList<Position>();
		for (var pos : new Bounds(rockDestination, 4).getAllPositions()) {
			if (!pos.isAtPosition(solidRockTile) && !usedDebrisTiles.contains(pos))
				candidates.add(pos);
		}
		var tiles = new ArrayList<Position>();
		tiles.add(solidRockTile);
		for (int i = 0; i < DEBRIS_COUNT && !candidates.isEmpty(); i++)
			tiles.add(candidates.remove(Random.get(candidates.size() - 1)));
		usedDebrisTiles.addAll(tiles);
		return tiles;
	}

	private Projectile getDebrisProjectile(int projectileId) {
		return new Projectile(projectileId, 128, 0, 32, 96, 5, 20, 240).regionBased();
	}
}

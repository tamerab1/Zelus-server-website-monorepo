package io.ruin.model.activities.bosses.phantommuspah;

import io.ruin.api.utils.Random;
import io.ruin.model.World;
import io.ruin.model.activities.ActivityTimer;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.map.Tile;
import io.ruin.model.map.object.GameObject;
import io.ruin.model.skills.prayer.Prayer;
import io.ruin.model.var.VarPlayerRepository;

import java.util.ArrayList;
import java.util.List;

public class PhantomMuspah extends NPCCombat {
	private static final int MELEE = 12078;
	private static final int SHIELDED = 12079;
	private static final int RANGED = 12077;

	private final Projectile MAGIC_PROJECTILE = new Projectile(2327, 65, 20, 20, 15, 12, 15, 10);
	private final Projectile RANGED_PROJECTILE = new Projectile(2329, 65, 20, 20, 15, 12, 15, 10);

	/*
	 * OSRS numbers. Form-switch damage thresholds are fractions of OSRS's 850 HP so they scale with Karn HP.
	 */
	private static final double RANGED_FORM_SWITCH_FRACTION = 100.0 / 850.0;
	private static final double MELEE_FORM_SWITCH_FRACTION = 80.0 / 850.0;
	private static final int HITS_BETWEEN_SWITCHES = 4;
	private static final int RANGED_MAX = 61;
	private static final int RANGED_PROTECTED_MAX = 9;
	private static final int MAGIC_MAX = 72;
	private static final int MELEE_MAX = 34;
	private static final int HOMING_SPIKE_STEPS = 17; // 1 tile per 2 ticks, hardens after 34 ticks

	/*
	 * Final stand (OSRS: below 127 of 850 HP): teleport to the centre, 5 vulnerable ticks with an arena-wide shockwave
	 * (up to 80 unless a spike stands between Muspah and the player), then a 75-point prayer shield that loses 2 per
	 * Muspah attack and is drained further by Smite. While shielded Muspah takes no damage, attacks on a 5-tick cycle
	 * (ranged on tick 1, magic on tick 4) and Soul Splits, healing 50% of the damage it deals.
	 */
	private static final double SHIELD_PHASE_HP_FRACTION = 127.0 / 850.0;
	private static final int SHIELD_POINTS = 75;
	private static final int SHIELD_DRAIN_PER_ATTACK = 2;
	private static final int SHOCKWAVE_MAX = 80;
	private static final int SPIKE_OBJECT = 46695;
	private static final int SPIKE_RISING_OBJECT = 46693;
	private static final int POST_SHIELD_SPIKES = 12;
	private static final int ATTACKS_BETWEEN_SPIKE_WAVES = 4;

	boolean finalStand = false;
	boolean shieldTransition = false;
	boolean shieldActive = false;
	int shieldPoints = 0;
	int attacksSinceSpikeWave = 0;
	final List<Position> spikePositions = new ArrayList<>();

	int formSwitchCounter = 0;
	int hitsSinceSwitch = 0;
	boolean switchedOnce = false;

	List<Position> teleportPositions = new ArrayList<>();
	int currentTeleportIndex = 0;
	boolean teleporting = false;

	public boolean damagedPlayer = false;

	Bounds bossBounds;

	int specialsUsed = 0;
	public boolean targetUsedRun = false;

	boolean timerStarted = false;

	@Override
	public void init() {
		npc.hitListener = new HitListener().postDefend(this::postDefend).preDefend(this::preDefend)
				.preDamage(this::shieldPreDamage);
		teleportPositions
				.add(new Position(npc.getPosition().getRegion().baseX + 25, npc.getPosition().getRegion().baseY + 38, 0));
		teleportPositions
				.add(new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 38, 0));
		teleportPositions
				.add(new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 28, 0));
		teleportPositions
				.add(new Position(npc.getPosition().getRegion().baseX + 25, npc.getPosition().getRegion().baseY + 28, 0));
		bossBounds = new Bounds(npc.getPosition().getRegion().baseX + 20, npc.getPosition().getRegion().baseY + 23,
				npc.getPosition().getRegion().baseX + 41, npc.getPosition().getRegion().baseY + 45, npc.getPosition().getZ());
		specialsUsed = 0;
	}

	public void resetVariables() {
		// Always come back in the ranged form, whichever form it died in.
		if (npc.getId() != RANGED)
			npc.transform(RANGED);
		formSwitchCounter = 0;
		hitsSinceSwitch = 0;
		switchedOnce = false;
		specialsUsed = 0;
		targetUsedRun = false;
		currentTeleportIndex = 0;
		teleporting = false;
		timerStarted = false;
		damagedPlayer = false;
		finalStand = false;
		shieldTransition = false;
		shieldActive = false;
		shieldPoints = 0;
		attacksSinceSpikeWave = 0;
		spikePositions.clear();
	}

	/** While the prayer shield is up Muspah is immune; Smite drains the shield by a quarter of the hit instead. */
	private void shieldPreDamage(Hit hit) {
		if (!shieldActive)
			return;
		if (hit.attacker != null && hit.attacker.isPlayer() && hit.damage > 0
				&& hit.attacker.player.getPrayer().isActive(Prayer.SMITE)) {
			drainShield(hit.damage / 4);
		}
		hit.block();
		hit.damage = 0;
		hit.staticDamage = -1;
	}

	private void drainShield(int amount) {
		if (!shieldActive || amount <= 0)
			return;
		shieldPoints -= amount;
		if (shieldPoints <= 0)
			breakShield();
	}

	private void startFinalStand() {
		finalStand = true;
		shieldTransition = true;
		if (npc.getId() != RANGED)
			npc.transform(RANGED);
		npc.getMovement().teleport(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 35, 0);
		npc.animate(9930);
		World.startEvent(e -> {
			e.delay(4);
			if (npc.isRemoved() || npc.getHp() < 1)
				return;
			npc.animate(9923);
			for (Player p : npc.localPlayers()) {
				if (!p.getPosition().inBounds(bossBounds) || shockwaveBlocked(p.getPosition()))
					continue;
				damagedPlayer = true;
				p.hit(new Hit(npc).randDamage(SHOCKWAVE_MAX));
			}
			e.delay(1);
			if (npc.isRemoved() || npc.getHp() < 1)
				return;
			shieldTransition = false;
			shieldActive = true;
			shieldPoints = SHIELD_POINTS;
			if (target != null && target.isPlayer())
				target.player.sendMessage("The Phantom Muspah raises a prayer shield. Drain it with Smite!");
		});
	}

	/** A spike on any tile of the straight line between Muspah's centre and the player stops the shockwave. */
	private boolean shockwaveBlocked(Position playerPos) {
		Position centre = npc.getCentrePosition();
		int dx = playerPos.getX() - centre.getX();
		int dy = playerPos.getY() - centre.getY();
		int steps = Math.max(Math.abs(dx), Math.abs(dy));
		for (int i = 1; i < steps; i++) {
			int x = centre.getX() + Math.round((float) dx * i / steps);
			int y = centre.getY() + Math.round((float) dy * i / steps);
			if (Tile.getObject(SPIKE_OBJECT, x, y, playerPos.getZ()) != null)
				return true;
		}
		return false;
	}

	private void breakShield() {
		shieldActive = false;
		shieldPoints = 0;
		attacksSinceSpikeWave = 0;
		if (target != null && target.isPlayer())
			target.player.sendMessage("The Phantom Muspah's shield shatters!");
		// OSRS: back to the ranged form (still 5-tick), with a burst of spikes including one under the player.
		List<Position> burst = new ArrayList<>();
		if (target != null)
			burst.add(target.getPosition().copy());
		for (int i = 0; i < POST_SHIELD_SPIKES * 3 && burst.size() < POST_SHIELD_SPIKES; i++) {
			Position pos = bossBounds.randomPosition();
			if (Tile.get(pos) != null && Tile.get(pos).clipping == 0 && burst.stream().noneMatch(pos::equals))
				burst.add(pos);
		}
		burst.forEach(this::spawnSpike);
	}

	/** Every 4 attacks after the shield breaks, new spikes grow out of the existing clusters. */
	private void spikeWave() {
		if (spikePositions.isEmpty())
			return;
		for (int i = 0; i < 3; i++) {
			Position from = Random.get(spikePositions);
			Position pos = new Position(from.getX() + Random.get(-1, 1), from.getY() + Random.get(-1, 1), from.getZ());
			if (!pos.inBounds(bossBounds) || Tile.get(pos) == null || Tile.get(pos).clipping != 0)
				continue;
			if (Tile.getObject(SPIKE_OBJECT, pos.getX(), pos.getY(), pos.getZ()) != null)
				continue;
			spawnSpike(pos);
		}
	}

	private void preDefend(Hit hit) {
		if (hit.attacker != null && hit.attackStyle != null) {
			if (npc.getId() == MELEE) {
				if (hit.attackStyle == AttackStyle.MAGIC)
					hit.boostDefence(0.5);
			} else if (npc.getId() == RANGED) {
				if (hit.attackStyle == AttackStyle.MAGIC)
					hit.boostDefence(2.5);
			}
		}
		if (npc.getId() == 12082) {
			if (hit.attacker != null && hit.attacker.isPlayer()) {
				hit.attacker.getCombat().reset();
			}
		}
	}

	private void teleportSpecial() {
		teleporting = true;
		npc.transform(12082);
		if (target != null)
			target.getCombat().reset();
		startCloudEvent();
		World.startEvent(e -> {
			for (int i = 0; i < 15; i++) {
				e.delay(1);
				npc.animate(9930);
				npc.getMovement().teleport(getNextTeleportPosition());
				if (i == 14) {
					teleporting = false;
					npc.getMovement().teleport(npc.getPosition().getRegion().baseX + 31, npc.getPosition().getRegion().baseY + 35,
							0);
					npc.transform(RANGED);
				}
			}
		});
	}

	private void startCloudEvent() {
		World.startEvent(e -> {
			List<Cloud> clouds = new ArrayList<>();
			for (int i = 0; i < 20; i++) {
				Cloud cloud = new Cloud(12083, bossBounds.randomPosition(), npc);
				clouds.add(cloud);
			}
			e.delay(20);
			for (Cloud cloud : clouds) {
				cloud.remove();
			}
		});
	}

	private Position getNextTeleportPosition() {
		currentTeleportIndex++;
		if (currentTeleportIndex >= teleportPositions.size())
			currentTeleportIndex = 0;
		return teleportPositions.get(currentTeleportIndex);
	}

	private void homingSpecial() {
		World.startEvent(e -> {
			npc.animate(9923);
			e.delay(2);
			int spikesToSpawn = Random.get(2, 4);
			for (int i = 0; i < spikesToSpawn; i++) {
				Position spikePosition = getSpikePositionFromBoss();
				if (spikePosition == null) {
					continue;
				}
				handleSpikeEvent(spikePosition);
			}
		});
	}

	private void handleSpikeEvent(final Position startPosition) {
		World.startEvent(e -> {
			if (target == null) {
				return;
			}
			Position playerPosition = target.getPosition();
			Position currentPosition = startPosition.copy();
			GameObject spike = null;

			for (int i = 0; i < HOMING_SPIKE_STEPS; i++) {
				if (npc.getHp() < 1 || finalStand) {
					break;
				}
				e.delay(2);
				if (spike != null) {
					spike.remove();
				}

				int dx = playerPosition.getX() - currentPosition.getX();
				int dy = playerPosition.getY() - currentPosition.getY();

				// Move only one tile towards the player
				if (Math.abs(dx) > Math.abs(dy)) {
					currentPosition = new Position(currentPosition.getX() + Integer.compare(dx, 0), currentPosition.getY());
				} else {
					currentPosition = new Position(currentPosition.getX(), currentPosition.getY() + Integer.compare(dy, 0));
				}
				if (currentPosition.regionId() != npc.getPosition().regionId())
					continue;

				spike = GameObject.spawn(46697, currentPosition.getX(), currentPosition.getY(), currentPosition.getZ(), 10, 0)
						.spawn();

				if (currentPosition.equals(playerPosition)) {
					if (target != null) {
						damagedPlayer = true;
						target.hit(new Hit(npc).randDamage(12, 20));
					}
				}

				if (i == HOMING_SPIKE_STEPS - 1) {
					spike = GameObject.spawn(46695, currentPosition.getX(), currentPosition.getY(), currentPosition.getZ(), 10, 0)
							.spawn();
				}
			}
		});
	}


	private Position getSpikePositionFromBoss() {
		Bounds spikeArea = new Bounds(npc.getPosition().getX() - 2, npc.getPosition().getY() - 2,
				npc.getPosition().getX() + 2, npc.getPosition().getY() + 2, npc.getPosition().getZ());
		Position spikePosition = null;
		var max = 10;
		while (spikePosition == null && max-- > 0) {
			Position randomPosition = spikeArea.randomPosition();
			if (randomPosition.equals(npc.getPosition()))
				continue;
			if (Tile.get(randomPosition) == null || Tile.get(randomPosition).clipping != 0)
				continue;
			spikePosition = randomPosition;
		}
		return spikePosition;
	}

	private void postDefend(Hit hit) {
		if (finalStand)
			return;
		if (!teleporting && npc.getHp() > 0 && npc.getHp() <= npc.getMaxHp() * SHIELD_PHASE_HP_FRACTION) {
			startFinalStand();
			return;
		}
		if (!teleporting && hit.damage > 0) {
			formSwitchCounter += hit.damage;
			hitsSinceSwitch++;
			double fraction = npc.getId() == MELEE ? MELEE_FORM_SWITCH_FRACTION : RANGED_FORM_SWITCH_FRACTION;
			// After the first switch it also needs 4 separate hits before switching again.
			if (formSwitchCounter >= npc.getMaxHp() * fraction && (!switchedOnce || hitsSinceSwitch >= HITS_BETWEEN_SWITCHES)) {
				switchForm();
				switchedOnce = true;
				formSwitchCounter = 0;
				hitsSinceSwitch = 0;
			}
		}

		// OSRS: specials at 75% (637/850) and 50% (425/850).
		float npcHPPerc = (float) npc.getHp() / npc.getMaxHp();
		if (npcHPPerc <= 0.75 && specialsUsed == 0) {
			specialsUsed++;
			teleportSpecial();
		} else if (npcHPPerc <= 0.50 && specialsUsed == 1) {
			specialsUsed++;
			homingSpecial();
		}
	}

	@Override
	public void follow() {
		if (npc.getId() == MELEE)
			follow(2);

	}


	/** Melee form attacks every 5 ticks, the other forms every 6; kept per fight, not in the shared info. */
	@Override
	protected void afterAttack() {
		updateLastAttack(npc.getId() == MELEE || finalStand ? 5 : 6);
	}

	@Override
	public boolean attack() {
		if (!target.isPlayer())
			return false;
		if (!timerStarted) {
			timerStarted = true;
			target.player.phantomMuspahTimer = new ActivityTimer();
		}
		if (teleporting || shieldTransition)
			return false;
		if (shieldActive) {
			// 5-tick cycle: ranged lands on tick 1, the magic charge lands on tick 4.
			rangedAttack(target.player);
			drainShield(SHIELD_DRAIN_PER_ATTACK);
			Player victim = target.player;
			World.startEvent(e -> {
				e.delay(1);
				if (!shieldActive || npc.getHp() < 1 || npc.isRemoved())
					return;
				chargedMagicAttack(victim);
				drainShield(SHIELD_DRAIN_PER_ATTACK);
			});
			return true;
		}
		if (finalStand && ++attacksSinceSpikeWave >= ATTACKS_BETWEEN_SPIKE_WAVES) {
			attacksSinceSpikeWave = 0;
			spikeWave();
		}
		if (npc.getId() == MELEE && withinDistance(2)) {
			meleeAttack();
		} else if (npc.getId() == RANGED) {
			if (Random.get(10) == 0)
				chargedMagicAttack((Player) target);
			else
				rangedAttack((Player) target);
		}
		return true;
	}

	protected Hit meleeAttack() {
		npc.animate(9920);
		Hit hit = new Hit(npc, AttackStyle.SLASH, null).randDamage(MELEE_MAX);
		target.hit(hit);
		hit.preDamage(h -> {

			if (this.target == null) {
				return;
			}
			if (target.player == null) {
				return;
			}

			if (!target.player.getPrayer().isActive(Prayer.PROTECT_FROM_MELEE)) {
				damagedPlayer = true;
			}
		});
		return hit;
	}

	@Override
	public void process() {
		if (target != null && VarPlayerRepository.RUNNING.get(target.player) == 1) {
			targetUsedRun = true;
		}
	}

	private void switchForm() {
		if (npc.getId() == MELEE) {
			npc.transform(RANGED);
		} else if (npc.getId() == RANGED) {
			npc.transform(MELEE);
		}
		switchFormEvent();
	}

	private void switchFormEvent() {
		if (target != null)
			spawnSpike(target.getPosition().copy());
	}

	/** Telegraphs, then raises a spike; a player caught on it is hit and Muspah heals 75% of that. */
	private void spawnSpike(Position spikePos) {
		World.startEvent(e -> {
			if (target == null) {
				return;
			}
			for (int i = 0; i < 5; i++) {
				World.sendGraphics(2335, 0, 0, spikePos);
				e.delay(1);
			}
			if (target != null && target.getPosition().distance(spikePos) < 1) {
				damagedPlayer = true;
				Hit spikeHit = new Hit(npc).randDamage(20, 30);
				// OSRS: getting caught by the spike heals Muspah for ~75% of the damage dealt.
				spikeHit.postDamage(t -> npc.incrementHp(spikeHit.damage * 3 / 4));
				target.hit(spikeHit);
			}
			if (npc.isRemoved())
				return;
			GameObject spike = GameObject.spawn(SPIKE_RISING_OBJECT, spikePos.getX(), spikePos.getY(), spikePos.getZ(), 10, 0).spawn();
			e.delay(1);
			spike.setId(SPIKE_OBJECT);
			spikePositions.add(spikePos);
		});
	}

	private void rangedAttack(Player target) {
		World.startEvent(e -> {

			// NOTE: player might have teleported out.
			if (target != null && target.getPosition().distance(npc.getPosition()) > 64) {
				return;
			}

			npc.animate(9922);
			int delay = RANGED_PROJECTILE.send(npc, target);
			int damage = RANGED_MAX;
			e.delay(World.getTicks(delay));
			if (target == null || target.getHp() < 1 || target.getCombat().isDead())
				return;
			if (target.getPrayer().isActive(Prayer.PROTECT_FROM_MISSILES)) {
				damage = RANGED_PROTECTED_MAX;
			} else {
				damagedPlayer = true;
			}
			target.hit(soulSplit(new Hit(npc).randDamage(damage).ignorePrayer().clientDelay(delay)));
		});
	}

	/** Soul Split during the shield: Muspah heals half the damage it deals, rounded down. */
	private Hit soulSplit(Hit hit) {
		if (shieldActive)
			hit.postDamage(t -> npc.incrementHp(hit.damage / 2));
		return hit;
	}

	private void chargedMagicAttack(Player target) {
		World.startEvent(e -> {
			npc.animate(9918);
			npc.graphics(2319);
			e.delay(2);

			if (target == null || target.getHp() < 1 || target.getCombat().isDead()) {
				return;
			}

			// NOTE: player might have teleported out.
			if (target != null && target.getPosition().distance(npc.getPosition()) > 64) {
				return;
			}

			int delay = MAGIC_PROJECTILE.send(npc, target);
			// OSRS: Protect from Magic fully blocks the charged magic attack and its corruption.
			if (target.getPrayer().isActive(Prayer.PROTECT_FROM_MAGIC)) {
				target.hit(new Hit(npc).fixedDamage(0).ignorePrayer().clientDelay(delay));
			} else {
				target.hit(soulSplit(new Hit(npc).randDamage(MAGIC_MAX).ignorePrayer().clientDelay(delay)));
				damagedPlayer = true;
				target.sendMessage("The Phantom Muspah's magic attack has corrupted you!");
				startCorruptionEvent(target);
			}
		});
	}

	/** OSRS corruption: drains 3, 6 then 9 prayer points, one every 6 seconds. */
	private void startCorruptionEvent(Player player) {
		World.startEvent(e -> {
			for (int i = 1; i <= 3; i++) {
				e.delay(10);
				if (player.getHp() < 1 || player.getCombat().isDead() || !player.getPosition().inBounds(bossBounds))
					break;
				player.getPrayer().drain(3 * i);
			}
		});
	}
}

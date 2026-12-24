package io.ruin.model.activities.bosses;

import io.ruin.api.utils.Random;
import io.ruin.model.World;
import io.ruin.model.activities.ActivityTimer;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.combat.HitType;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.StepType;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.map.Region;
import io.ruin.process.event.Event;

import java.util.ArrayList;
import java.util.List;

/**
 * Scurrius, solo instance (OSRS wiki + /Strategies, Dec 2026):
 * <ul>
 * <li>4-tick attacks. Melee tail swipe 13, magic bolts 8, ranged fur 7 (the private-instance max hits); the matching
 * protection prayer negates each fully. Falling bricks: one on the player's tile, the rest random, 15-22.</li>
 * <li>Phase 1 (100-80%): melee and falling bricks.</li>
 * <li>At 80% he walks to a food pile and eats ten times; five of them heal 5 or 10 per player in the arena (1% / 2%
 * of max hp here, since the hp is Karn-scaled). While eating he doesn't melee but still uses magic, ranged, bricks and
 * rats. He stops after the tenth eat or once below 30%. Phase 2 is melee again.</li>
 * <li>Phase 3 (below 30%): from the centre, magic and ranged only, plus bricks and rats. Healed back to 30% or more
 * (by nothing in a solo fight, but kept OSRS-like) he returns to phase 2.</li>
 * <li>Six giant rats per summon; they stay after he dies.</li>
 * </ul>
 */
public class Scurrius extends NPCCombat {

	private static final int MELEE_MAX = 13, MAGIC_MAX = 8, RANGED_MAX = 7, BRICK_MIN = 15, BRICK_MAX = 22;
	private static final int EAT_THRESHOLD = 80, RANGED_THRESHOLD = 30; // percent of max hp
	private static final int EATS = 10, EAT_INTERVAL = 2, ATTACK_TICKS = 4;
	private static final int GIANT_RAT = 7223, MAX_RATS = 12;

	private static final Projectile MAGIC_PROJECTILE = new Projectile(2640, 60, 0, 0, 100, 30, 16, 64);
	private static final Projectile RANGED_PROJECTILE = new Projectile(2642, 44, 0, 0, 100, 30, 16, 64);

	private int phase = 1;
	private boolean busy; // walking to a food pile / eating / walking to the centre
	private boolean hasEaten;
	private int life; // bumped on death so a running event from the last life stops
	private Bounds bossBounds;
	private final List<Position> foodPosition = new ArrayList<>();

	@Override
	public void init() {
		npc.hitListener = new HitListener().postDamage(this::postDamage);
		npc.deathEndListener = (entity, killer, killHit) -> resetState();
		int baseX = npc.getPosition().getRegion().baseX, baseY = npc.getPosition().getRegion().baseY;
		bossBounds = new Bounds(baseX + 27, baseY + 4, baseX + 42, baseY + 18, 0);
		foodPosition.add(new Position(baseX + 35, baseY + 3, 0));
		foodPosition.add(new Position(baseX + 34, baseY + 3, 0));
		foodPosition.add(new Position(baseX + 43, baseY + 11, 0));
		foodPosition.add(new Position(baseX + 43, baseY + 12, 0));
		foodPosition.add(new Position(baseX + 35, baseY + 20, 0));
		foodPosition.add(new Position(baseX + 34, baseY + 20, 0));
	}

	private void resetState() {
		life++;
		phase = 1;
		busy = false;
		hasEaten = false;
		setAllowRetaliate(true);
	}

	private boolean belowPercent(int percent) {
		return npc.getHp() * 100 < npc.getMaxHp() * percent;
	}

	private void postDamage(Hit hit) {
		if (isDead() || npc.getHp() <= 0)
			return;
		if (phase == 1 && belowPercent(EAT_THRESHOLD)) {
			phase = 2;
			if (!hasEaten) {
				hasEaten = true;
				eat();
			}
		}
		if (phase == 2 && belowPercent(RANGED_THRESHOLD)) {
			phase = 3;
			if (!busy) // an eat in progress walks him to the centre itself when it stops
				walkToCentre();
		}
	}

	/* Food pile */

	private Position getFoodPositionStepTile(Position pos) {
		int baseX = npc.getPosition().getRegion().baseX, baseY = npc.getPosition().getRegion().baseY;
		if (pos.getY() == baseY + 3)
			return new Position(pos.getX(), pos.getY() + 1, pos.getZ());
		if (pos.getX() == baseX + 43)
			return new Position(pos.getX() - 1, pos.getY(), pos.getZ());
		if (pos.getY() == baseY + 20)
			return new Position(pos.getX(), pos.getY() - 1, pos.getZ());
		return pos;
	}

	private void eat() {
		busy = true;
		int myLife = life;
		Position trough = Random.get(foodPosition);
		Position stepTile = getFoodPositionStepTile(trough);
		setAllowRetaliate(false);
		reset();
		World.startEvent(e -> {
			walkTo(e, stepTile, myLife);
			if (stale(myLife))
				return;
			npc.resetSteps();
			npc.lock();
			for (int tick = 1; tick <= EATS * EAT_INTERVAL; tick++) {
				e.delay(1);
				if (stale(myLife) || phase == 3)
					break;
				Player player = arenaPlayer();
				if (player == null)
					break;
				if (tick % EAT_INTERVAL == 0) { // ticks 2, 4 ... 20: ten eats, every other one heals
					npc.face(trough.getX(), trough.getY());
					npc.animate(10689);
					if ((tick / EAT_INTERVAL) % 2 == 1) {
						int perPlayer = npc.getMaxHp() * (Random.get(1) == 0 ? 1 : 2) / 100;
						npc.hit(new Hit(HitType.HEAL).fixedDamage(perPlayer * arenaPlayerCount()));
					}
				} else if (tick % ATTACK_TICKS == 3) { // ticks 3, 7 ... 19: his 4-tick attacks between bites
					rangedOrMagic(player, true);
					if (Random.get(5) == 0)
						fallingBrick(player);
					else if (Random.get(7) == 0)
						spawnRats(player);
				}
			}
			if (stale(myLife))
				return;
			npc.unlock();
			if (phase == 3) {
				walkTo(e, centre(), myLife);
				if (stale(myLife))
					return;
			}
			busy = false;
			setAllowRetaliate(true);
		});
	}

	private void walkToCentre() {
		busy = true;
		int myLife = life;
		setAllowRetaliate(false);
		reset();
		World.startEvent(e -> {
			walkTo(e, centre(), myLife);
			if (stale(myLife))
				return;
			busy = false;
			setAllowRetaliate(true);
		});
	}

	/** Walks towards a tile, giving up after 20 ticks so a blocked path can't leave him passive forever. */
	private void walkTo(Event e, Position pos, int myLife) {
		npc.stepAbs(pos.getX(), pos.getY(), StepType.WALK);
		for (int i = 0; i < 20 && npc.getPosition().distance(pos) > 1 && !stale(myLife); i++)
			e.delay(1);
	}

	private boolean stale(int myLife) {
		return myLife != life || isDead() || npc.isRemoved();
	}

	private Position centre() {
		return new Position(bossBounds.getCenterX(), bossBounds.getCenterY(), npc.getPosition().getZ());
	}

	private Player arenaPlayer() {
		if (target != null && target.player != null && target.player.isOnline())
			return target.player;
		for (Player p : npc.localPlayers()) {
			if (inArena(p))
				return p;
		}
		return null;
	}

	/** the floor plus the food-pile edges just outside {@link #bossBounds} */
	private boolean inArena(Player p) {
		return bossBounds.inBounds(p.getPosition(), 2);
	}

	private int arenaPlayerCount() {
		int count = 0;
		for (Player p : npc.localPlayers()) {
			if (inArena(p))
				count++;
		}
		return Math.max(1, count);
	}

	/* Attacks */

	@Override
	public void follow() {
		if (!busy && phase != 3) // scripted walks own his movement; he holds the centre in phase 3
			follow(1);
	}

	@Override
	public boolean attack() {
		if (busy || target == null || target.player == null)
			return false;
		Player player = target.player;
		if (!timerStarted) { // NPCCombat stops the timer and clears this on the kill
			timerStarted = true;
			player.scurriusTimer = new ActivityTimer();
		}
		if (phase == 3) {
			if (Random.get(4) == 0)
				fallingBrick(player);
			else if (Random.get(7) == 0)
				spawnRats(player);
			else
				rangedOrMagic(player, false);
			return true;
		}
		if (!withinDistance(1))
			return false;
		if (Random.get(5) == 0)
			fallingBrick(player);
		else if (phase == 2 && Random.get(7) == 0)
			spawnRats(player);
		else
			tailSwipe(player);
		return true;
	}

	private void tailSwipe(Player player) {
		npc.face(player);
		npc.animate(10692);
		player.hit(new Hit(npc, AttackStyle.SLASH).randDamage(MELEE_MAX));
	}

	private void rangedOrMagic(Player player, boolean healing) {
		boolean magic = Random.get(1) == 0;
		npc.animate(magic ? (healing ? 10697 : 10696) : (healing ? 10695 : 10694));
		int duration = (magic ? MAGIC_PROJECTILE : RANGED_PROJECTILE).send(npc, player);
		player.hit(new Hit(npc, magic ? AttackStyle.MAGIC : AttackStyle.RANGED).randDamage(magic ? MAGIC_MAX : RANGED_MAX)
				.clientDelay(duration));
	}

	private void fallingBrick(Player player) {
		npc.animate(10698);
		for (int i = 0; i < 10; i++) {
			Position pos = i == 0 ? player.getPosition().copy() : bossBounds.randomPosition();
			World.sendGraphics(2644, 0, 0, pos.getX(), pos.getY(), pos.getZ());
			World.startEvent(e -> {
				e.delay(2);
				for (Player p : npc.localPlayers()) {
					if (p.getPosition().equals(pos))
						p.hit(new Hit(npc).randDamage(BRICK_MIN, BRICK_MAX));
				}
			});
		}
	}

	private void spawnRats(Player player) {
		long rats = npc.localNpcs().stream().filter(n -> n.getId() == GIANT_RAT && !n.isRemoved()).count();
		if (rats + 6 > MAX_RATS)
			return;
		npc.animate(10706);
		Region region = npc.getPosition().getRegion();
		for (int i = 0; i < 6; i++) {
			NPC rat = new NPC(GIANT_RAT).spawn(bossBounds.randomPosition());
			rat.getCombat().setTarget(player);
			rat.getDef().occupyTiles = false;
			rat.hitListener = new HitListener().preDamage(hit -> hit.damage = rat.getHp());
			// rats outlive Scurrius, but not the instance: clear them once nobody is left in it
			World.startEvent(e -> {
				while (!rat.isRemoved()) {
					if (region.players.isEmpty()) {
						rat.remove();
						break;
					}
					e.delay(5);
				}
			});
		}
	}

	@Override
	public int getAggressionRange() {
		return 25;
	}

	@Override
	public int getAttackBoundsRange() {
		return 25;
	}

	@Override
	public void process() {
		if (target == null && !busy && !isDead()) {
			Player player = arenaPlayer();
			if (player != null)
				setTarget(player);
		}
		if (phase == 3 && !busy && !belowPercent(RANGED_THRESHOLD))
			phase = 2; // "if he heals above 30%, he returns to phase 2"
	}
}

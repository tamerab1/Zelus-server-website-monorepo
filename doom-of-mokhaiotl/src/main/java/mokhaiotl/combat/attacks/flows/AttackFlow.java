package mokhaiotl.combat.attacks.flows;

import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Player;
import io.ruin.utility.TickDelay;
import mokhaiotl.combat.MokhaiotlCombat;
import mokhaiotl.combat.attacks.Attack;
import mokhaiotl.combat.attacks.impl.BurrowAttack;
import mokhaiotl.combat.attacks.impl.DemonicLarvaeAttack;
import mokhaiotl.combat.attacks.impl.ShockwaveAttack;
import mokhaiotl.combat.attacks.impl.standard.MagicAttack;
import mokhaiotl.combat.attacks.impl.standard.MeleeAttack;
import mokhaiotl.combat.attacks.impl.standard.MeleeLickAttack;
import mokhaiotl.combat.attacks.impl.standard.RangedAttack;
import mokhaiotl.combat.attacks.impl.thrown_rock.ThrownRockAttack;

import java.util.List;
import java.util.Random;

/**
 * The Doom's attack rotation. One flow serves every delve level; what changes per delve lives in the
 * attacks themselves (max hits, rock orbs, shockwave count, larvae) and in the car phase gate below.
 *
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-30
 */
public class AttackFlow {

	private static final int SHIELDED_ID = 14708;
	private static final int BURROWED_ID = 14709;
	/** Shockwaves open roughly a minute into the fight and repeat at that interval. */
	private static final int SHOCKWAVE_INTERVAL = 100;
	private static final double CAR_PHASE_HP_THRESHOLD = 0.75;

	protected final Random random = new Random();
	private final TickDelay shockwaveCooldown = new TickDelay();
	private int attackCounter = 0;
	private boolean shockwavePending = false;
	/** Attacks since the last car phase ended, or -1 before the first one. */
	private int attacksSinceCarPhase = -1;

	private final List<Attack> standardAttacks = List.of(
		new RangedAttack(),
		new MagicAttack(),
		new MeleeAttack()
	);

	public void init() {
		shockwaveCooldown.delay(SHOCKWAVE_INTERVAL);
		attackCounter = 0;
		shockwavePending = false;
		attacksSinceCarPhase = -1;
	}

	/** Delve 5+: the volatile earth spawns as soon as the car phase ends. */
	public void onCarPhaseEnded() {
		shockwavePending = true;
		attacksSinceCarPhase = 0;
	}

	/**
	 * @return true if the Doom attacked (starts its attack delay), false to try again next tick.
	 */
	public boolean handleAttackFlow(Player target, MokhaiotlCombat mokhaiotl) {
		var npc = mokhaiotl.getNpc();
		if (npc.isLocked() || mokhaiotl.isCharging() || npc.getId() == SHIELDED_ID)
			return false;
		var delveLevel = mokhaiotl.getDoomOfMokhaiotl().getDelveLevel();

		if (mokhaiotl.isBurrowed()) {
			// Delve 6+: the burrowed Doom keeps firing orbs between zooms, delve 5 has no projectiles
			if (delveLevel >= 6 && npc.getId() == BURROWED_ID) {
				standardAttack(target, mokhaiotl, delveLevel);
				return true;
			}
			return false;
		}

		// Volatile earth spawns alongside a normal attack; the shockwave itself follows 20 ticks later
		if (shockwavePending || shockwaveCooldown.finished()) {
			new ShockwaveAttack().invoke(target, mokhaiotl);
			shockwavePending = false;
			shockwaveCooldown.delay(SHOCKWAVE_INTERVAL);
		}

		// Demonic Larvae (spawn without using an attack)
		if (attackCounter > 2 && attackCounter % 5 == 0)
			new DemonicLarvaeAttack().invoke(target, mokhaiotl);

		if (isAdjacent(target, npc))
			new MeleeLickAttack().invoke(target, mokhaiotl);
		else if (isCarPhaseReady(npc, delveLevel))
			new BurrowAttack().invoke(target, mokhaiotl);
		else if (isChargeAttackProcReady(mokhaiotl)) {
			// the melee charge always comes with a Rock Throw
			chargeAttack(mokhaiotl);
			new ThrownRockAttack().invoke(target, mokhaiotl);
		}
		else if (attackCounter > 2 && attackCounter % 3 == 0)
			new ThrownRockAttack().invoke(target, mokhaiotl);
		else
			standardAttack(target, mokhaiotl, delveLevel);

		attackCounter++;
		if (attacksSinceCarPhase >= 0)
			attacksSinceCarPhase++;
		return true;
	}

	/**
	 * Delve 5+: the car phase starts at 75% HP, and again once the post-burrow rotation is done
	 * (volatile earth, 3 attacks (4 at delve 6+), shockwave, 2 attacks).
	 */
	private boolean isCarPhaseReady(NPC npc, int delveLevel) {
		if (delveLevel < 5 || npc.getHpPercentage() > CAR_PHASE_HP_THRESHOLD)
			return false;
		var rotationLength = delveLevel >= 6 ? 6 : 5;
		return attacksSinceCarPhase == -1 || attacksSinceCarPhase >= rotationLength;
	}

	private boolean isChargeAttackProcReady(MokhaiotlCombat mokhaiotl) {
		return !mokhaiotl.isCharging() &&
			attackCounter > 10 &&
			attackCounter % 14 == 0;
	}

	private void chargeAttack(MokhaiotlCombat mokhaiotl) {
		mokhaiotl.getNpc().animate(12408);
		mokhaiotl.getDoomOfMokhaiotl().transformDoom(SHIELDED_ID);
		mokhaiotl.setCharging(true);
		mokhaiotl.getShieldedPhaseTimer().delay(50);
		mokhaiotl.getNpc().setHeadIcon(NPC.DefaultHeadIconIndex.RangeAndMage);
	}

	/** Delve 1 only uses the magic and ranged orbs; the melee orb joins from delve 2. */
	private void standardAttack(Player target, MokhaiotlCombat mokhaiotl, int delveLevel) {
		if (delveLevel <= 1) {
			if (random.nextBoolean())
				new RangedAttack().invoke(target, mokhaiotl);
			else
				new MagicAttack().invoke(target, mokhaiotl);
			return;
		}
		core.api.Random.get(standardAttacks).invoke(target, mokhaiotl);
	}

	/** Standing next to (or under) the Doom's 5x5 body, diagonals excluded. */
	private static boolean isAdjacent(Player target, NPC npc) {
		var bounds = npc.getBounds();
		var pos = target.getPosition();
		if (pos.getZ() != npc.getPosition().getZ())
			return false;
		int x = pos.getX(), y = pos.getY();
		boolean inX = x >= bounds.swX && x <= bounds.neX;
		boolean inY = y >= bounds.swY && y <= bounds.neY;
		if (inX && inY)
			return true;
		return (inX && (y == bounds.swY - 1 || y == bounds.neY + 1))
			|| (inY && (x == bounds.swX - 1 || x == bounds.neX + 1));
	}
}

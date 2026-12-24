package mokhaiotl.npc;

import io.ruin.model.World;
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
import mokhaiotl.combat.DemonicLarvaeType;
import mokhaiotl.combat.MokhaiotlCombat;

import java.util.Objects;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-28
 */
public class DemonicLarvae extends NPC {

	/** Demonic Charge stacks: every larva that reaches the Doom adds one; kept for the whole run. */
	public static final String CHARGE_STACKS_KEY = "MOKHAIOTL_LARVAE_STACKS";

	private static final int EXPLOSION_MAX_HIT = 21;

	private Position destination;
	private final MokhaiotlCombat mokhaiotl;
	private final Player bossesTarget;
	private final DemonicLarvaeType type;
	private NPC.DefaultHeadIconIndex prayer;

	public DemonicLarvae(DemonicLarvaeType type, NPCCombat mokhaiotl, Player target) {
		super(type.getNpcId());
		this.type = type;
		this.mokhaiotl = (MokhaiotlCombat) mokhaiotl;
		this.bossesTarget = target;
		deathEndListener = (e, k, h) -> explode();
	}

	private boolean isGiant() {
		return type == DemonicLarvaeType.GIANT_MAGE || type == DemonicLarvaeType.GIANT_RANGED;
	}

	/**
	 * Explodes in a 3x3 (4x4 for giants) area for up to 21. If the blast catches the Doom it deals
	 * 5-10 to it instead and the player takes nothing.
	 */
	private void explode() {
		var size = isGiant() ? 4 : 3;
		var sw = getCentrePosition().translated(-1, -1);
		var blast = new Bounds(sw.getX(), sw.getY(), sw.getX() + size - 1, sw.getY() + size - 1, sw.getZ());
		World.sendGraphics(3418, 0, 0, getPosition());
		blast.forEachPos(tile -> World.sendGraphics(3405, 0, 0, tile));

		var boss = mokhaiotl.getNpc();
		if (!mokhaiotl.isDead() && !boss.isRemoved() && overlaps(blast, boss.getBounds())) {
			boss.hit(new Hit(HitType.DAMAGE_OTHER).randDamage(5, 10));
			return;
		}
		if (blast.inBounds(bossesTarget))
			bossesTarget.hit(new Hit(this).randDamage(EXPLOSION_MAX_HIT).ignoreDefence().ignorePrayer());
	}

	private static boolean overlaps(Bounds a, Bounds b) {
		return a.swX <= b.neX && a.neX >= b.swX && a.swY <= b.neY && a.neY >= b.swY;
	}

	@Override
	public void process() {
		super.process();
		if (Objects.nonNull(walkTo) && getPosition().isAtPosition(walkTo) && !isRemoved()) {
			walkTo = null;
			reachedBoss();
			remove();
		}
	}

	/**
	 * Heals the Doom for 10 + stacks and hits the player for 1 + stacks (both tripled for giants),
	 * then adds a Demonic Charge stack.
	 */
	private void reachedBoss() {
		if (mokhaiotl.isDead() || mokhaiotl.getNpc().isRemoved())
			return;
		int stacks = bossesTarget.get(CHARGE_STACKS_KEY, 0);
		int multiplier = isGiant() ? 3 : 1;
		mokhaiotl.getNpc().hit(new Hit(HitType.HEAL).fixedDamage((10 + stacks) * multiplier));
		bossesTarget.hit(new Hit(HitType.DAMAGE_OTHER).fixedDamage((1 + stacks) * multiplier));
		bossesTarget.set(CHARGE_STACKS_KEY, stacks + 1);
	}

	@Override
	public void setHeadIcon(NPC.DefaultHeadIconIndex icon) {
		super.setHeadIcon(icon);
		this.prayer = icon;
		// the larva's overhead really protects it from those styles
		hitListener = new HitListener().preDamage(hit -> {
			if (hit.attackStyle != null && isProtectedFrom(hit.attackStyle))
				hit.block();
		});
	}

	private boolean isProtectedFrom(AttackStyle style) {
		if (prayer == null)
			return false;
		var melee = style.isMelee();
		var ranged = style.isRanged();
		var magic = style.isMagic();
		return switch (prayer) {
			case ProtectFromMelee -> melee;
			case ProtectFromRanged -> ranged;
			case ProtectFromMagic -> magic;
			case RangeAndMage -> ranged || magic;
			case RangeAndMelee -> ranged || melee;
			case MageAndMelee -> magic || melee;
			case MageRangeMelee -> melee || ranged || magic;
			default -> false;
		};
	}

	public void setPathToBoss(Position centrePosition) {
		this.destination = centrePosition;
		stepAbs(destination.getX(), destination.getY(), StepType.WALK);
		walkTo = destination;
	}
}

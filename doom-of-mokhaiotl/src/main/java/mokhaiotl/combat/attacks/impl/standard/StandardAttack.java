package mokhaiotl.combat.attacks.impl.standard;

import io.ruin.model.World;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.skills.prayer.Prayer;
import mokhaiotl.combat.MokhaiotlCombat;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-08-15
 */
public class StandardAttack {

	private static final int BURROWED_ID = 14709;

	/**
	 * OSRS max hit of the standard orbs per delve level. The wiki infobox lists no standard max for
	 * delves 4 and 6, so those take the previous delve's value.
	 */
	public static int getMaxHit(int delveLevel, boolean burrowed) {
		if (burrowed) {
			return switch (delveLevel) {
				case 1, 2, 3, 4, 5, 6 -> 55;
				case 7 -> 56;
				case 8 -> 58;
				default -> 60;
			};
		}
		return switch (delveLevel) {
			case 1 -> 47;
			case 2, 3, 4 -> 50;
			case 5, 6 -> 53;
			case 7 -> 57;
			default -> 65;
		};
	}

	protected void attemptToAnimate(MokhaiotlCombat boss) {
		if (!boss.isBurrowed()) {
			var shieldUp = boss.getDoomOfMokhaiotl().getId() == 14708;
			boss.getDoomOfMokhaiotl().animate(shieldUp ? 12407 : 12406);
		}
	}

	protected void fireProjectile(Player target, AttackStyle style, Projectile projectile, NPC mokhaiotl) {
		var maxHit = getMaxHit(target.get("MOKHAIOTL_DELVE_LEVEL", 1), mokhaiotl.getId() == BURROWED_ID);
		fireOrb(target, style, projectile, mokhaiotl.getCentrePosition(), mokhaiotl, maxHit);
	}

	protected void fireProjectile(Player target, AttackStyle style, Projectile projectile, Position sourcePos) {
		fireOrb(target, style, projectile, sourcePos, null, getMaxHit(target.get("MOKHAIOTL_DELVE_LEVEL", 1), false));
	}

	/**
	 * Fires an orb at the target. Damage is decided on impact, so praying the right protection
	 * before the orb lands blocks it completely.
	 */
	public static void fireOrb(Player target, AttackStyle style, Projectile projectile, Position sourcePos, NPC attacker,
			int maxHit) {
		var delay = projectile.send(sourcePos, target);
		var hit = new Hit(attacker, style);
		hit.randDamage(maxHit);
		hit.ignorePrayer();
		hit.delay(World.getTicks(delay) + 1);
		hit.preDamage(ignored -> {
			var protection = getProtectionPrayerForAttackStyle(style);
			if (protection != null && target.getPrayer().isActive(protection))
				hit.block();
		});
		target.hit(hit);
	}

	private static Prayer getProtectionPrayerForAttackStyle(AttackStyle style) {
		return switch (style) {
			case CRUSH -> Prayer.PROTECT_FROM_MELEE;
			case MAGIC -> Prayer.PROTECT_FROM_MAGIC;
			case RANGED -> Prayer.PROTECT_FROM_MISSILES;
			default -> null;
		};
	}
}

package mokhaiotl.combat.attacks.impl.standard;

import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.skills.prayer.Prayer;
import mokhaiotl.combat.attacks.Attack;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-30
 */
public class MeleeLickAttack implements Attack {

	private static final int MAX_HIT = 40;

	@Override
	public void invoke(Player target, NPCCombat mokhaiotl) {
		mokhaiotl.getNpc().animate(12416);

		// Protect from Melee only halves the tongue whip (OSRS), so the engine's full block is bypassed
		var hit = new Hit(mokhaiotl.getNpc(), AttackStyle.CRUSH);
			hit.randDamage(MAX_HIT);
			hit.ignorePrayer();
			hit.preDamage(ignored -> {
				if (target.getPrayer().isActive(Prayer.PROTECT_FROM_MELEE))
					hit.damage /= 2;
			});

		target.hit(hit);
	}
}

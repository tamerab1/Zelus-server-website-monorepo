package yama.combat.attacks;

import core.api.Random;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Player;
import io.ruin.model.skills.prayer.Prayer;
import yama.combat.Yama;
import yama.combat.util.Phase;

import java.util.ArrayList;

public class MeleeAttack extends AutoAttack{
	/** OSRS: Protect from Melee lets 6 through in phases 1-2 and 22 in phase 3. */
	private static final int PRAYED_MAX_HIT = 6;
	private static final int PHASE_THREE_PRAYED_MAX_HIT = 22;

	@Override
	public void attack(NPC npc) {
		Yama yama = (Yama) npc.getCombat();
		if (!(npc.getCombat().getTarget() instanceof Player target))
			return;
		npc.face(target);
		npc.animate(12146);
		// OSRS: the swing hits everyone within three tiles of the main target
		for (Player p : new ArrayList<>(npc.getPosition().getRegion().players)) {
			if (p != target && !p.getPosition().isWithinDistance(target.getPosition(), 3))
				continue;
			int maxDamage = MAX_HIT;
			if (p.getPrayer().isActive(Prayer.PROTECT_FROM_MELEE))
				maxDamage = yama.phase == Phase.THREE ? PHASE_THREE_PRAYED_MAX_HIT : PRAYED_MAX_HIT;
			p.hit(new Hit(npc, AttackStyle.SLASH).randDamage(maxDamage).ignorePrayer());
			if (Random.get(10) == 0)
				p.poison(20);
		}
	}
}

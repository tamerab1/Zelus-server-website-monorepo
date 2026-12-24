package yama.combat.attacks;

import io.ruin.model.combat.AttackStyle;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.skills.prayer.Prayer;

public class RangeAttack extends AutoAttack{
	@Override
	public void attack(NPC npc) {
		npc.face(npc.getCombat().getTarget());
		npc.animate(12144);
		npc.graphics(3243);
		npc.getPosition().getRegion().players.forEach(p -> sendProjectileHit(npc, p, 3244, AttackStyle.RANGED, Prayer.PROTECT_FROM_MISSILES));
	}
}

package yama.combat.attacks;

import io.ruin.model.combat.AttackStyle;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.skills.prayer.Prayer;

public class MagicAttack extends AutoAttack{
	@Override
	public void attack(NPC npc) {
		npc.animate(12144);
		npc.graphics(3246);
		npc.face(npc.getCombat().getTarget());
		npc.getPosition().getRegion().players.forEach(p -> sendProjectileHit(npc, p, 3247, AttackStyle.MAGIC, Prayer.PROTECT_FROM_MAGIC));
	}
}

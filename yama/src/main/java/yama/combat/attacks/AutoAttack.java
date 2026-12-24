package yama.combat.attacks;


import core.api.Random;
import io.ruin.model.World;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Player;
import io.ruin.model.skills.prayer.Prayer;
import yama.combat.Yama;
import yama.combat.util.Phase;

public abstract class AutoAttack {

	/** OSRS max hit of every Yama auto-attack. */
	protected static final int MAX_HIT = 46;
	/** Phase 3 magic/ranged pierce protection prayers for up to 3. */
	private static final int PHASE_THREE_PRAYED_MAX_HIT = 3;

	public abstract void attack(NPC npc);

	/** Magic/ranged: protection blocks fully in phases 1-2; in phase 3 up to 3 damage still gets through. */
	protected void sendProjectileHit(NPC npc, Player p, int impactGfx, AttackStyle style, Prayer protection) {
		Yama yama = (Yama) npc.getCombat();
		World.startEvent(e -> {
			p.graphics(-1);
			p.graphics(impactGfx);
			e.delay(3);
			if (npc.isRemoved() || npc.getHp() < 1)
				return;
			if (!p.getPrayer().isActive(protection)) {
				p.hit(new Hit(npc, style).randDamage(MAX_HIT).ignorePrayer());
				if (Random.get(10) == 0)
					p.poison(20);
			} else if (yama.phase == Phase.THREE) {
				p.hit(new Hit(npc, style).randDamage(PHASE_THREE_PRAYED_MAX_HIT).ignorePrayer());
			} else {
				p.hit(new Hit(npc, style).block());
			}
		});
	}
}

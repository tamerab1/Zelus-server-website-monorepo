package yama.combat;

import io.ruin.model.combat.Hit;
import io.ruin.model.combat.HitType;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.utility.Random;
import lombok.Setter;
import yama.combat.util.Direction;

import java.util.ArrayList;

public class VoidFlare extends NPCCombat {

	/** OSRS: the fuse burns for about 15 seconds. */
	private static final int FUSE_TICKS = 25;

	private int timeAlive = 0;
	NPC yama;
	Yama yamaCombat;

	/** Phase 3 arena slot this flare holds, or null for the phase 1-2 hazard flares. */
	@Setter private Direction slot;

	/** Explosion damage at full charge: 42-44 normally, 23-25 for the half-health phase 3 flares. */
	private int minExplosion = 42, maxExplosion = 44;

	/** HP the flare spawned with; the explosion scales with how much of it is left. */
	private int spawnHp = -1;

	@Override
	public void init() {
		for(NPC npc : getNpc().localNpcs()) {
			if(npc.getName().equalsIgnoreCase("Yama")) {
				setYama(npc);
			}
		}
		npc.hitListener = new HitListener().preDamage(this::preDamage);
		npc.deathEndListener = (entity, killer, killHit) -> releaseSlot();
	}

	public void setYama(NPC yama) {
		this.yama = yama;
		this.yamaCombat = (Yama) yama.getCombat();
	}

	public void setExplosionDamage(int min, int max) {
		this.minExplosion = min;
		this.maxExplosion = max;
	}

	private void preDamage(Hit hit) {
		// OSRS: magic always deals its max hit to a void flare
		if(hit.attackStyle != null && hit.attackStyle.isMagic()) {
			hit.damage = hit.maxDamage;
		}
	}

	@Override
	public void follow() {

	}

	@Override
	public boolean attack() {
		return false;
	}

	private void releaseSlot() {
		if (slot != null && yamaCombat != null) {
			yamaCombat.getOccupiedVoidflarePositions().remove(slot);
			slot = null;
		}
	}

	private void despawn() {
		releaseSlot();
		npc.remove();
	}

	@Override
	public void process() {
		if(npc.isRemoved())
			return;
		if(yama == null || yama.isRemoved() || yama.getHp() < 1 || yamaCombat.inIntermission) {
			despawn();
			return;
		}
		if (spawnHp < 0)
			spawnHp = npc.getHp();
		npc.hitsUpdate.add(31, timeAlive++, FUSE_TICKS);
		if(timeAlive >= FUSE_TICKS && npc.getHp() > 0) {
			int hp = npc.getHp();
			yama.hit(new Hit(HitType.HEAL).fixedDamage(hp));
			int damage = (int) Math.round(Random.get(minExplosion, maxExplosion) * Math.min(1.0, (double) hp / Math.max(1, spawnHp)));
			for(Player player : new ArrayList<>(npc.getPosition().getRegion().players)) {
				if(npc.getId() == 17028 && yamaCombat.getShadowImmunityTicks() < 1) {
					player.hit(new Hit().fixedDamage(damage));
				}
				else if(npc.getId() == 14179 && yamaCombat.getFireImmunityTicks() < 1) {
					player.hit(new Hit().fixedDamage(damage));
				}
			}
			despawn();
		}
	}
}

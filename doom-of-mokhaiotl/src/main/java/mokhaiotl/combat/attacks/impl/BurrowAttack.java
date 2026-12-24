package mokhaiotl.combat.attacks.impl;

import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.LockType;
import mokhaiotl.combat.MokhaiotlCombat;
import mokhaiotl.combat.attacks.Attack;

import static core.task.api.API.queue;
import static core.task.api.API.sleep;

/**
 * Car phase (delve 5+): the Doom burrows, then zooms at the player twice (delve 5) or three times,
 * each zoom followed by a Car Slam (delve 6+).
 *
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-08-17
 */
public class BurrowAttack implements Attack {

	private static final int BURROWED_ID = 14709;

	@Override
	public void invoke(Player target, NPCCombat mokhaiotl) {
		var combat = (MokhaiotlCombat) mokhaiotl;
		var boss = combat.getDoomOfMokhaiotl();
		// set straight away so the next attack tick can't start a second car phase
		combat.setBurrowed(true);
		queue(() -> {
			// grace period: the Doom can't be damaged while it digs in
			boss.lock(LockType.FULL_NULLIFY_DAMAGE);
			boss.animate(12420);
			sleep(3);
			if (isOver(mokhaiotl)) {
				boss.unlock();
				return;
			}
			boss.transformDoom(BURROWED_ID);
			boss.unlock();
			var zooms = boss.getDelveLevel() >= 6 ? 3 : 2;
			for (int i = 0; i < zooms && !isOver(mokhaiotl); i++)
				boss.burrowDigToTarget(target, combat).await();
			if (!isOver(mokhaiotl))
				combat.resetBurrowed();
		});
	}
}

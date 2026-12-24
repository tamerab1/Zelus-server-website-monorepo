package mokhaiotl.combat.attacks.impl;

import core.api.Random;
import io.ruin.model.World;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Position;
import mokhaiotl.combat.DemonicLarvaeType;
import mokhaiotl.combat.attacks.Attack;
import mokhaiotl.npc.DemonicLarvae;

import java.util.List;
import java.util.Objects;

/**
 * Larvae per delve (OSRS): delve 1 plain, delves 2-3 one random protection prayer, delve 4 one
 * coloured (two-prayer) larva, delves 5-7 two coloured larvae at a time and delve 8+ a giant
 * ranged/magic larva. Melee larvae only appear in the shield phase, which this fight does not use.
 *
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-08-02
 */
public class DemonicLarvaeAttack implements Attack {

	private static final List<NPC.DefaultHeadIconIndex> SINGLE_PRAYERS = List.of(
		NPC.DefaultHeadIconIndex.ProtectFromMelee,
		NPC.DefaultHeadIconIndex.ProtectFromRanged,
		NPC.DefaultHeadIconIndex.ProtectFromMagic
	);

	private static final List<DemonicLarvaeType> COLOURED = List.of(
		DemonicLarvaeType.MAGIC,
		DemonicLarvaeType.RANGED
	);

	private static final List<DemonicLarvaeType> GIANTS = List.of(
		DemonicLarvaeType.GIANT_MAGE,
		DemonicLarvaeType.GIANT_RANGED
	);

	@Override
	public void invoke(Player target, NPCCombat mokhaiotl) {
		var delve = target.get("MOKHAIOTL_DELVE_LEVEL", 1);
		switch (delve) {
			case 1 -> spawnLarvae(DemonicLarvaeType.NEUTRAL, null, target, mokhaiotl);
			case 2, 3 -> spawnLarvae(DemonicLarvaeType.NEUTRAL, Random.get(SINGLE_PRAYERS), target, mokhaiotl);
			case 4 -> spawnLarvae(Random.get(COLOURED), null, target, mokhaiotl);
			case 5, 6, 7 -> World.startEvent(event -> {
				spawnLarvae(Random.get(COLOURED), null, target, mokhaiotl);
				event.delay(1);
				if (!isOver(mokhaiotl))
					spawnLarvae(Random.get(COLOURED), null, target, mokhaiotl);
			});
			default -> spawnLarvae(Random.get(GIANTS), null, target, mokhaiotl);
		}
	}

	private void spawnLarvae(DemonicLarvaeType type, NPC.DefaultHeadIconIndex prayer, Player target, NPCCombat mokhaiotl) {
		var location = Random.get(getArenaPositions(mokhaiotl));
		World.sendGraphics(3417, 0, 0, location);
		var larvae = new DemonicLarvae(type, mokhaiotl, target);
		larvae.spawn(location);
		var headIcon = prayer != null ? prayer : type.getOverheadPrayer();
		if (Objects.nonNull(headIcon))
			larvae.setHeadIcon(headIcon);
		if (Objects.nonNull(target.currentDynamicMap))
			target.currentDynamicMap.addNpc(larvae);
		larvae.setPathToBoss(mokhaiotl.getNpc().getCentrePosition());
	}
}

package mokhaiotl.area;

import core.api.Random;
import core.task.Continuation;
import io.ruin.model.activities.bosses.instancetoken.MapHandler;
import io.ruin.model.combat.Hit;
import io.ruin.model.combat.HitType;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Bounds;
import mokhaiotl.combat.MokhaiotlCombat;
import mokhaiotl.npc.DemonicLarvae;
import mokhaiotl.npc.DoomOfMokhaiotl;

import java.util.ArrayList;

import static core.combat.api.ReasonUtils.pos;
import static core.task.api.API.queue;
import static core.task.api.API.sleep;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-28
 */
public abstract class MokhaiotlArena extends MapHandler implements Continuation.Void {

	public static final String DELVE_LEVEL_KEY = "MOKHAIOTL_DELVE_LEVEL";
	private static final int ACID_MAX_HIT = 7;

	protected DoomOfMokhaiotl dom;
	private boolean acidTaskStarted = false;

	private MokhaiotlCombat getCombat() {
		return (MokhaiotlCombat) dom.getCombat();
	}

	public Bounds getArenaBounds() {
		var region = map.swRegion;
		return new Bounds(
			region.baseX + 22,
			region.baseY + 28,
			region.baseX + 40,
			region.baseY + 46,
			0
		);
	}

	@Override
	public void init() {
		npcs.add(dom.spawn(pos(map, 29, 35)));
	}

	@Override
	public void movePlayerToInstance(Player player) {
		var delveLevel = player.get(DELVE_LEVEL_KEY, 1);
		dom.setDelveLevel(delveLevel);
		getCombat().init();
		getCombat().setTargetedPlayer(player);
		player.remove(MokhaiotlCombat.CAN_DESCEND_KEY);
		player.getMovement().teleport(pos(map, 31, (delveLevel > 0 ? 28 : 24)));
		player.currentDynamicMap = map;
		player.taggedVolatileEarth = null;
		player.getHealthHud().open(true, dom.getId(), dom.getMaxHp());
		// OSRS: dying here sends you back to the lobby and forfeits the run's loot
		player.deathEndListener = (ign1, ign2, ign3) -> {
			player.getMovement().teleport(1311, 9553, 0);
			player.mokhaiotlRewardItems.clear();
			endRun(player);
		};
		players.add(player);
		map.assignListener(player).onExit(this::onArenaExit);
		if (!acidTaskStarted) {
			acidTaskStarted = true;
			queue(this);
		}
	}

	/**
	 * Leaving this delve. Descending moves the player into the next delve's instance before this
	 * listener fires, so the run (and the new instance's map) must survive that case.
	 */
	private void onArenaExit(Player player, boolean logout) {
		var nextMap = player.currentDynamicMap;
		var descended = !logout && nextMap != null && nextMap != map;
		defaultMapExit(player, logout);
		if (descended)
			player.currentDynamicMap = nextMap;
		else
			endRun(player);
	}

	/** The run is over (claimed, died, teleported or logged out): the delve level resets to 1. */
	private static void endRun(Player player) {
		player.deathEndListener = null;
		player.remove(DELVE_LEVEL_KEY);
		player.remove(MokhaiotlCombat.CAN_DESCEND_KEY);
		player.remove(DemonicLarvae.CHARGE_STACKS_KEY);
		player.taggedVolatileEarth = null;
		if (player.getHealthHud().isOpened())
			player.getHealthHud().close();
	}

	/** Acid blood: up to 7 venom damage every tick spent standing in it. */
	@Override
	public void call() {
		while (!players.isEmpty()) {
			for (var player : new ArrayList<>(players)) {
				if (dom.getCombat().isDead() && player.getHealthHud().isOpened())
					player.getHealthHud().close();

				var tile = player.getPosition().getTile();
				if (tile == null || tile.gameObjects == null || tile.gameObjects.isEmpty())
					continue;
				for (var object : tile.gameObjects) {
					if (object.getId() == 57283 || object.getId() == 57284) {
						player.hit(new Hit(HitType.VENOM).randDamage(1, ACID_MAX_HIT));
						player.envenom(Random.get(6, ACID_MAX_HIT));
						break;
					}
				}
			}
			sleep(1);
		}
	}
}

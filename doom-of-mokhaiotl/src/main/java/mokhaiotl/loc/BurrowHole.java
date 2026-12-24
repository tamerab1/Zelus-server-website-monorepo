package mokhaiotl.loc;

import io.ruin.cache.Color;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.object.GameObject;
import io.ruin.model.map.object.actions.ObjectAction;
import lombok.extern.slf4j.Slf4j;
import mokhaiotl.area.MokhaiotlArena;
import mokhaiotl.area.impl.MokhaiotlDungeonThree;
import mokhaiotl.area.impl.MokhaiotlDungeonTwo;
import mokhaiotl.combat.MokhaiotlCombat;
import mokhaiotl.inter.Investigation;

import java.util.Objects;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-28
*/
@Slf4j
public class BurrowHole {

	private final static int BURROW_HOLE_ID = 57285;

	public static void registerBurrowHole() {
		ObjectAction.register(BURROW_HOLE_ID, "investigate", (player, ignored) -> {
			if (canDescend(player))
				Investigation.openInterfaceForPlayer(player);
		});

		ObjectAction.register(BURROW_HOLE_ID, "descend", BurrowHole::jumpIntoBurrowHole);
	}

	/** Only after killing the Doom of your current delve, inside your own instance. */
	public static boolean canDescend(Player player) {
		return Boolean.TRUE.equals(player.get(MokhaiotlCombat.CAN_DESCEND_KEY))
			&& Objects.nonNull(player.currentDynamicMap);
	}

	private static MokhaiotlArena getArena(Player player) {
		var delveLevel = player.get(MokhaiotlArena.DELVE_LEVEL_KEY, 1);
		return delveLevel >= 6 ?
			new MokhaiotlDungeonThree(player) :
			new MokhaiotlDungeonTwo(player);
	}

	public static void jumpIntoBurrowHole(Player player, GameObject burrow) {
		if (!canDescend(player) || player.isLocked())
			return;
		// consumed straight away so a double click can't descend twice
		player.remove(MokhaiotlCombat.CAN_DESCEND_KEY);
		var previousDelve = player.get(MokhaiotlArena.DELVE_LEVEL_KEY, 1);
		player.set(MokhaiotlArena.DELVE_LEVEL_KEY, previousDelve + 1);

		player.lock();
		player.animate(6132);
		player.getPacketSender().fadeOut();
		player.privateSound(2462, 1, 25);
		if (Objects.nonNull(burrow))
			player.getRouteFinder().routeAbsolute(burrow.getCenterPosition());
		player.startEvent(event -> {
			event.delay(2);
			MokhaiotlArena instance;
			try {
				instance = getArena(player);
			}
			catch (IllegalStateException e) {
				log.error("Unable to build the next Mokhaiotl delve for {}", player.getName(), e);
				player.set(MokhaiotlArena.DELVE_LEVEL_KEY, previousDelve);
				player.set(MokhaiotlCombat.CAN_DESCEND_KEY, true);
				player.getPacketSender().fadeIn();
				player.sendMessage("The burrow caves in before you can descend. Please try again.");
				player.unlock();
				return;
			}
			instance.movePlayerToInstance(player);
			player.getPacketSender().fadeIn();
			event.delay(1);
			int delveLevel = player.get(MokhaiotlArena.DELVE_LEVEL_KEY, 1);
			player.sendMessage(Color.RED, "Delve level: %s"
				.formatted(delveLevel > 8 ?
					"8+ (%d)".formatted(delveLevel) :
					String.valueOf(delveLevel)
				)
			);
			player.startDelveTimer();
			player.unlock();
		});
	}
}

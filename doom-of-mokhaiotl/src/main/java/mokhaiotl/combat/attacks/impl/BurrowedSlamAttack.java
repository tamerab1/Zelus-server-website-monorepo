package mokhaiotl.combat.attacks.impl;

import io.ruin.model.World;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Direction;
import io.ruin.model.map.Position;
import io.ruin.model.map.Tile;
import io.ruin.model.map.object.GameObject;
import mokhaiotl.combat.attacks.Attack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Car Slam (delve 6+): hits every tile within 15 of the Doom's centre and destroys every rock in that
 * range, except the tiles (and rocks) sheltered behind another rock.
 *
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-30
 */
public class BurrowedSlamAttack implements Attack {

	private static final int SLAM_RANGE = 15;
	private static final int SHADOW_LENGTH = 4;
	private static final int SOLID_ROCK_ID = 57286;
	private static final int MAX_HIT = 50;

	@Override
	public void invoke(Player target, NPCCombat mokhaiotl) {
		if (isOver(mokhaiotl))
			return;
		mokhaiotl.getNpc().animate(12419);
		slamArena(mokhaiotl.getNpc().getCentrePosition());
	}

	private void slamArena(Position centre) {
		var rocks = new HashMap<Position, GameObject>();
		for (int x = centre.getX() - SLAM_RANGE; x <= centre.getX() + SLAM_RANGE; x++) {
			for (int y = centre.getY() - SLAM_RANGE; y <= centre.getY() + SLAM_RANGE; y++) {
				var pos = new Position(x, y, centre.getZ());
				var tile = Tile.get(pos);
				if (tile == null || tile.gameObjects == null)
					continue;
				for (var object : tile.gameObjects) {
					if (object.getId() == SOLID_ROCK_ID) {
						rocks.put(pos, object);
						break;
					}
				}
			}
		}

		Set<Position> sheltered = new HashSet<>();
		rocks.keySet().forEach(rock -> sheltered.addAll(getShadow(centre, rock)));

		// rocks not sheltered by another rock are destroyed
		for (Map.Entry<Position, GameObject> rock : new ArrayList<>(rocks.entrySet())) {
			if (!sheltered.contains(rock.getKey()))
				rock.getValue().remove();
		}

		var dangerTiles = new HashSet<Position>();
		for (int x = centre.getX() - SLAM_RANGE; x <= centre.getX() + SLAM_RANGE; x++) {
			for (int y = centre.getY() - SLAM_RANGE; y <= centre.getY() + SLAM_RANGE; y++) {
				var pos = new Position(x, y, centre.getZ());
				if (!sheltered.contains(pos) && !rocks.containsKey(pos))
					dangerTiles.add(pos);
			}
		}

		dangerTiles.forEach(pos -> World.sendGraphics(3405, 0, 0, pos));
		centre.getRegion().players.forEach(player -> {
			if (dangerTiles.contains(player.getPosition()))
				player.hit(new Hit().randDamage(MAX_HIT).ignoreDefence().ignorePrayer());
		});
	}

	/** The tiles behind a rock, seen from the Doom's centre. */
	private Set<Position> getShadow(Position centre, Position rock) {
		var shadow = new HashSet<Position>();
		int deltaX = rock.getX() - centre.getX();
		int deltaY = rock.getY() - centre.getY();
		if (deltaX == 0 && deltaY == 0)
			return shadow;
		var direction = Direction.getDirection(deltaX, deltaY);
		for (int step = 1; step <= SHADOW_LENGTH; step++)
			shadow.add(new Position(rock.getX() + direction.deltaX * step, rock.getY() + direction.deltaY * step, rock.getZ()));
		return shadow;
	}
}

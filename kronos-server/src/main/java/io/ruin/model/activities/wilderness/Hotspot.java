package io.ruin.model.activities.wilderness;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.questtab.QuestTabEntry;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.MapListener;

public class Hotspot {

	private static final Hotspot[] HOTSPOTS = {
		new Hotspot("Mage Bank", new Bounds(3070, 3905, 3132, 3974, -1), 3090, 3956), // outside the Mage Arena lever
		/*new Hotspot("Deserted Keep", new Bounds(3144, 3911, 3177, 3968, -1)),
		new Hotspot("East Dragons", new Bounds(3316, 3625, 3415, 3735, -1)),
		new Hotspot("Level 44 Obelisk", new Bounds(2966, 3834, 3024, 3888, -1)),
		new Hotspot("Level 50 Obelisk", new Bounds(3282, 3904, 3329, 3952, -1)),*/
		// 2026-11-29: two low/mid-level spots back in the rotation so it isn't all deep wild
		new Hotspot("West Dragons", new Bounds(2949, 3567, 3015, 3653, -1), 2980, 3631), // ServerTeleports.WEST_DRAGONS
		new Hotspot("Graveyard", new Bounds(3132, 3644, 3195, 3696, -1), 3163, 3670),
		new Hotspot("Demonic Ruins", new Bounds(3261, 3856, 3346, 3903, -1), 3288, 3886),
		//new Hotspot("Edgeville", new Bounds(2993, 3523, 3124, 3597, -1)),
		new Hotspot("Level 44 Obelisk", new Bounds(2966, 3834, 3024, 3888, -1), 2980, 3866), // inside the obelisk's pillars
		new Hotspot("Wilderness Chins", new Bounds(3065, 3740, 3158, 3833, -1), 3143, 3774), // ServerTeleports.BLACK_CHINCHOMPA
		new Hotspot("Revenant Caves", new Bounds(3136, 10048, 3263, 10239, -1), 3255, 10197) // ServerTeleports.REVENANTS
	};

	public static Hotspot ACTIVE = Random.get(HOTSPOTS);

	/**
	 * Separator
	 */

	public final String name;

	public final Bounds bounds;

	/**
	 * Where the hotspot teleport lands (2026-11-30). It used to pick a random tile anywhere in {@link #bounds}, and the
	 * Revenant Caves rectangle is mostly rock and void between the tunnels: a player landed in the void at level 36 and
	 * couldn't walk or teleport out.
	 */
	public final int arrivalX, arrivalY;

	public Hotspot(String name, Bounds bounds, int arrivalX, int arrivalY) {
		this.name = name;
		this.bounds = bounds;
		this.arrivalX = arrivalX;
		this.arrivalY = arrivalY;
		MapListener.registerBounds(bounds)
			.onEnter(player -> {
				if (bounds == ACTIVE.bounds)
					player.sendMessage("<img=123>" + Color.ORANGE_RED.wrap("You have entered the wilderness hotspot: player kills here pay double PK points!"));
			})
			.onExit((player, logout) -> {
				if (!logout && bounds == ACTIVE.bounds)
					player.sendMessage("<img=123>" + Color.ORANGE_RED.wrap("You have left the wilderness hotspot!"));
			});
	}

	/** A walkable tile within 3 of the arrival spot (spread players out a little), else the arrival spot itself. */
	public io.ruin.model.map.Position teleportSpot() {
		java.util.List<io.ruin.model.map.Position> open = new java.util.ArrayList<>();
		for (int dx = -3; dx <= 3; dx++)
			for (int dy = -3; dy <= 3; dy++) {
				io.ruin.model.map.Tile t = io.ruin.model.map.Tile.get(arrivalX + dx, arrivalY + dy, 0, false);
				if (t != null && t.isTileFreeCheckDecor())
					open.add(new io.ruin.model.map.Position(arrivalX + dx, arrivalY + dy, 0));
			}
		return open.isEmpty() ? new io.ruin.model.map.Position(arrivalX, arrivalY, 0) : Random.get(open);
	}

	/*
	 * Event
	 */
	/** Minutes each hotspot lasts. */
	public static final int ROTATE_MINUTES = 30;

	/** Epoch ms when the current hotspot moves (for the quest tab / ::hotspot). */
	public static volatile long nextMoveAt = System.currentTimeMillis() + ROTATE_MINUTES * 60_000L;

	/*
	 * Event: 2026-11-29 (PK Phase 1) the rotation was commented out, so one random hotspot stayed for the whole uptime.
	 * It moves every 30 minutes now, with a broadcast, and kills inside it pay double PKP (PkRewards).
	 */
	public static void register() {
		World.startEvent(e -> {
			while (true) {
				e.delay(ROTATE_MINUTES * 100); // 100 ticks = 1 minute
				Hotspot next;
				do {
					next = Random.get(HOTSPOTS);
				} while (next == ACTIVE && HOTSPOTS.length > 1);
				ACTIVE = next;
				nextMoveAt = System.currentTimeMillis() + ROTATE_MINUTES * 60_000L;
				broadcastEvent(next.name + " is the new Wilderness hotspot! Player kills there pay double PK points for the next "
					+ ROTATE_MINUTES + " minutes.");
			}
		});
	}

	private static void broadcastEvent(String eventMessage) {
		for (Player p : World.players()) {
			if (p.broadcastHotspot)
				p.getPacketSender().sendBroadcast(eventMessage);
		}
	}

	/**
	 * Entry
	 */
	public static final class Entry extends QuestTabEntry {

		public static final Entry INSTANCE = new Entry();

		@Override
		public void send(Player player) {
			send(player, "Hotspot", "Edgeville (::pvprewards)", Color.RED);
		}

		@Override
		public void select(Player player) {
			EdgevillePvpRewards.open(player);
		}

	}

}

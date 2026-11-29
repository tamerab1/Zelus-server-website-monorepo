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
		new Hotspot("Mage Bank", new Bounds(3070, 3905, 3132, 3974, -1)),
		/*new Hotspot("Deserted Keep", new Bounds(3144, 3911, 3177, 3968, -1)),
		new Hotspot("East Dragons", new Bounds(3316, 3625, 3415, 3735, -1)),
		new Hotspot("Level 44 Obelisk", new Bounds(2966, 3834, 3024, 3888, -1)),
		new Hotspot("Level 50 Obelisk", new Bounds(3282, 3904, 3329, 3952, -1)),*/
		// 2026-11-29: two low/mid-level spots back in the rotation so it isn't all deep wild
		new Hotspot("West Dragons", new Bounds(2949, 3567, 3015, 3653, -1)),
		new Hotspot("Graveyard", new Bounds(3132, 3644, 3195, 3696, -1)),
		new Hotspot("Demonic Ruins", new Bounds(3261, 3856, 3346, 3903, -1)),
		//new Hotspot("Edgeville", new Bounds(2993, 3523, 3124, 3597, -1)),
		new Hotspot("Level 44 Obelisk", new Bounds(2966, 3834, 3024, 3888, -1)),
		new Hotspot("Wilderness Chins", new Bounds(3065, 3740, 3158, 3833, -1)),
		new Hotspot("Revenant Caves", new Bounds(3136, 10048, 3263, 10239, -1))
	};

	public static Hotspot ACTIVE = Random.get(HOTSPOTS);

	/**
	 * Separator
	 */

	public final String name;

	public final Bounds bounds;

	public Hotspot(String name, Bounds bounds) {
		this.name = name;
		this.bounds = bounds;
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

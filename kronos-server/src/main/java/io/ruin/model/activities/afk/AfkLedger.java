package io.ruin.model.activities.afk;

import com.google.gson.reflect.TypeToken;
import io.ruin.api.utils.JsonUtils;
import io.ruin.api.utils.ServerWrapper;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.InterfaceHandler;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.actions.SimpleAction;
import io.ruin.network.PacketSender;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.*;

/**
 * The AFK Leaderboard (board 63341 by the plaza's west bank, window 1196 BuildKarnHub.afkLedger; user 2026-11-21): the top
 * 5 players by lifetime Karn AFK tokens and by AFK hours, the players AFK in the sanctuary right now and the Core clock.
 * Totals live on the player ({@code afkTokensEarned}, {@code afkTicksTotal}); this keeps a name -> totals copy for
 * offline players in data/afk_leaderboard.json, refreshed from online players every {@link #REFRESH_TICKS} and at logout,
 * written when it changed (at most once every refresh). Game thread only.
 */
@Slf4j
public final class AfkLedger {

	private AfkLedger() {
	}

	static final int GROUP = 1196, CLOSE = 5, FIRST_TOKENS = 9, FIRST_HOURS = 24, ROW_STRIDE = 3, FOOTER_LEFT = 39, FOOTER_RIGHT = 40;
	static final int REFRESH_TICKS = 500;

	static final class Entry {
		String name;
		long tokens;
		long ticks;
	}

	private static final Map<String, Entry> ENTRIES = new HashMap<>();
	private static boolean dirty;

	private static File file() {
		return new File(ServerWrapper.dataFolder, "afk_leaderboard.json");
	}

	static void register() {
		InterfaceHandler.register(GROUP, h -> h.actions[CLOSE] = (SimpleAction) Player::closeInterfaces);
		File f = file();
		if (!f.exists())
			return;
		try (FileReader r = new FileReader(f)) {
			List<Entry> list = JsonUtils.GSON.fromJson(r, new TypeToken<List<Entry>>() {}.getType());
			if (list != null)
				for (Entry e : list)
					if (e != null && e.name != null)
						ENTRIES.put(e.name.toLowerCase(), e);
		} catch (Exception e) {
			log.error("Unable to load afk_leaderboard.json", e);
		}
	}

	static void record(Player p) {
		if (p.afkTokensEarned <= 0 && p.afkTicksTotal <= 0)
			return;
		Entry e = ENTRIES.computeIfAbsent(p.getName().toLowerCase(), k -> new Entry());
		if (Objects.equals(e.name, p.getName()) && e.tokens == p.afkTokensEarned && e.ticks == p.afkTicksTotal)
			return;
		e.name = p.getName();
		e.tokens = p.afkTokensEarned;
		e.ticks = p.afkTicksTotal;
		dirty = true;
	}

	/** AfkZone's event, every REFRESH_TICKS: online sanctuary players into the board, then save if anything changed */
	static void refresh() {
		for (Player p : AfkZone.ACTIVE.values())
			record(p);
		save();
	}

	static void save() {
		if (!dirty)
			return;
		dirty = false;
		try (FileWriter w = new FileWriter(file())) {
			JsonUtils.GSON.toJson(new ArrayList<>(ENTRIES.values()), w);
		} catch (Exception e) {
			log.error("Unable to save afk_leaderboard.json", e);
		}
	}

	static void open(Player p) {
		record(p);
		p.openInterface(ToplevelComponent.MAINMODAL, GROUP);
		PacketSender ps = p.getPacketSender();
		List<Entry> byTokens = top(Comparator.comparingLong((Entry e) -> e.tokens).reversed());
		List<Entry> byHours = top(Comparator.comparingLong((Entry e) -> e.ticks).reversed());
		for (int r = 0; r < 5; r++) {
			Entry t = r < byTokens.size() && byTokens.get(r).tokens > 0 ? byTokens.get(r) : null;
			ps.sendString(GROUP, FIRST_TOKENS + r * ROW_STRIDE + 1, t == null ? (r == 0 ? "No one yet" : "") : t.name);
			ps.sendString(GROUP, FIRST_TOKENS + r * ROW_STRIDE + 2, t == null ? "" : String.format("%,d tokens", t.tokens));
			Entry h = r < byHours.size() && byHours.get(r).ticks > 0 ? byHours.get(r) : null;
			ps.sendString(GROUP, FIRST_HOURS + r * ROW_STRIDE + 1, h == null ? (r == 0 ? "No one yet" : "") : h.name);
			ps.sendString(GROUP, FIRST_HOURS + r * ROW_STRIDE + 2, h == null ? "" : AfkTime.duration(h.ticks) + " AFK");
		}
		ps.sendString(GROUP, FOOTER_LEFT, AfkZone.activeCount() + " player" + (AfkZone.activeCount() == 1 ? "" : "s")
			+ " AFK now - you: " + String.format("%,d", p.afkTokensEarned) + " tokens");
		ps.sendString(GROUP, FOOTER_RIGHT, AfkSurge.status());
	}

	private static List<Entry> top(Comparator<Entry> order) {
		List<Entry> all = new ArrayList<>(ENTRIES.values());
		all.sort(order);
		return all.subList(0, Math.min(5, all.size()));
	}
}

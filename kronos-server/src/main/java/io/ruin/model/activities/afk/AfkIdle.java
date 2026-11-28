package io.ruin.model.activities.afk;

import io.ruin.model.entity.player.Player;
import net.rsprot.protocol.message.IncomingGameMessage;
import net.rsprot.protocol.message.codec.incoming.MessageConsumer;

/**
 * The AFK Sanctuary's idle clock (user 2026-11-21: "extend idle disconnect timer to 25 minutes while actively skilling
 * in the zone, resetting cleanly on any interaction"). RSProtHandlers wraps every real player input (walking, clicks on
 * interfaces / objects / npcs / items / players, dialogue answers, chat, commands) with {@link #touch}, which stamps
 * {@code afkLastInputMs}. Mouse-movement, window and keep-alive packets don't count.
 * <p>
 * Note: the server has never acted on the client's 5-minute Idle packet (rsprot's Idle message has no listener), so
 * outside the sanctuary nobody is idle-kicked; inside it, an AFK session without input for {@link #LIMIT_MS} ends and
 * the player is logged out ({@link AfkZone#tick}).
 */
public final class AfkIdle {

	private AfkIdle() {
	}

	public static final long LIMIT_MS = 25L * 60 * 1000;

	public static <T extends IncomingGameMessage> MessageConsumer<Player, T> touch(MessageConsumer<Player, T> handler) {
		return (player, message) -> {
			player.afkLastInputMs = System.currentTimeMillis();
			handler.consume(player, message);
		};
	}

	static boolean idle(Player p) {
		long last = p.afkLastInputMs;
		return last > 0 && System.currentTimeMillis() - last > LIMIT_MS;
	}
}

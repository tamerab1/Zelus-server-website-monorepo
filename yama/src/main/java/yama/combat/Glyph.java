package yama.combat;

import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.Position;
import io.ruin.model.map.object.GameObject;
import lombok.Getter;

public class Glyph {
	@Getter
	private final GameObject gameObject;
	private final NPC yama;
	private Position middleGround;

	/** OSRS: a glyph protects against its element for 10 ticks. */
	private static final int IMMUNITY_TICKS = 10;

	Glyph(GameObject gameObject, NPC yama) {
		this.gameObject = gameObject;
		this.yama = yama;
		this.middleGround = new Position(gameObject.getX() + 1, gameObject.getY() + 1, gameObject.getZ());
	}

	private void glyphEvent(Player target) {
			int yamaDistanceToGlyph = distanceToYama();
			Yama yc = (Yama) yama.getCombat();
			if(gameObject.getId() == 56335) {
				target.getPrayer().drain(getDamage(yamaDistanceToGlyph));
				target.graphics(3281);
				target.sendMessage("<col=6800bf>You absorb a Glyph of Shadow.");
				yc.setShadowImmunityTicks(IMMUNITY_TICKS);
				World.startEvent(e -> {
					e.delay(IMMUNITY_TICKS);
					yama.getPosition().getRegion().players.forEach(p -> p.sendMessage(Color.RED.wrap("The Glyph of Shadow fades away.")));
				});
			} else if(gameObject.getId() == 56336) {
				target.hit(new Hit().fixedDamage(getDamage(yamaDistanceToGlyph)));
				target.graphics(3280);
				target.sendMessage("<col=b25000>You absorb a Glyph of Fire.");
				yc.setFireImmunityTicks(IMMUNITY_TICKS);
				World.startEvent(e -> {
					e.delay(IMMUNITY_TICKS);
					yama.getPosition().getRegion().players.forEach(p -> p.sendMessage(Color.RED.wrap("The Glyph of Fire fades away.")));
				});
			}
			getGameObject().setId(56337);
	}




	/** Tiles between the glyph's centre and the nearest edge of Yama's 5x5 body. */
	private int distanceToYama() {
		int size = yama.getSize();
		int x = middleGround.getX(), y = middleGround.getY();
		int minX = yama.getAbsX(), minY = yama.getAbsY();
		int dx = Math.max(0, Math.max(minX - x, x - (minX + size - 1)));
		int dy = Math.max(0, Math.max(minY - y, y - (minY + size - 1)));
		return Math.max(dx, dy);
	}

	/** OSRS: 12 damage/prayer adjacent or 1 tile away, 9 at 2, 6 at 3, 2 at 4+. */
	private int getDamage(int yamaDistanceToGlyph) {
		if(yamaDistanceToGlyph <= 1) {
			return 12;
		} else if(yamaDistanceToGlyph == 2) {
			return 9;
		} else if(yamaDistanceToGlyph == 3) {
			return 6;
		} else {
			return 2;
		}
	}

	protected void process() {
		if(gameObject.getId() == 56335 || gameObject.getId() == 56336) {
			yama.getPosition().getRegion().players.forEach(p -> {
				if(p.getPosition().distance(middleGround) < 1) {
					glyphEvent(p);
				}
			});
		}
	}

}

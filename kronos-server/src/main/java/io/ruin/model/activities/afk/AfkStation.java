package io.ruin.model.activities.afk;

import io.ruin.model.stat.StatType;

/**
 * The fourteen AFK Sanctuary stations (cache stage 64, objects 63320-63333; user 2026-11-21: level 50, no supplies, never
 * deplete; strictly these skills, no Sailing / Slayer) plus the Surge's Fallen Astral Core (63334, spawned by
 * {@link AfkSurge}).
 * <p>
 * They are static map locs on the Sanctuary island (cache stage 67 PatchAfkPark, region 4937, 2026-11-28), each in the
 * middle of its own stone pad on a garden row; x / y = the object's south-west tile (the server only uses them to turn the
 * player). West wing (gathering): Mining / Thieving, Hunter / Fishing, Woodcutting / Farming; east wing (artisan): Cooking /
 * Smithing, Herblore / Firemaking, Fletching / Crafting; north row: Agility, Runecrafting. Keep these in step with
 * PatchAfkPark.design().
 */
public enum AfkStation {

	WOODCUTTING(63320, "Crimson Elder Tree", StatType.Woodcutting, 867, 1228, 4714, "You chop at the Crimson Elder Tree."),
	MINING(63321, "Molten Astral Vein", StatType.Mining, 624, 1229, 4695, "You swing at the Molten Astral Vein."),
	FISHING(63322, "Sanguine Abyssal Pool", StatType.Fishing, 618, 1237, 4704, "You cast into the Sanguine Abyssal Pool."),
	THIEVING(63323, "Gilded Relic Stall", StatType.Thieving, 832, 1237, 4694, "You start lifting relics from the stall."),
	RUNECRAFTING(63324, "Sovereign Soul Altar", StatType.Runecrafting, 791, 1246, 4723, "You bind essence at the Sovereign Soul Altar."),
	AGILITY(63325, "Crimson Balance Beam", StatType.Agility, 762, 1238, 4724, "You practise on the Crimson Balance Beam."),
	COOKING(63326, "Infernal Hearth Range", StatType.Cooking, 896, 1257, 4694, "You cook at the Infernal Hearth Range."),
	// 1249 (needle crafting), not the spinning-wheel 894: 894 doesn't hide held items, so a worn weapon stretched across
	// the wheel and the character looked broken (user 2026-11-21)
	CRAFTING(63327, "Gilded Spinning Wheel", StatType.Crafting, 1249, 1266, 4715, "You spin at the Gilded Spinning Wheel."),
	FARMING(63328, "Bloodfruit Tree", StatType.Farming, 2282, 1237, 4714, "You tend the Bloodfruit Tree."),
	FIREMAKING(63329, "Eternal Ember Pyre", StatType.Firemaking, 733, 1266, 4704, "You feed the Eternal Ember Pyre."),
	FLETCHING(63330, "Enchanted Flax Bale", StatType.Fletching, 1248, 1256, 4715, "You fletch from the Enchanted Flax Bale."),
	HERBLORE(63331, "Alchemical Cauldron", StatType.Herblore, 363, 1257, 4705, "You brew at the Alchemical Cauldron."),
	HUNTER(63332, "Astral Bird Snare", StatType.Hunter, 5208, 1229, 4705, "You reset the Astral Bird Snare."),
	SMITHING(63333, "Royal Anvil", StatType.Smithing, 898, 1266, 4695, "You hammer at the Royal Anvil."),
	/** the Surge's core: no level, no AFK time, 3x tokens + XP in the player's lowest station skill */
	CORE(63334, "Fallen Astral Core", null, 791, 1246, 4703, "You siphon the Fallen Astral Core!");

	public static final AfkStation[] VALUES = values();
	public static final int LEVEL = 50;

	public final int objectId;
	public final String label;
	public final StatType skill;
	public final int anim;
	public final int x, y;
	public final String startMessage;

	AfkStation(int objectId, String label, StatType skill, int anim, int x, int y, String startMessage) {
		this.objectId = objectId;
		this.label = label;
		this.skill = skill;
		this.anim = anim;
		this.x = x;
		this.y = y;
		this.startMessage = startMessage;
	}

	public boolean isCore() {
		return this == CORE;
	}

	static AfkStation byObject(int id) {
		for (AfkStation s : VALUES)
			if (s.objectId == id)
				return s;
		return null;
	}
}

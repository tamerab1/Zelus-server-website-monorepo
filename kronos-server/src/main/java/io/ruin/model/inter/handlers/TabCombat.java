package io.ruin.model.inter.handlers;

import io.ruin.model.combat.WeaponType;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.Interface;
import io.ruin.model.inter.InterfaceHandler;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.actions.SimpleAction;
import io.ruin.model.inter.actions.SlotAction;
import io.ruin.model.var.VarPlayerRepository;
import io.ruin.model.item.Item;
import io.ruin.model.item.attributes.AttributeExtensions;
import io.ruin.model.item.attributes.AttributeTypes;
import io.ruin.model.item.containers.Equipment;
import io.ruin.model.skills.magic.Spell;
import io.ruin.model.skills.magic.SpellBook;
import io.ruin.model.skills.magic.spells.TargetSpell;

public class TabCombat {

	public static void register() {
		InterfaceHandler.register(Interface.COMBAT_OPTIONS, h -> {
			h.actions[6] = (SimpleAction) p -> p.getCombat().changeAttackSet(0);
			h.actions[10] = (SimpleAction) p -> p.getCombat().changeAttackSet(1);
			h.actions[14] = (SimpleAction) p -> p.getCombat().changeAttackSet(2);
			h.actions[18] = (SimpleAction) p -> p.getCombat().changeAttackSet(3);
			h.actions[23] = (SimpleAction) p -> openAutocast(p, true);
			h.actions[28] = (SimpleAction) p -> openAutocast(p, false);
			h.actions[32] = (SimpleAction) VarPlayerRepository.AUTO_RETALIATE::toggle;
			h.actions[41] = (SimpleAction) p -> p.getCombat().toggleSpecial();
		});
		InterfaceHandler.register(Interface.AUTOCAST_SELECTION, h -> {
			h.actions[1] = (SlotAction) TabCombat::selectAutocast;
		});
	}

	private static void open(Player player, int interfaceId) {//meehhhh (Todo better interface positioning system..)
		player.getPacketSender().sendInterface(interfaceId, ToplevelComponent.COMBAT_TAB_AREA);
	}

	private static void openAutocast(Player player, boolean defensive) {
		Integer autocastId = getAutocastId(player);
		if (autocastId == null) {
			player.sendMessage("Your staff can't autocast with that spellbook.");
			return;
		}
		open(player, Interface.AUTOCAST_SELECTION);
		player.getPacketSender().sendIfEvents(Interface.AUTOCAST_SELECTION, 1, 0, 52, 2);
		VarPlayerRepository.AUTOCAST_SET.set(player, autocastId);
		VarPlayerRepository.DEFENSIVE_CAST.set(player, defensive ? 1 : 0);
	}

	public static void updateAutocast(Player player, boolean login) {
		if (login) {
			int index = VarPlayerRepository.AUTOCAST.get(player);
			if (canAutocast(player, index))
				player.getCombat().autocastSpell = TargetSpell.AUTOCASTS[index];
			else
				clearAutocast(player); // e.g. saved on a bow before only staffs could autocast
		} else {
			if (player.isVisibleInterface(Interface.AUTOCAST_SELECTION))
				open(player, Interface.COMBAT_OPTIONS);
			resetAutocast(player);
		}
	}

	/** Weapon or spellbook changed: stops the current autocast, then picks up the spell remembered for this weapon. */
	public static void resetAutocast(Player player) {
		clearAutocast(player);
		if (player.wildernessLevel < 1) {
			Integer slot = player.weaponAutocastIds.get(player.getEquipment().getId(Equipment.SLOT_WEAPON));
			if (slot != null && canAutocast(player, slot))
				selectAutocast(player, slot);
		}
	}

	/** The player turned autocast off: also forget the weapon's remembered spell, or it comes straight back. */
	public static void cancelAutocast(Player player) {
		player.weaponAutocastIds.remove(player.getEquipment().getId(Equipment.SLOT_WEAPON));
		clearAutocast(player);
	}

	private static void clearAutocast(Player player) {
		if (player.getCombat().autocastSpell == null && VarPlayerRepository.AUTOCAST.get(player) == 0)
			return;
		player.getCombat().autocastSpell = null;
		VarPlayerRepository.AUTOCAST.set(player, 0);
		player.getCombat().updateCombatLevel();
	}

	/** Whether the worn weapon can autocast the spell in this slot from the active spellbook. */
	private static boolean canAutocast(Player player, int slot) {
		if (slot <= 0 || slot >= TargetSpell.AUTOCASTS.length || TargetSpell.AUTOCASTS[slot] == null || getAutocastId(player) == null)
			return false;
		for (SpellBook book : SpellBook.VALUES) {
			if (!book.isActive(player))
				continue;
			for (Spell spell : book.spells)
				if (spell instanceof TargetSpell target && target.autocastSlot == slot)
					return true;
		}
		return false;
	}

	/** The spellbook's "Autocast" option: the same as picking the spell on the staff's autocast screen; again = off. */
	public static void autocastFromSpellbook(Player player, TargetSpell spell) {
		int slot = spell.autocastSlot;
		if (slot <= 0)
			return;
		if (player.getCombat().autocastSpell != null && VarPlayerRepository.AUTOCAST.get(player) == slot) {
			cancelAutocast(player);
			player.sendMessage("You have stopped autocasting.");
			return;
		}
		if (!canAutocast(player, slot)) {
			player.sendMessage("You need a staff that can autocast from this spellbook.");
			return;
		}
		selectAutocast(player, slot);
		player.sendMessage("You will now autocast " + spell.getClass().getSimpleName().replaceAll("([a-z])([A-Z])", "$1 $2") + ".");
	}

	public static void selectAutocast(Player player, int slot) {
		if (slot < 0 || slot >= TargetSpell.AUTOCASTS.length)
			return;
		if (slot == 0) { // "Cancel"
			cancelAutocast(player);
		} else if (canAutocast(player, slot)) {
			player.getCombat().autocastSpell = TargetSpell.AUTOCASTS[slot];
			VarPlayerRepository.AUTOCAST.set(player, slot);
			player.weaponAutocastIds.put(player.getEquipment().getId(Equipment.SLOT_WEAPON), slot);
		}
		open(player, Interface.COMBAT_OPTIONS);
		player.getCombat().updateWeapon(true);
		player.getCombat().updateCombatLevel();
	}

	private static Integer getAutocastId(Player player) {
		Item item = player.getEquipment().get(Equipment.SLOT_WEAPON);
		int staffId = item == null ? -1 : player.getEquipment().getId(Equipment.SLOT_WEAPON);
		int amuletId = item == null ? -1 : player.getEquipment().getId(Equipment.SLOT_AMULET);
		if (staffId == -1) //shouldn't happen
			return null;
		if (staffId == 28266 || staffId == 28260 || staffId == 4675 || staffId == 27624 || staffId == 28264 || staffId == 28262) //ancient staff + sceptre + smoke sceptre + ice sceptre
			return SpellBook.ANCIENT.isActive(player) ? 4675 : null;
		if ((amuletId == 12853 || amuletId == 42444) && (staffId == 4710 || staffId == 42318)) //ahrims ancients
			return SpellBook.ANCIENT.isActive(player) ? 4675 : staffId;
		if (staffId == 6914 || staffId == 20560) { //master wand
			if (SpellBook.MODERN.isActive(player)) {
				return 11791;
			} else if (SpellBook.ANCIENT.isActive(player)) {
				return 4675;
			}
			return null;
		}
		if (staffId == 30070 || staffId == 28988) { // Dragon hunter wand: standard + Ancient; Blue Moon spear also Arceuus
			if (SpellBook.MODERN.isActive(player))
				return 11791;
			if (SpellBook.ANCIENT.isActive(player))
				return 4675;
			if (staffId == 28988 && SpellBook.ARCEUUS.isActive(player))
				return 28988;
			return null;
		}
		if (staffId == 30634) // Twinflame staff: standard only
			return SpellBook.MODERN.isActive(player) ? 11791 : null;
		if (staffId == 22647) { //Zuriel's Staff
			if (SpellBook.MODERN.isActive(player)) {
				return 11791;
			} else if (SpellBook.ANCIENT.isActive(player)) {
				return 4675;
			}
			return null;
		}
		if (staffId == 22555) { //Thammaron's Sceptre
			if (SpellBook.MODERN.isActive(player)) {
				return 11791;
			} else if (SpellBook.ANCIENT.isActive(player)) {
				return 4675;
			}
			return null;
		}
		if (staffId == 8878) { //Thammaron's Sceptre
			if (SpellBook.MODERN.isActive(player)) {
				return 11791;
			} else if (SpellBook.ANCIENT.isActive(player)) {
				return 4675;
			}
			return null;
		}
		if (staffId == 22552) { //Thammaron's Sceptre Uncharged
			if (SpellBook.MODERN.isActive(player)) {
				return 11791;
			} else if (SpellBook.ANCIENT.isActive(player)) {
				return 4675;
			}
			return null;
		}
		if (staffId == 11791 || staffId == 12904) { //staff of the dead
			boolean augmented = AttributeExtensions.hasAttribute(item, AttributeTypes.AUGMENTED);
			if (SpellBook.MODERN.isActive(player)) {
				return 11791;
			} else if (SpellBook.ANCIENT.isActive(player) && augmented) {
				return 4675;
			}
			return null;
		}
		if ((staffId == 21006 || staffId == 30181 || staffId == 42676) && SpellBook.ANCIENT.isActive(player)) //kodai wand, Celestial staff
			return 4675;
		if ((staffId == 24422 || staffId == 24425 || staffId == 24424 || staffId == 25517) && SpellBook.ANCIENT.isActive(player)) //Nightmare staff
			return 4675;
		if ((staffId == 30598) && SpellBook.ANCIENT.isActive(player)) // tainted wand
			return 4675;
		if (staffId == 1409 || staffId == 12658) //ibans staff
			return SpellBook.MODERN.isActive(player) ? 1409 : null;
		if (staffId == 4170)
			return SpellBook.MODERN.isActive(player) ? 4170 : null;
		if (staffId == 22296) //staff of light
			return SpellBook.MODERN.isActive(player) ? 22296 : null;
		// the god staves have no autocast set of their own in the cache (script 243): each borrows the set that lists its
		// god spell. Guthix staff / void knight mace -> 8841 (Claws of Guthix), Zamorak staff -> 27785 (the sceptre set,
		// Flames of Zamorak), Saradomin staff -> 22296 (the Staff of light set, Saradomin Strike), Staff of balance -> 24144
		if (staffId == 2416 || staffId == 8841)
			return SpellBook.MODERN.isActive(player) ? 8841 : null;
		if (staffId == 2417)
			return SpellBook.MODERN.isActive(player) ? 27785 : null;
		if (staffId == 2415)
			return SpellBook.MODERN.isActive(player) ? 22296 : null;
		if (staffId == 24144)
			return SpellBook.MODERN.isActive(player) ? 24144 : null;
		// everything else must be a staff: the combat tab only has autocast buttons for weapon types 18 (staff) and 21
		// (bladed staff). Without this check bows, swords and powered staves could autocast from the spellbook
		WeaponType type = item.getDef().weaponType;
		boolean staff = type != null && (type.config == 18 || type.config == 21)
			|| staffId == 8876 || staffId == 25517; // Accursed sceptre, Volatile nightmare staff (other/no weapon type)
		return staff && SpellBook.MODERN.isActive(player) ? -1 : null;
	}

}

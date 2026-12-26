package economy.protection;

import io.ruin.model.content.pvppreset.PvpPreset;
import io.ruin.model.content.pvppreset.PvpPresetManager;
import io.ruin.model.entity.player.GameMode;
import io.ruin.model.entity.player.Player;
import io.ruin.model.item.Item;
import io.ruin.model.skills.construction.House;
import io.ruin.model.skills.construction.actions.impl.costume_room.CostumeStorage;
import io.ruin.test.ServerTest;
import io.ruin.model.var.VarPlayerRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 2026-12-26 fixes: costume storage, rewards a bank refuses, and the bank-loaded PvP preset. */
class RewardAndStorageTest {

	private static final int MYSTIC_HAT = 4089, COINS = 995;

	@BeforeAll
	static void setup() {
		ServerTest.start();
	}

	@AfterAll
	static void shutdown() {
		ServerTest.shutdown();
	}

	@Test
	void costumesAreStoredPerPlayerAndOnlyWhereTheyBelong() {
		Player player = ServerTest.createPlayer();
		Player other = ServerTest.createPlayer();
		player.house = new House();
		other.house = new House();
		player.getInventory().add(MYSTIC_HAT, 1);
		Item hat = player.getInventory().findItem(MYSTIC_HAT);

		assertFalse(CostumeStorage.deposit(player, hat, true, CostumeStorage.TOY_BOX));
		assertEquals(1, player.getInventory().getAmount(MYSTIC_HAT), "a refused item stays with the player");

		assertTrue(CostumeStorage.deposit(player, hat, true, CostumeStorage.MAGIC_WARDROBE));
		assertEquals(0, player.getInventory().getAmount(MYSTIC_HAT));
		assertFalse(CostumeStorage.isEmpty(player, CostumeStorage.MAGIC_WARDROBE));
		assertTrue(CostumeStorage.isEmpty(other, CostumeStorage.MAGIC_WARDROBE), "storage is not shared");

		player.getInventory().add(MYSTIC_HAT, 1);
		assertFalse(CostumeStorage.deposit(player, player.getInventory().findItem(MYSTIC_HAT), true, CostumeStorage.MAGIC_WARDROBE));
		assertEquals(1, player.getInventory().getAmount(MYSTIC_HAT), "a second copy is refused, not lost");
	}

	@Test
	void everyCostumeStorageTakesItsCostumes() {
		Player player = ServerTest.createPlayer();
		player.house = new House();
		// the first costume of each storage's cache list, in CostumeStorage order
		int[] first = { 3057, 4071, MYSTIC_HAT, 1052, 23285, 7332, 7319, 7336, 12373, 20008, 1037 };
		CostumeStorage[] storages = CostumeStorage.values();
		assertEquals(storages.length, first.length);
		for (int i = 0; i < storages.length; i++) {
			player.getInventory().add(first[i], 1);
			assertTrue(CostumeStorage.deposit(player, player.getInventory().findItem(first[i]), true, storages[i]),
				storages[i] + " takes item " + first[i]);
			assertFalse(CostumeStorage.isEmpty(player, storages[i]));
		}
	}

	@Test
	void rewardsReachAnUltimateIronman() {
		Player player = ServerTest.createPlayer();
		VarPlayerRepository.IRONMAN_MODE.set(player, GameMode.ULTIMATE_IRONMAN.ordinal());
		assertEquals(GameMode.ULTIMATE_IRONMAN, player.getGameMode(), VarPlayerRepository.IRONMAN_MODE.toString());
		player.getBank().addOrGive(COINS, 500);
		assertEquals(500, player.getInventory().getAmount(COINS));

		Player normal = ServerTest.createPlayer();
		normal.getBank().addOrGive(COINS, 500);
		assertEquals(500, normal.getBank().getAmount(COINS));
		assertEquals(0, normal.getInventory().getAmount(COINS));
	}

	@Test
	void bankPresetDoesNotDuplicateGear() {
		Player player = ServerTest.createPlayer();
		for (Item item : PvpPreset.ZERKER.buildEquipment().values())
			player.getBank().add(item.getId(), item.getAmount());
		for (Item item : PvpPreset.ZERKER.buildInventory())
			if (item != null)
				player.getBank().add(item.getId(), item.getAmount());
		player.getInventory().add(MYSTIC_HAT, 1);

		PvpPresetManager.activate(player, PvpPreset.ZERKER);
		assertTrue(player.pvpPresetActive);
		PvpPresetManager.deactivate(player, false);
		assertFalse(player.pvpPresetActive);

		assertEquals(1, player.getBank().getAmount(MYSTIC_HAT) + player.getInventory().getAmount(MYSTIC_HAT));
	}
}

package io.ruin.model.shop;

import com.google.common.collect.Maps;
import io.ruin.api.utils.NumberUtils;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.Interface;
import io.ruin.model.inter.InterfaceHandler;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.actions.DefaultAction;
import io.ruin.model.inter.handlers.shopinterface.CustomShopInterface;
import io.ruin.model.item.Item;
import io.ruin.process.event.Event;
import io.ruin.process.event.EventConsumer;
import io.ruin.process.event.EventType;
import io.ruin.process.event.EventWorker;

import lombok.*;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;

@Slf4j
public class ShopManager {

	public static final int SHOP_MAX_CAPACITY = 40;
	@Getter
	private static Map<String, Shop> shops = Maps.newConcurrentMap();


	/**
	 * The cheapest coin price any shop sells each (unnoted) item for. No shop and no alchemy spell pays more than this:
	 * several shops sell items far under their value (Studded body for 10 gp alchs for 510 and sold to the General
	 * Store for 340, with unlimited stock), which were endless money loops.
	 */
	private static final Map<Integer, Integer> CHEAPEST_COIN_PRICE = Maps.newConcurrentMap();

	/** the cheapest coin price a shop sells this item for, or Integer.MAX_VALUE if no coin shop sells it */
	public static int cheapestCoinPrice(int unnotedId) {
		return CHEAPEST_COIN_PRICE.getOrDefault(unnotedId, Integer.MAX_VALUE);
	}

	private static void recordPrices(Shop shop) {
		if (shop.currency != Currency.COINS || shop.defaultStock == null)
			return;
		for (ShopItem item : shop.defaultStock) {
			if (item == null)
				continue;
			int price = shop.getSellPrice(item);
			if (price <= 0)
				continue;
			int id = item.getDef().isNote() ? item.getDef().fromNote().id : item.getId();
			CHEAPEST_COIN_PRICE.merge(id, price, Math::min);
		}
	}

	public static void registerShop(Shop shop) {
		//log.info("Registering shop {}", shop); //annoying af
		if (shops.containsKey(shop.identifier)) {
			shops.computeIfPresent(shop.identifier, (shopIdentifier, existingShop) -> existingShop.replace(shop));
			recordPrices(shops.get(shop.identifier));
			return;
		}

		shops.put(shop.identifier, shop);

		shop.init();
		shop.populate();
		recordPrices(shop);

		EventConsumer eventConsumer = event -> shopTick(event, shop);
		EventWorker.startEvent(eventConsumer);
	}


	public static Shop getByUUID(String uuid) {
		return shops.get(uuid);
	}


	private static final int PRICE_CHECK = 1;
	private static final int ONE = 2;
	private static final int TEN = 3;
	private static final int FIFTY = 4;
	private static final int X = 5;
	private static final int EXAMINE = 6;


	public static void uiShopClose(Player player, int i) {
		if (player.viewingShop != null) {
			player.viewingShop.close(player);
			player.viewingShop = null;
			player.getPacketSender().sendClientScript(299, "ii", 1, 1);
			player.closeInterface(ToplevelComponent.SIDEMODAL);
		}

	}

	public static void register() {

		InterfaceHandler.register(301, h -> { //Player inventory
			h.actions[0] = (DefaultAction) (player, option, slot, itemId) -> {

				// CustomShopInterface2.register() also binds interface 301's action[0] (it runs
				// earlier in StaticInit), but InterfaceHandler.register() reuses one handler
				// object per interface id and this registration overwrites that slot -- so
				// without this check, CustomShopInterface2.attemptSell() (and any shop built on
				// it, e.g. the BH emblem sell shop) never actually runs; every sell click here
				// fell through to the dead player.viewingShop branch below and silently no-op'd.
				if (player.getActiveCustomShop2() != null) {
					io.ruin.model.inter.handlers.shopinterface.CustomShopInterface2.attemptSell(player, option, slot, itemId);
				} else if (player.isVisibleInterface(Interface.CUSTOM_SHOP)) {
					CustomShopInterface.attemptSell(player, option, slot, itemId);
				} else {
					Shop shop = player.viewingShop;
					if (shop == null) {
						log.warn("{} tried action {} but has no shop open! | {} {}", player.getName(), option, slot, itemId);
						return;
					}

					int buyAmt = 0;
					Item playerItem = player.getInventory().getSafe(slot);
					if (playerItem == null)
						return;

					switch (option) {
						case PRICE_CHECK:
							int sellToShopPrice = shop.getBuyPrice(playerItem);
							if (sellToShopPrice < 0) {
								player.sendMessage(ShopManager.CANNOT_SELL_TO_SHOP);
							} else
								player.sendMessage("Shop will buy " + playerItem.getDef().name + " for " + sellToShopPrice + " " + shop.currencyHandler.name());
							return;
						case ONE:
							buyAmt = 1;
							break;
						case TEN:
							buyAmt = 10;
							break;
						case FIFTY:
							buyAmt = 50;
							break;
						case X:
							player.integerInput("Enter amount to sell:", amt -> shop.sellToShop(player, new Item(playerItem.getId(), amt)));
							break;
						case EXAMINE:
							examineWithStats(player, shop, playerItem);
							break;

					}

					if (buyAmt > 0) {
						shop.sellToShop(player, new Item(playerItem.getId(), buyAmt));
					}
				}
			};
			h.closedAction = ShopManager::uiShopClose;

		});


		InterfaceHandler.register(300, h -> {
			h.actions[16] = (DefaultAction) (player, option, slot, itemId) -> {
				Shop shop = (Shop) player.viewingShop;
				if (shop == null) {
					log.warn("Player {} attempted to perform action on shop UI but none were open!");
					//TODO logging
					return;
				}

				int buyAmt = 0;
				ShopItem itemForSlot = shop.shopItems.getSafe(slot);
				//log.debug("itemforslot {}", itemForSlot);
				if (itemForSlot == null)
					return;
				switch (option) {
					case PRICE_CHECK:
						player.sendMessage("Shop sells " + itemForSlot.getDef().name + " for " + NumberUtils.formatNumber(shop.getSellPrice(itemForSlot)) + " " + shop.currencyHandler.name());
						switch (itemForSlot.getId()) {
							case 30460:
								player.sendMessage("Note: This item will give you double experience for 30 minutes.");
								break;
							case 30459:
								player.sendMessage("Note: This will give you an additional drop when killing a monster for 30 minutes.");
								break;
							case 30458:
								player.sendMessage("Note: This item will skip your slayer task once.");
								break;
							case 30457:
								player.sendMessage("Note: With this item effect active you will take 20% less damage from NPCs for 30 minutes.");
								break;
							case 30456:
								player.sendMessage("Note: With this item effect active you will deal 20% more damage against NPCs for 30 minutes.");
								break;
							case 30455:
								player.sendMessage("Note: With this item effect active your stats won't be drained when drinking saradomin brews for 30 minutes.");
								break;
							case 30453:
								player.sendMessage("Note: With this item effect active your prayer will drain 30% slower for 30 minutes.");
								break;
							case 30463:
								player.sendMessage("Note: If this item effect is active and your hp falls to 0, you'll be healed completely saving you from death. (1 use)");
								break;
							case 7478:
								player.sendMessage("Note: Use this item to create a private instance alone or with friends.");
								break;
						}
						if (!itemForSlot.hasAllRequirements(player)) {
							itemForSlot.printRequirements(player);
							return;
						}
						return;
					case ONE:
						buyAmt = 1;
						break;
					case TEN:
						buyAmt = 10;
						break;
					case FIFTY:
						buyAmt = 50;
						break;
					case X:
						player.integerInput("Enter amount to buy:", amt -> shop.buyFromShop(player, new Item(itemForSlot.getId(), amt), amt));
						break;
					case EXAMINE:
						examineWithStats(player, shop, itemForSlot);
						break;

				}
				//log.debug("Buy amt {}", buyAmt);
				if (buyAmt > 0) {
					shop.buyFromShop(player, new Item(itemForSlot.getId(), buyAmt), buyAmt);
				}

			};
			h.closedAction = ShopManager::uiShopClose;
		});
	}

	/**
	 * Examine in a shop: the examine text, then (for wearable items) the item stats viewer, whose Close
	 * button reopens this shop -- same as examining from the inventory.
	 */
	private static void examineWithStats(Player player, Shop shop, Item item) {
		item.examine(player);
		io.ruin.cache.ObjType def = item.getDef();
		if (def != null && def.equipSlot != -1 && def.equipBonuses != null)
			io.ruin.model.inter.handlers.ItemStatsViewer.open(player, item.getId(), () -> shop.open(player));
	}

	//TODO Fix these messages
	public static final String CANNOT_SELL_TO_SHOP = "You can't sell that item to this shop!";
	public static final String SHOP_FULL = "The shop is full!";

	public static void openIfExists(Player player, String uuid) {
		Shop shop = getByUUID(uuid);
		if (shop != null)
			shop.open(player);
	}

	public static void shopTick(Event event, Shop shop) {
		while (true) {
			RestockRules restockRules = shop.restockRules;
			event.delay(restockRules.restockTicks);
			shop.shopItems.forEach(shopItem -> {
				ShopItem original = shopItem.getSlot() >= shop.defaultStock.size() ? null : shop.defaultStock.get(shopItem.getSlot());
				if (original != null) {
					int difference = Integer.compare(shopItem.getAmount(), original.getAmount());
					if (difference != 0) {
						shopItem.setAmount(shopItem.getAmount() - difference);
						shopItem.update();
					}
				}
				else {
					var isHomeGeneralStore = shop.identifier.equals("GeneralStore");
					var amountToRemove = isHomeGeneralStore ?
						shopItem.getAmount() :
						restockRules.getRestockPerTick();

					shopItem.setAmount(shopItem.getAmount() - amountToRemove);
					shopItem.update();
					if (!shopItem.defaultStockItem && shopItem.getAmount() <= 0) {
						shopItem.remove();
					}
				}
			});

			shop.sendUpdates();

			if (shop.onTick != null) {
				shop.onTick.accept(shop);
			}

		}
	}
}



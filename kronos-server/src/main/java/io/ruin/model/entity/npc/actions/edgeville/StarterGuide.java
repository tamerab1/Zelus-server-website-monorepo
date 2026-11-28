package io.ruin.model.entity.npc.actions.edgeville;

import io.ruin.cache.Icon;

import io.ruin.model.tutorial.StarterSelectInterface;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import discord.webhooks.logs.PlayerCreation;
import io.ruin.HooksV2;
import io.ruin.Server;
import io.ruin.api.utils.ServerWrapper;
import io.ruin.cache.ItemID;
import io.ruin.data.impl.Help;
import io.ruin.model.World;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Difficulty;
import io.ruin.model.entity.player.GameMode;
import io.ruin.model.entity.player.PlayMode;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.player.SecurityPin;
import io.ruin.model.entity.shared.LockType;
import io.ruin.model.entity.shared.listeners.LoginListener;
import io.ruin.model.content.loyaltytitles.LoyaltyTitleManager;
import io.ruin.model.inter.Interface;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.dialogue.NPCDialogue;
import io.ruin.model.map.Direction;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.handlers.XpCounter;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.Item;
import io.ruin.model.item.attributes.AttributeExtensions;
import io.ruin.model.stat.StatType;
import io.ruin.model.var.VarPlayerRepository;
import io.ruin.utility.Broadcast;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.ruin.cache.ItemID.COINS_995;

@Slf4j
public class StarterGuide {
	public static interface Hook {
		record Finished(Player player, GameMode mode) implements Hook {};
	}

	public static HooksV2<Hook> hooks = new HooksV2<>(Hook.class);
	// IP -> number of accounts on that IP that have already received the tradeable STANDARD-mode
	// starter kit (500k coins, thousands of runes, etc). Capped so alt-account farming can't be
	// used to funnel unlimited free starter wealth into a main account via trading.
	public static final int MAX_STARTER_CLAIMS_PER_IP = 5;
	/**
	 * Onboarding faces (cache NPC defs rebranded 2026-10-14): the Zelus Guide (was King Arthur 8047, Santa hat + black
	 * elegant) hands out the starter kit; the Zelus Security Warden (was King Arthur 3531, Justiciar + Elysian) gives the
	 * home tour and sets up the Security PIN (SecurityPin uses the same id).
	 */
	public static final int GUIDE_NPC = 8047, WARDEN_NPC = 3531;
	public static java.util.Map<String, Integer> ipClaimCounts = new java.util.HashMap<>();

	// Accounts under this playtime are still plausibly "just registered" -- used only to gate
	// the one-time login heal below so it can't retroactively fire for a long-established
	// account that legitimately has starterKitGranted=false just because that field is new.
	private static final long HEAL_ELIGIBLE_PLAYTIME_SECONDS = 3600;

	public static void register() {
		loadIps();
		LoginListener.register(player -> {
			if (player.newPlayer) {
				player.hasFreePerkUnlock = true;
				XpCounter.select(player, 1);
				tutorial(player);
			} else if (!player.starterKitGranted) {
				// starterKitGranted is a new field -- every pre-existing account reads false for
				// it once, regardless of whether they're a day-one veteran or someone who hit the
				// interrupted-mid-tutorial bug this guards against. Recently-created accounts get
				// healed (their missed kit granted for real); anything older is just marked so
				// this branch never re-checks it, no assumptions made about what an old account
				// "should" have.
				if (player.playTime < HEAL_ELIGIBLE_PLAYTIME_SECONDS) {
					grantStarterKitIfNeeded(player);
					player.sendMessage("<col=FF0000>Looks like your account setup got interrupted last time -- here's the starter kit you missed!");
				} else {
					player.starterKitGranted = true;
				}
			}
		});
	}

	private static void optionsDialogue(Player player, NPC npc) {
		player.dialogue(new NPCDialogue(npc, "Hello " + player.getName() + ", is there something I could assist you with?"),
				new OptionsDialogue(
						new Option("View help pages", () -> Help.open(player)),
						new Option(player.soulWeapon == null ? "Choose my Soulbound weapon" : "My Soulbound weapon",
								() -> io.ruin.model.content.soulweapons.SoulWeapons.claim(player)),
						// new Option("Replay tutorial", () -> ecoTutorial(player)),
						new Option("Change home point", () -> {
							npc.startEvent(event -> {
								if (!player.edgeHome) {
									player.dialogue(new NPCDialogue(npc, "I can move your spawn point and <br>" +
											"home teleport location to Edgeville.<br>" +
											"It will cost 5,000,000 GP.<br>" +
											"Would you like to do this?"),
											new OptionsDialogue(
													new Option("No thanks, I like this home.", player::closeDialogue),
													new Option("Certainly! I would like to respawn in Edgeville.", () -> {
														if (player.getInventory().hasItem(995, 5000000)) {
															player.getInventory().remove(995, 5000000);
															player.edgeHome = true;
															player.dialogue(new NPCDialogue(npc, "Your spawn point has been changed<br>" +
																	"to Edgeville! If you'd like to change<br>" +
																	"it back, just speak with me again."));
														} else {
															player.dialogue(new NPCDialogue(npc, "I'm sorry, but it doesn't look like<br>" +
																	"you can afford this."));
														}
													})));
								} else {
									player.dialogue(
											new NPCDialogue(npc, "Are you wanting to move your<br>" +
													"spawn point back to home? It will cost<br>" +
													"another 5,000,000 GP."),
											new OptionsDialogue(
													new Option("No thanks.", player::closeDialogue),
													new Option("Yes please!", () -> {
														if (player.getInventory().hasItem(995, 5000000)) {
															player.getInventory().remove(995, 5000000);
															player.edgeHome = false;
															player.dialogue(new NPCDialogue(npc, "Your spawn point has been changed<br>" +
																	"back to home. If you'd like it changed,<br>" +
																	"just speak with me again!"));
														} else {
															player.dialogue(new NPCDialogue(npc, "I'm sorry, but it doesn't look like<br>" +
																	"you can afford this."));
														}
													})));
								}
							});
						})));
	}

	// Generous cap on how long we'll wait for the player to close the makeover/mode-select
	// interfaces (100 ticks = 60s) -- long enough for genuine customization, but bounded so
	// a stuck/unresponsive client can't leave the new account locked indefinitely.
	private static final int MAX_INTERFACE_WAIT_TICKS = 100;
	/** The path-select screen (account type + difficulty in one) gets longer: 500 ticks = 5 minutes. */
	private static final int MAX_PATH_SELECT_WAIT_TICKS = 500;

	@SneakyThrows
	public static void ecoTutorial(Player player) {
		boolean actuallyNew = player.newPlayer;
		player.inTutorial = true;
		World.startEvent(event -> {

			player.lock(LockType.FULL_ALLOW_LOGOUT);
			player.getMovement().teleport(3085, 3492, 0);
			if (actuallyNew) {
				player.openInterface(ToplevelComponent.MAINMODAL, Interface.MAKE_OVER_MAGE);
				player.getPacketSender().sendIfEvents(679, 78, 0, 4, new int[] { 1 << 1 });
				int waitTicks = 0;
				while (player.isVisibleInterface(Interface.MAKE_OVER_MAGE) && waitTicks++ < MAX_INTERFACE_WAIT_TICKS) {
					event.delay(1);
				}
				if (player.isVisibleInterface(Interface.MAKE_OVER_MAGE)) {
					player.closeInterfaces();
				}
			}

			// EDGE_CASE: player might've logged out
			if (!player.isOnline()) {
				return;
			}

			if (actuallyNew) {
				StarterSelectInterface.open(player);
				int waitTicks = 0;
				while (player.isVisibleInterface(StarterSelectInterface.INTERFACE) && waitTicks++ < MAX_PATH_SELECT_WAIT_TICKS) {
					event.delay(1);
				}
				if (player.isVisibleInterface(StarterSelectInterface.INTERFACE)) {
					player.closeInterfaces();
				}
			}

		});
	}

	// Grants the appropriate starter kit and finalizes the account. Split out of continueTutorial
	// and called synchronously, BEFORE any dialogue is shown -- previously this only happened
	// deep inside a dialogue-continuation callback, so a disconnect anywhere in that dialogue
	// chain (client crash, closed window, bad connection) left the account permanently in a
	// "mode picked, no kit, newPlayer still true forever" state with no recovery path. Idempotent
	// via starterKitGranted so a caller can't accidentally double-grant.
	public static void grantStarterKitIfNeeded(Player player) {
		if (player.starterKitGranted)
			return;
		if (player.getGameMode().isIronMan()) {
			giveEcoStarter(player);
		} else if (claimLimitReached(player)) {
			player.sendMessage("This IP has already claimed the starter pack on "
					+ MAX_STARTER_CLAIMS_PER_IP + " accounts, so you won't receive it again.");
		} else if (player.getPlayMode() == PlayMode.PVP_MODE) {
			givePvpModeStarter(player);
			recordClaim(player.getIp());
		} else {
			giveEcoStarter(player);
		}
		player.starterKitGranted = true;
		player.newPlayer = false;
	}

	@SneakyThrows
	public static void continueTutorial(Player player) {
		grantStarterKitIfNeeded(player);
		AtomicBoolean startTutorial = new AtomicBoolean(false);
		player.startEvent(event -> {
			String text = "You've chosen to play an account with no restrictions, good luck!";
			if (player.getGameMode() == GameMode.IRONMAN) {
				text = "You've chosen an account with ironman restrictions; I hope RNG is on your side!";
			} else if (player.getGameMode() == GameMode.HARDCORE_IRONMAN) {
				text = "You've chosen an account with hardcore ironman restrictions; stay alive at all costs!";
			} else if (player.getGameMode() == GameMode.ULTIMATE_IRONMAN) {
				text = "You've chosen an account with ultimate ironman restrictions; I hope you have a plan!";
			} else if (player.getGameMode() == GameMode.GROUP_IRONMAN) {
				text = "You've chosen group ironman restrictions; I hope your friends are up for the task!";
			} else if (player.getGameMode() == GameMode.HARDCORE_GROUP_IRONMAN) {
				text = "You've chosen hardcore group ironman restrictions; hopefully you picked the right people!";
			}

			if (player.getGameMode().isIronMan()) {
				player.dialogue(new NPCDialogue(GUIDE_NPC, text),
						new NPCDialogue(GUIDE_NPC, "Before you start, I'll give you items to start your ironman adventure."),
						new NPCDialogue(GUIDE_NPC, "And you're all set, good luck on your journey!"));
			} else {
				player.dialogue(new NPCDialogue(GUIDE_NPC, text),
						new NPCDialogue(GUIDE_NPC, "Before you start, I'll give you some items to start your adventure."),
						new NPCDialogue(GUIDE_NPC, "If you need any other items, be sure to check out the shops!"));
			}

			event.waitForDialogue(player);
			// Soulbound weapon selector (2026-10-18): right after the mode / difficulty and the kit, before the welcome and
			// the home tour + Security PIN. The tutorial waits until a weapon is bound or the window is closed (they can
			// still choose later via the Zelus Guide or ::soulweapon); 5 minutes at most.
			if (player.soulWeapon == null) {
				io.ruin.model.content.soulweapons.SoulStarterInterface.open(player);
				event.waitForCondition(() -> player.soulWeapon != null
						|| !player.isVisibleInterface(io.ruin.model.content.soulweapons.SoulStarterInterface.INTERFACE), 500);
				if (player.isVisibleInterface(io.ruin.model.content.soulweapons.SoulStarterInterface.INTERFACE))
					player.closeInterfaces();
			}
			// One clean announcement for everyone (no ::zelus here -- that's for the new player only)...
			Broadcast.WORLD.sendNews(Icon.NEWCOMER_SMILE,"<col=005f9e><shad=0>[Welcome]</shad></col> <col=ffffff><shad=0>" + player.getName()
					+ "</shad></col> <col=005f9e>has just joined " + World.type.getWorldName() + "! Welcome them to the realm!</col>");
			// ...and a personal tip, since the broadcast is easy to miss and reads as third-person.
			player.sendMessage("<col=005f9e><shad=0>[Karn]</shad></col> Type <col=00ff00><shad=0>::karn</shad></col> to claim your exclusive starter referral rewards!");
			// checkAllUnlocks otherwise only runs on kill/logout, so without this a
			// launch-window player wouldn't see DAY ONE unlock until one of those --
			// sweep it here too so eligible titles are visible right after tutorial.
			LoyaltyTitleManager.checkAllUnlocks(player);
			startTutorial.set(true);
//			PlayerCreationWebhook.sendAccountCreationHook(player);

			var dto = new JSONObject()
				.put("player", player.getName())
				.put("hwid", player.hwid);

			PlayerCreation.createAnsSendWebhookMessageWithEmbed(dto);

			if (startTutorial.get()) {
				player.dialogue(new NPCDialogue(WARDEN_NPC,
						"Welcome to Karn! Let me walk you through our core features and protect your account with a"
								+ " Security PIN."),
						new NPCDialogue(WARDEN_NPC, "I can show you around home in a quick tour, or you can jump straight"
								+ " in. Type ::help any time for commands."),
						new OptionsDialogue("Take the home tour?",
								new Option("Show me around.", () -> introCutscene(player)),
								new Option("I'll explore on my own.", () -> {
									player.closeDialogue();
									player.logoutListener = null;
									VarPlayerRepository.ESCAPE_CLOSES.toggle(player);
									player.tutorialStage = 0;
									SecurityPin.offerSetup(player); // optional: offered, not required
									if (hooks.handle(new Hook.Finished(player, player.getGameMode()))) {
										return;
									}
								})));
			}
		});
	}

	private static void introCutscene(Player player) {

		player.startEvent((e) -> {
			player.getPacketSender().sendClientScript(39, "i", 100);
			VarPlayerRepository.LOCK_CAMERA.set(player, 1);
			// the tour starts and ends at 3098,3492 facing north (user 2026-11-14)
			player.getMovement().teleport(3098, 3492, 0);
			e.delay(1);
			player.face(Direction.NORTH);
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Welcome to Karn, where you'll embark on an unforgettable journey! Expect nothing less than an unparalleled experience. Best of luck on your adventure!"));
			e.waitForDialogue(player);

			player.getMovement().teleport(3094, 3496, 0);
			e.delay(1);
			player.face(Direction.EAST); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Starting off with Karn's bank! Here you can take care of all your banking needs."));
			e.waitForDialogue(player);
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Right beside it is the Karn Market, where players buy and sell all kinds of items. You can open it from anywhere with ::market too."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3089, 3508, 0);
			e.delay(1);
			player.face(Direction.NORTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Karn's central shops and the point stores! Everything basic you'll need for your journey is here, and the point store NPCs let you spend the points you earn. Ironman players can use some of these shops too."));
			e.waitForDialogue(player);
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"The altars here let you restore your prayer and switch your spellbook, and the healing pool will rid you of any status conditions and heal you completely. You'll also be healed whenever you teleport home."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3105, 3504, 0);
			e.delay(1);
			player.face(Direction.NORTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"This is the Karn Statue. Sacrifice coins into one of its blessings: fill a blessing's pool through its three tiers and the whole server is blessed for a while. Keep an eye on it, every coin counts!"));
			e.waitForDialogue(player);
			e.delay(1);
			// the AFK Sanctuary portal and its AFK Master, beside the statue (user 2026-11-28: add the AFK zone to the tour)
			player.getMovement().teleport(3102, 3504, 0);
			e.delay(1);
			player.face(Direction.NORTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"And this portal leads to the AFK Sanctuary, Karn's own AFK skilling island. Every vote you claim gives you AFK time, and the AFK Master here sells more for vote points. Let me show you."));
			e.waitForDialogue(player);
			e.delay(1);
			// ...and the island itself: the arrival plaza, looking north up the avenue at the stations (user 2026-11-28:
			// "make a scene showing the afk zone too")
			player.getMovement().teleport(1247, 4688, 0);
			e.delay(1);
			player.face(Direction.NORTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Welcome to the AFK Sanctuary! Click any station at level 50 and your character keeps training on its own, even while you're away, earning XP and AFK tokens. No tools or supplies needed."));
			e.waitForDialogue(player);
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Every 25 minutes a Fallen Astral Core lands in the middle court: siphon it for triple tokens. Spend your tokens in the AFK Master's shop, and use ::afk to come back here from anywhere."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3115, 3488, 0);
			e.delay(1);
			player.face(Direction.SOUTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Here you'll find the Perk Master, the Karn Upgrader and the Item Workbench. Talk to the Perk Master to learn about obtaining and equipping perks; they play a huge role in Karn."));
			e.waitForDialogue(player);
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"The Upgrader forges your gear into stronger versions, and at the Workbench you can place perks onto your equipment with the minerals and enhancers you get from breaking down items."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3087, 3500, 0);
			e.delay(1);
			player.face(Direction.WEST); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Here we have Karn Teleports. Interacting with it opens the teleport menu: pick one of the many destinations and you'll be transported there."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3085, 3491, 0);
			e.delay(1);
			player.face(Direction.WEST); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"A little fairy magic here. Take full advantage of this resource!"));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3089, 3475, 0);
			e.delay(1);
			player.face(Direction.SOUTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Now to make you feel at home... the POH portal! This is where you can begin building your dream estate. Visit the estate agent to purchase a house."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3105, 3488, 0);
			e.delay(1);
			player.face(Direction.SOUTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"Feeling belligerent already? Look no further than the Slayer Masters, who can assign you tasks. You can also loot the crystal, larran's, brimstone and slayer chests here."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3083, 3484, 0);
			e.delay(1);
			player.face(Direction.SOUTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"This is the Soulbound Sanctuary and its Reliquary of Souls. Bind your soul to a living weapon here, commune with it to open your Soul Tree, and read its guide to learn how your weapon grows."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3079, 3474, 0);
			e.delay(1);
			player.face(Direction.SOUTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"This is the Pit, home of the Pit Championship! Scheduled single-elimination tournaments are fought here. Sign up when one is announced and fight your way up the Champion Ladder."));
			e.waitForDialogue(player);
			e.delay(1);
			player.getMovement().teleport(3123, 3479, 0);
			e.delay(1);
			player.face(Direction.SOUTH); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"And here's the gambling zone! Feeling lucky? Step inside and try your hand -- just remember, gambling carries the risk of losing whatever you stake."));
			e.waitForDialogue(player);
			e.delay(1);
			// the training area (::train), user 2026-11-14
			player.getMovement().teleport(2707, 5348, 0);
			e.delay(1);
			player.face(Direction.EAST); // tour stop: face the feature
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"This is Karn's training area! Type ::train any time to come back here. Fight the Training Guards to level your combat stats and collect their drops, and use the combat dummies to test your damage."));
			e.waitForDialogue(player);
			e.delay(1);
			VarPlayerRepository.LOCK_CAMERA.set(player, 0);
			player.getPacketSender().resetCamera();
			player.tutorialStage = 1;

			player.getMovement().teleport(3098, 3492, 0);
			player.getPacketSender().moveCameraToLocation(3098, 3492, 450, 0, 12);
			player.getPacketSender().turnCameraToLocation(3098, 3492, 400, 0, 30);
			e.delay(1);
			player.face(Direction.NORTH);
			player.dialogue(new NPCDialogue(WARDEN_NPC,
					"One last thing: Karn has Sailing! Head to the dock at Port Sarim to board your boat and start training it."),
				new NPCDialogue(WARDEN_NPC,
					"Looks like you're ready to begin your adventure, good luck!"));
			e.waitForDialogue(player);
			e.delay(3);

			VarPlayerRepository.ESCAPE_CLOSES.toggle(player);
			SecurityPin.offerSetup(player); // optional: offered, not required
			player.tutorialStage = 0;
			player.getPacketSender().resetCamera();
		});
	}

	/** True once this IP has already claimed the STANDARD-mode starter kit on MAX_STARTER_CLAIMS_PER_IP accounts. */
	public static boolean claimLimitReached(Player player) {
		return ipClaimCounts.getOrDefault(player.getIp(), 0) >= MAX_STARTER_CLAIMS_PER_IP;
	}

	public static void recordClaim(String ip) {
		ipClaimCounts.merge(ip, 1, Integer::sum);
		saveIps();
	}

	public static void saveIps() {
		Server.executeAsync(() -> {
			File file = new File(ServerWrapper.dataFolder, "/runtime/starter_pack_ips.json");
			if (!file.exists()) {
				try {
					file.createNewFile();
				} catch (IOException e) {
					e.printStackTrace();
				}
			}
			try {
				FileWriter fileWriter = new FileWriter(file);
				Gson gson = new GsonBuilder().setPrettyPrinting().create();
				String toJson = gson.toJson(ipClaimCounts);
				fileWriter.write(toJson);
				fileWriter.flush();
			} catch (IOException e) {
				e.printStackTrace();
			}
		});
	}

	public static void loadIps() {
		File file = new File(ServerWrapper.dataFolder, "/runtime/starter_pack_ips.json");
		if (!file.exists()) {
			try {
				file.createNewFile();
				return;
			} catch (IOException e) {
				e.printStackTrace();
			}
		}
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try {
			String json = new String(java.nio.file.Files.readAllBytes(file.toPath()));
			if (json.isBlank())
				return;
			if (json.trim().startsWith("[")) {
				// migrate the old format (a plain list of IPs that had claimed once) -- each
				// existing entry already used up one of its two claims, not zero.
				Type oldType = new TypeToken<ArrayList<String>>() {
				}.getType();
				ArrayList<String> oldIps = gson.fromJson(json, oldType);
				if (oldIps != null)
					for (String ip : oldIps)
						ipClaimCounts.put(ip, 1);
				log.info("Migrated " + ipClaimCounts.size() + " starter pack ips from the old one-claim format.");
				saveIps();
			} else {
				Type type = new TypeToken<java.util.HashMap<String, Integer>>() {
				}.getType();
				java.util.Map<String, Integer> temp = gson.fromJson(json, type);
				if (temp != null)
					ipClaimCounts = temp;
				log.info("Loaded " + ipClaimCounts.size() + " starter pack ip claim counts.");
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	private static void giveEcoStarter(Player player) {
		player.getInventory().add(30035);
		player.getInventory().add(30496);
		player.getInventory().add(30477);
		player.getInventory().add(30588);
		player.getInventory().add(30589);
		if (player.getDifficulty() == Difficulty.EXTREME) {
			Item trainingStaff = new Item(30480);
			AttributeExtensions.addCharges(trainingStaff, 10000);
			Item trainingBow = new Item(30478);
			AttributeExtensions.addCharges(trainingBow, 10000);
			Item trainingSword = new Item(30479);
			AttributeExtensions.addCharges(trainingSword, 10000);
			player.getInventory().add(trainingStaff);
			player.getInventory().add(trainingBow);
			player.getInventory().add(trainingSword);
		}
		switch (player.getGameMode()) {
			case IRONMAN:
				player.getInventory().add(COINS_995, 500000);
				player.getInventory().add(562, 500);
				player.getInventory().add(558, 1000);
				player.getInventory().add(554, 10000);
				player.getInventory().add(557, 10000);
				player.getInventory().add(555, 10000);
				player.getInventory().add(556, 10000);
				player.getInventory().add(884, 10000);
				player.getInventory().add(ItemID.STAFF_OF_AIR, 1);
				player.getInventory().add(6108, 1);
				player.getInventory().add(6107, 1);
				player.getInventory().add(6109, 1);
				player.getInventory().add(841, 1);
				player.getInventory().add(1095, 1);
				player.getInventory().add(1129, 1);
				player.getInventory().add(1167, 1);
				player.getInventory().add(12810, 1);
				player.getInventory().add(12811, 1);
				player.getInventory().add(12812, 1);
				player.getInventory().add(1323, 1);
				player.getInventory().add(1067, 1);
				player.getInventory().add(1115, 1);
				player.getInventory().add(1153, 1);
				player.getInventory().add(new Item(ItemID.LOBSTER + 1, 300));
				break;
			case HARDCORE_IRONMAN:
				player.getInventory().add(COINS_995, 500000);
				player.getInventory().add(562, 500);
				player.getInventory().add(558, 1000);
				player.getInventory().add(554, 10000);
				player.getInventory().add(557, 10000);
				player.getInventory().add(555, 10000);
				player.getInventory().add(556, 10000);
				player.getInventory().add(884, 10000);
				player.getInventory().add(ItemID.STAFF_OF_AIR, 1);
				player.getInventory().add(6108, 1);
				player.getInventory().add(6107, 1);
				player.getInventory().add(6109, 1);
				player.getInventory().add(841, 1);
				player.getInventory().add(1095, 1);
				player.getInventory().add(1129, 1);
				player.getInventory().add(1167, 1);
				player.getInventory().add(20792, 1);
				player.getInventory().add(20794, 1);
				player.getInventory().add(20796, 1);
				player.getInventory().add(1323, 1);
				player.getInventory().add(1067, 1);
				player.getInventory().add(1115, 1);
				player.getInventory().add(1153, 1);
				player.getInventory().add(new Item(ItemID.LOBSTER + 1, 300));
				break;
			case ULTIMATE_IRONMAN:
				player.getInventory().add(COINS_995, 500000);
				player.getInventory().add(562, 500);
				player.getInventory().add(558, 1000);
				player.getInventory().add(554, 10000);
				player.getInventory().add(557, 10000);
				player.getInventory().add(555, 10000);
				player.getInventory().add(556, 10000);
				player.getInventory().add(884, 10000);
				player.getInventory().add(ItemID.STAFF_OF_AIR, 1);
				player.getInventory().add(6108, 1);
				player.getInventory().add(6107, 1);
				player.getInventory().add(6109, 1);
				player.getInventory().add(841, 1);
				player.getInventory().add(1095, 1);
				player.getInventory().add(1129, 1);
				player.getInventory().add(1167, 1);
				player.getInventory().add(12813, 1);
				player.getInventory().add(12814, 1);
				player.getInventory().add(12815, 1);
				player.getInventory().add(1323, 1);
				player.getInventory().add(1067, 1);
				player.getInventory().add(1115, 1);
				player.getInventory().add(1153, 1);
				player.getInventory().add(new Item(ItemID.LOBSTER + 1, 300));
				break;
			case GROUP_IRONMAN:
				player.getInventory().add(COINS_995, 500000);
				player.getInventory().add(562, 500);
				player.getInventory().add(558, 1000);
				player.getInventory().add(554, 10000);
				player.getInventory().add(557, 10000);
				player.getInventory().add(555, 10000);
				player.getInventory().add(556, 10000);
				player.getInventory().add(884, 10000);
				player.getInventory().add(ItemID.STAFF_OF_AIR, 1);
				player.getInventory().add(6108, 1);
				player.getInventory().add(6107, 1);
				player.getInventory().add(6109, 1);
				player.getInventory().add(841, 1);
				player.getInventory().add(1095, 1);
				player.getInventory().add(1129, 1);
				player.getInventory().add(1167, 1);
				player.getInventory().add(26156, 1);
				player.getInventory().add(26158, 1);
				player.getInventory().add(26166, 1);
				player.getInventory().add(1323, 1);
				player.getInventory().add(1067, 1);
				player.getInventory().add(1115, 1);
				player.getInventory().add(1153, 1);
				player.getInventory().add(new Item(ItemID.LOBSTER + 1, 300));
				break;
			case HARDCORE_GROUP_IRONMAN:
				player.getInventory().add(COINS_995, 500000);
				player.getInventory().add(562, 500);
				player.getInventory().add(558, 1000);
				player.getInventory().add(554, 10000);
				player.getInventory().add(557, 10000);
				player.getInventory().add(555, 10000);
				player.getInventory().add(556, 10000);
				player.getInventory().add(884, 10000);
				player.getInventory().add(ItemID.STAFF_OF_AIR, 1);
				player.getInventory().add(6108, 1);
				player.getInventory().add(6107, 1);
				player.getInventory().add(6109, 1);
				player.getInventory().add(841, 1);
				player.getInventory().add(1095, 1);
				player.getInventory().add(1129, 1);
				player.getInventory().add(1167, 1);
				player.getInventory().add(26170, 1);
				player.getInventory().add(26172, 1);
				player.getInventory().add(26180, 1);
				player.getInventory().add(1323, 1);
				player.getInventory().add(1067, 1);
				player.getInventory().add(1115, 1);
				player.getInventory().add(1153, 1);
				player.getInventory().add(new Item(ItemID.LOBSTER + 1, 300));
				break;
			case STANDARD:
				// Per-IP claim limit for this (and the PVP_MODE kit) is enforced by the caller
				// in continueTutorial(), before this method is ever invoked for STANDARD mode.
				player.getInventory().add(COINS_995, 500000);
				player.getInventory().add(562, 500);
				player.getInventory().add(558, 1000);
				player.getInventory().add(554, 10000);
				player.getInventory().add(557, 10000);
				player.getInventory().add(555, 10000);
				player.getInventory().add(556, 10000);
				player.getInventory().add(884, 10000);
				player.getInventory().add(ItemID.STAFF_OF_AIR, 1);
				player.getInventory().add(6108, 1);
				player.getInventory().add(6107, 1);
				player.getInventory().add(6109, 1);
				player.getInventory().add(841, 1);
				player.getInventory().add(1095, 1);
				player.getInventory().add(1129, 1);
				player.getInventory().add(1167, 1);
				player.getInventory().add(1067, 1);
				player.getInventory().add(1115, 1);
				player.getInventory().add(1153, 1);
				player.getInventory().add(1323, 1);
				recordClaim(player.getIp());
				break;
		}
		// a mystery box (2026-11-06), last so the gear gets the inventory slots first; the bank if it's full
		player.getInventory().addOrSendToBank(6199, 1);
	}

	private static NPC find(Player player, int id) {
		for (NPC n : player.localNpcs()) {
			if (n.getId() == id)
				return n;
		}
		throw new IllegalArgumentException();
	}

	private static void setDrag(Player player) {
		player.dialogue(
				new OptionsDialogue("What drag setting would you like to use?",
						new Option("5 (OSRS) (2007) Drag", () -> setDrag(player, 5)),
						new Option("10 (Pre-EoC) (2011) Drag", () -> setDrag(player, 10))));
	}

	private static void setDrag(Player player, int drag) {
		player.dragSetting = drag;
	}

	private static void tutorial(Player player) {
		ecoTutorial(player);
	}

	/**
	 * PVP_MODE's starter kit -- equips a PK-ready loadout immediately (whip+defender rather
	 * than the 2h dharok's greataxe, which is carried in the inventory instead so both options
	 * are available) plus the rest of the requested gear/supplies in the inventory.
	 */
	private static void givePvpModeStarter(Player player) {
		// 2026-10-20 bug report: the kit (Dharok's, whip, AGS, Karil's) was handed to a level-1 account that couldn't wear
		// any of it -- PvP mode starts with 99 combat; players can lower stats from the stats tab (TabStats.handleStat)
		for (StatType type : new StatType[]{StatType.Attack, StatType.Defence, StatType.Strength, StatType.Hitpoints,
				StatType.Ranged, StatType.Prayer, StatType.Magic})
			player.getStats().set(type, 99);
		player.getCombat().updateLevel();
		player.getEquipment().set(io.ruin.model.item.containers.Equipment.SLOT_WEAPON, new Item(ItemID.ABYSSAL_WHIP));
		player.getEquipment().set(io.ruin.model.item.containers.Equipment.SLOT_SHIELD, new Item(ItemID.DRAGON_DEFENDER));
		player.getEquipment().set(io.ruin.model.item.containers.Equipment.SLOT_HAT, new Item(ItemID.DHAROKS_HELM));
		player.getEquipment().set(io.ruin.model.item.containers.Equipment.SLOT_CHEST, new Item(ItemID.DHAROKS_PLATEBODY));
		player.getEquipment().set(io.ruin.model.item.containers.Equipment.SLOT_LEGS, new Item(ItemID.DHAROKS_PLATELEGS));
		player.getEquipment().set(io.ruin.model.item.containers.Equipment.SLOT_FEET, new Item(ItemID.DRAGON_BOOTS));

		player.getInventory().add(ItemID.ARMADYL_GODSWORD, 1);
		player.getInventory().add(ItemID.FIRE_CAPE, 1);
		player.getInventory().add(ItemID.DHAROKS_GREATAXE, 1);
		player.getInventory().add(3145, 100); // Cooked karambwan (noted) -- 3144's own def points noted_id here
		player.getInventory().add(12696, 20); // Super combat potion(4), noted -- 12695's own def points noted_id here
		player.getInventory().add(ItemID.BERSERKER_RING, 1);
		player.getInventory().add(ItemID.KARILS_LEATHERSKIRT, 1);
		player.getInventory().add(ItemID.KARILS_LEATHERTOP, 1);
		player.getInventory().add(ItemID.KARILS_COIF, 1);
		player.getInventory().add(ItemID.KARILS_CROSSBOW, 1);
		player.getInventory().add(19625, 15); // Home teleport

		player.getEquipment().sendUpdates();
		player.getInventory().sendUpdates();
	}

}

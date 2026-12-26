package io.ruin.network.incoming.handlers.command;

import com.google.gson.reflect.TypeToken;
import discord.webhooks.logs.VotingHook;
import io.ruin.api.utils.BCrypt;
import io.ruin.api.utils.NumberUtils;
import io.ruin.Server;
import io.ruin.cache.Color;
import io.ruin.model.VoteHandler;
import io.ruin.model.World;
import io.ruin.model.activities.DonationBossHandler;
import io.ruin.model.activities.VoteBossHandler;
import io.ruin.model.activities.VorathHandler;
import io.ruin.model.activities.IcyEventBossHandler;
import io.ruin.model.activities.bosses.instancetoken.InstanceManager;
import io.ruin.model.activities.bosses.instancetoken.InstanceMaps;
import io.ruin.model.activities.dailytasks.DailyTasksInterface;
import io.ruin.model.activities.newcomertasks.NewcomerTasks;
import io.ruin.model.activities.tempevents.summerevent.SummerBossesInterface;
import io.ruin.model.activities.tempevents.summerevent.SummerEvent;
import io.ruin.model.content.HomeHandler;
import io.ruin.model.content.RefSystem;
import io.ruin.model.content.referral.ReferralCommand;
import io.ruin.model.content.combatachievements.CombatAchievement;
import io.ruin.model.content.combatachievements.CombatAchievements;
import io.ruin.model.entity.npc.actions.edgeville.EmblemTrader;
import io.ruin.model.entity.npc.actions.edgeville.VoteGambler;
import io.ruin.model.entity.player.DonatorBonus;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.player.PlayerGroup;
import io.ruin.model.entity.player.SecondaryGroup;
import io.ruin.model.entity.player.Title;
import io.ruin.model.inter.Interface;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.dialogue.MessageDialogue;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.handlers.ServerTeleports;
import io.ruin.model.inter.questtab.main.Achievements;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.Item;
import io.ruin.model.item.actions.impl.pet.Pet;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Position;
import io.ruin.model.map.Tile;
import io.ruin.model.object.owned.impl.DwarfCannon;
import io.ruin.model.skills.events.ShootingStars;
import io.ruin.model.skills.magic.spells.modern.ModernTeleport;
import io.ruin.model.skills.slayer.SlayerUnlock;
import io.ruin.model.activities.pkbots.ZelusBotManager;
import io.ruin.model.var.VarPlayerRepository;
import io.ruin.process.event.EventWorker;
import io.ruin.services.Loggers;
import io.ruin.services.Punishment;
import io.ruin.services.http.models.store.DonationCommandHandler;
import io.ruin.utility.BadWords;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import static io.ruin.network.incoming.handlers.command.CommandHandler.*;

public class CommandHandlerRegular {

	public static boolean handle(Player player, String query, String command, String[] args) {
		if (player.jailerName != null) { // If player is in jail
			player.sendMessage("You cannot use commands while in jail.");
			return true;
		}

		switch (command) {

			// "::presets"/"::preset" (PresetsMenu, DMMPVP-style fixed Zerker/Melee/Pure kits)
			// retired -- replaced by the new GearLoadouts system (::loadouts/::gearloadouts/::kits).

			// Donator+/staff shortcut to the teleport menu (interface 851) -- no coordinate input,
			// unlike the owner-only ::tele command in CommandHandlerManager/CommandHandlerCommunityAdmin.
			case "tp":
			case "t":
			case "teleport": {
				if (!player.isDonator() && !player.isStaff()) {
					player.sendMessage("This command is for donators and staff only.");
					return true;
				}
				// same gate as the minimap Teleports orb (TeleportNexus.openAnywhere)
				// Every click handler for interface 851 (TeleInterface.register(), see
				// h.actions[22..114]) is wired to the persistent per-player instance
				// player.teleportInterface, not a fresh object -- constructing a new
				// TeleInterface() here (as this did before) left that persistent
				// instance's item container uninitialized (init() never ran on it),
				// so every destination click threw an uncaught NPE in
				// ItemContainerG.clear() before teleportCheck() ever ran, silently
				// eating every selection. Confirmed live: this is why ::t/::teleport
				// opened the interface fine but no destination could ever be selected.
				player.teleportInterface.open(player);
				return true;
			}

			// Instant-open bank shortcut -- mod+ staff or Gold Donator+ (2026-11-06, was Legendary+).
			case "b":
			case "bank":
			case "openbank": {
				if (!player.isModerator()) {
					// a remote bank is a way out for items: never in the Wilderness/PvP (bank the loot mid-fight) or inside
					// an activity that blocks teleports (raid/Gauntlet/Five Seals supplies banked and kept, fake containers)
					if (player.wildernessLevel > 0 || player.pvpAttackZone) {
						player.sendMessage("You can't use ::bank in the Wilderness or PvP areas.");
						return true;
					}
					if (player.teleportListener != null && !player.teleportListener.allow(player)) {
						player.sendMessage("You can't use ::bank here.");
						return true;
					}
				}
				if (!player.isModerator() && !player.getSecondaryGroup().equalToOrGreaterThan(SecondaryGroup.GOLD_DONATOR)) {
					// Bond of the Sovereign Monarch T4+ Pocket Bank: every 10 minutes outside the Wilderness.
					if (player.getBondTier(io.ruin.model.content.bonds.BondType.UTILITY) < 4) {
						player.sendMessage("This command is for Gold Donators and above, and staff.");
						return true;
					}
					String denied = io.ruin.model.content.bonds.BondPerks.usePocketBank(player);
					if (denied != null) {
						player.sendMessage(denied);
						return true;
					}
				}
				player.getBank().open();
				return true;
			}

			case "pointshops": {
				player.getPacketSender().sendString(891, 14, "PKP Shop");
				player.setShopIdentifier(13);
				io.ruin.model.inter.handlers.shopinterface.CustomShopInterface2.handleEnteringShop(player,
						io.ruin.model.inter.handlers.shopinterface.CustomShop2.PKP_SHOP);
				io.ruin.model.inter.handlers.shopinterface.CustomShopInterface2.open(player,
						io.ruin.model.inter.handlers.shopinterface.CustomShop2.getItemsFromShop(player));
				return true;
			}

			case "sbp":
			case "scorepoints": {
				io.ruin.model.activities.scoreboard.ScoreboardExchange.sendBalance(player);
				return true;
			}

			case "points": {
				// Every point type that is actually awarded in game (checked 2026-10-18), grouped. Legacy / seasonal
				// balances (loyalty, bounty, boss, appreciation, wilderness, wilderness slayer, snowballs) are never
				// awarded any more: they show only when this player still holds some, so no old balance is hidden.
				List<String> lines = new LinkedList<>();
				java.util.function.BiConsumer<String, Long> row = (name, amount) -> lines.add("<col=ff981f><shad=000000>"
						+ name + ":</shad></col> <col=ffffff><shad=000000>" + NumberUtils.formatNumber(amount) + "</shad></col>");
				java.util.function.Consumer<String> heading = title -> {
					if (!lines.isEmpty())
						lines.add("");
					lines.add("<col=ffc35a><shad=000000><u>" + title + "</u></shad></col>");
				};
				heading.accept("Store & Account");
				row.accept("Donator points", (long) player.getDonatorPoints());
				row.accept("Vote points", (long) player.getVotePoints());
				row.accept("Karn points", (long) player.getReasonPoints());
				row.accept("Achievement points", (long) player.getAchievementPoints());
				heading.accept("Combat");
				row.accept("PK points", (long) player.getPKPoints());
				row.accept("PvM points", (long) io.ruin.model.shop.Currency.PVM_POINTS.currencyHandler.getCurrencyCount(player));
				row.accept("Slayer points", (long) io.ruin.model.var.VarPlayerRepository.SLAYER_POINTS.get(player));
				row.accept("Rivals points", player.rivalsPoints);
				row.accept("Tournament points", (long) io.ruin.model.shop.Currency.TOURNAMENT_POINTS.currencyHandler.getCurrencyCount(player));
				row.accept("Score points", (long) player.scorePoints);
				heading.accept("Activities");
				row.accept("Daily task points", (long) io.ruin.model.shop.Currency.TASK_POINTS.currencyHandler.getCurrencyCount(player));
				row.accept("Pest Control points", (long) io.ruin.model.shop.Currency.PEST_CONTROL_POINTS.currencyHandler.getCurrencyCount(player));
				row.accept("Wintertodt points", (long) io.ruin.model.shop.Currency.WINTERTODT_POINTS.currencyHandler.getCurrencyCount(player));
				row.accept("Mage Arena points", (long) io.ruin.model.shop.Currency.MAGE_ARENA_POINTS.currencyHandler.getCurrencyCount(player));
				heading.accept("Progression");
				row.accept("Perk points", (long) player.perkPoints);
				row.accept("Soul Points (Soulbound)", player.soulWeapon == null ? 0L : (long) player.soulWeapon.availableSoulPoints);
				io.ruin.model.shop.Currency[] legacy = {io.ruin.model.shop.Currency.LOYALTY, io.ruin.model.shop.Currency.BH_POINTS,
						io.ruin.model.shop.Currency.BOSS_POINTS, io.ruin.model.shop.Currency.APPRECIATION_POINTS,
						io.ruin.model.shop.Currency.WILDERNESS_POINTS, io.ruin.model.shop.Currency.WILDERNESS_SLAYER_POINTS,
						io.ruin.model.shop.Currency.SNOWBALL_POINTS};
				boolean legacyHeading = false;
				for (io.ruin.model.shop.Currency c : legacy) {
					int amount = c.currencyHandler.getCurrencyCount(player);
					if (amount <= 0)
						continue;
					if (!legacyHeading) {
						heading.accept("Older balances");
						legacyHeading = true;
					}
					String name = c.currencyHandler.pluralName();
					row.accept(Character.toUpperCase(name.charAt(0)) + name.substring(1), (long) amount);
				}
				player.sendScroll("Your Points", lines.toArray(new String[0]));
				return true;
			}

			case "gamble":
			case "gamblezone":
			case "gambling":
			case "casino": {
				// 2026-11-29: the Karn Casino island (500 total level + 2 hours played; CasinoZone)
				io.ruin.model.activities.casino.CasinoZone.travelIn(player);
				return true;
			}

			// Zelus Custom Loadout System (::loadouts/::ql/::depositall) retired -- replaced by
			// the new GearLoadouts system (see core.reason.module.GearLoadoutsModule, which
			// already intercepts "loadouts"/"gearloadouts"/"kits" earlier in the command
			// pipeline via CommandHandler's hooks.handle() check, so those cases here were
			// already dead code). ZelusLoadoutInterface/ZelusLoadoutManager left in place,
			// unreferenced, in case any saved player data needs a one-off migration later.

			// ::pvpmode now opens the current GearLoadouts system (same interface as
			// ::loadouts/::gearloadouts/::kits and the devouring forge), not the old
			// PvpPresetInterface -- that legacy preset picker was only ever reachable
			// through this command, and GearLoadouts replaced it as the live system.
			// ::pvpmode off is left calling the OLD PvpPresetManager deactivation path
			// deliberately: it still tracks real state (PHANTOM_KEY rental gear, death
			// handling) for anyone who has an active old-style preset loaded, and
			// removing their only way to cleanly exit that would strand their gear.
			case "pvpmode": {
				if (args.length >= 1 && args[0].equalsIgnoreCase("off")) {
					io.ruin.model.content.pvppreset.PvpPresetManager.deactivate(player, true);
				} else if (!player.isPvpMode() && !player.isOwner()) {
					player.sendMessage("You must be in PvP mode to use gear loadouts.");
				} else {
					io.ruin.model.content.gearloadouts.GearLoadoutInterface.open(player);
				}
				return true;
			}

			// Despawn active PK bots
			case "despawnbots":
			case "killbots": {
				ZelusBotManager.despawnForPlayer(player);
				return true;
			}

			case "profanity": {
				var toggle = args.length == 1 ? args[0] : "";
				switch (toggle) {
					case "off":
						VarPlayerRepository.PROFANITY_FILTER.set(player, 1);
						player.sendMessage("Profanity filter is now disabled.");
						break;
					case "on":
						VarPlayerRepository.PROFANITY_FILTER.set(player, 0);
						player.sendMessage("Profanity filter is now enabled.");
						break;
					default:
						player.sendMessage("Usage: ::profanity off/on");
						break;
				}
				return true;
			}

			case "discord": {
				player.openUrl(World.type.getWorldName() + " Discord", "https://discord.gg/sVrcatBdyG");
				return true;
			}

			case "ticket": {
				player.openUrl(World.type.getWorldName() + " Discord",
						"https://discord.gg/sVrcatBdyG");
				return true;
			}
			case "araxxor": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.ARAXXOR;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}
			case "scurrius": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.SCURRIUS;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}
			case "petperks": {
				io.ruin.model.item.actions.impl.pet.perk.PetPerkHandler.openInterface(player);
				return true;
			}
			case "cindermaw": {
				teleportDangerous(player, 3361, 4326, 3);
				return true;
			}
			//case "deals": {
			//	player.openUrl(World.type.getWorldName() + " Discord",
			//			"https://ptb.discord.com/channels/1150539550561681508/1188203513973579836");
			//	return true;
			//}

			case "toa": {
				teleport(player, 3355, 9119, 0);
				return true;
			}

			// The Fractured Archive (Raid 4): the lobby, just south of the raid entry barrier
			case "leaveraid":
			case "forfeit": {
				io.ruin.model.activities.raids.tfa.Raid4.confirmForfeit(player);
				return true;
			}

			case "alliancelog":
			case "tfalog": {
				io.ruin.model.activities.raids.tfa.Raid4Stats.open(player);
				return true;
			}

			case "r4":
			case "tfa":
			case "archive": { // (::raid4 is the admin test command)
				teleport(player, io.ruin.model.activities.raids.tfa.Raid4Ids.LOBBY_RETURN_X,
						io.ruin.model.activities.raids.tfa.Raid4Ids.LOBBY_RETURN_Y, 0);
				return true;
			}

			case "giants": {
				teleport(player, 1417, 3590, 0);
				return true;
			}

			case "sourhog": {
				teleport(player, 3159, 9712, 0);
				return true;
			}

			case "isleofsouls", "ios": {
				teleport(player, 2314, 2919, 0);
				return true;
			}

			case "grimy": {
				teleport(player, 1511, 9716, 0);
				return true;
			}

			case "donated":
			case "claim":
				DonationCommandHandler.handleClaim(player);
				return true;
			case "db", "donboss": {
				teleport(player, DonationBossHandler.teleportPosition);
				if (player.pet != null && player.familiarNPC != null) {
					Pet.pickup(player, player.familiarNPC, player.pet, true);
				}
				return true;
			}

			case "vb", "voteboss": {
				teleport(player, VoteBossHandler.teleportPosition);
				if (player.pet != null && player.familiarNPC != null) {
					Pet.pickup(player, player.familiarNPC, player.pet, true);
				}
				return true;
			}

			case "pandora", "vor", "vorath": {
				if (VorathHandler.boss == null) {
					String wait = VorathHandler.timeUntilNext();
					player.sendMessage(wait == null
							? "Pandora is about to burst out of its chest -- try again in a moment!"
							: "Pandora, the Enigma Keeper is sealed in its chest. It returns in about " + wait + ".");
					return true;
				}
				teleport(player, VorathHandler.teleportPosition);
				if (player.pet != null && player.familiarNPC != null) {
					Pet.pickup(player, player.familiarNPC, player.pet, true);
				}
				return true;
			}

			case "icy", "icyboss": {
				if (IcyEventBossHandler.teleportPosition == null) {
					player.sendMessage("The Icy Event Boss is currently unavailable.");
					return true;
				}
				teleport(player, IcyEventBossHandler.teleportPosition);
				if (player.pet != null && player.familiarNPC != null) {
					Pet.pickup(player, player.familiarNPC, player.pet, true);
				}
				return true;
			}

			case "raffle":
			case "lotterytimer":
			case "voteraffle":
			case "votelottery":
				Set<String> entries = VoteGambler.getEntries();
				List<VoteGambler.Winner> unclaimedRewards = VoteGambler.getUnclaimedRewards();
				long timeUntilRaffle;

				if (VoteGambler.isFirstRaffle()) {
					// Consider the time until the first raffle
					timeUntilRaffle = entries.isEmpty() ? 0
							: 12 * 60 * 60 * 1000
									- (System.currentTimeMillis() - VoteGambler.getEntryStartTime(entries.iterator().next()));
				} else {
					// Consider the time until the next raffle
					timeUntilRaffle = entries.isEmpty() ? 12 * 60 * 60 * 1000 : VoteGambler.calculateTimeUntilNextDrawing();
				}

				if (entries.isEmpty()) {
					player.sendMessage("There are currently no entries in the vote raffle. Enter now!");
				} else if (timeUntilRaffle > 0) {
					long hours = timeUntilRaffle / (60 * 60 * 1000);
					long minutes = (timeUntilRaffle % (60 * 60 * 1000)) / (60 * 1000);
					long seconds = (timeUntilRaffle % (60 * 1000)) / 1000;

					if (VoteGambler.isFirstRaffle()) {
						player.sendMessage("Time until the raffle: " + hours + "h " + minutes + "m " + seconds + "s");
					} else {
						player.sendMessage("Time until the next raffle: " + hours + "h " + minutes + "m " + seconds + "s");
					}
				} else {
					player.sendMessage("Time until next vote raffle: 0h 0m 0s");
				}
				return true;

			case "scrolls":
			case "timers":
			case "scrolltimers":
			case "scrolltime":

				if (player.getBrewImmunityRemaining() > 1)
					player.sendMessage("You currently have " + player.getBrewImmunityRemaining() / 100
							+ " minutes left on your Brew Immunity timer.");
				if (player.getDoubleExpRemaining() > 1)
					player.sendMessage(
							"You currently have " + player.getDoubleExpRemaining() / 100 + " minutes left on your Double exp timer.");
				if (player.getDoubleDropsRemaining() > 1)
					player.sendMessage("You currently have " + player.getDoubleDropsRemaining() / 100
							+ " minutes left on your Double drops timer.");
				if (player.getDamageBoostRemaining() > 1)
					player.sendMessage("You currently have " + player.getDamageBoostRemaining() / 100
							+ " minutes left on your Damage boost timer.");
				if (player.getDamageReductionBoostRemaining() > 1)
					player.sendMessage("You currently have " + player.getDamageReductionBoostRemaining() / 100
							+ " minutes left on your Damage reduction boost timer.");
				if (player.getPrayerBoostBonusRemaining() > 1)
					player.sendMessage("You currently have " + player.getPrayerBoostBonusRemaining() / 100
							+ " minutes left on your Prayer drain reduction timer.");
				if (player.getDropRateBoostRemaining() > 1)
					player.sendMessage("You currently have " + player.getDropRateBoostRemaining() / 100
							+ " minutes left on your 5% Drop rate boost timer.");
				if (player.getPetBoostRemaining() > 1)
					player.sendMessage(
							"You currently have " + player.petDropBonusTimeLeft / 100 + " minutes left on your Pet boost timer.");
				if (player.getBrewImmunityRemaining() <= 1 && player.getDoubleExpRemaining() <= 1
						&& player.getDoubleDropsRemaining() <= 1 && player.getDamageBoostRemaining() <= 1
						&& player.getDamageReductionBoostRemaining() <= 1 && player.getPrayerBoostBonusRemaining() <= 1
						&& player.getDropRateBoostRemaining() <= 1 && player.getPetBoostRemaining() <= 1) {
					player.sendMessage("You currently have no scroll timers active.");
				}
				return true;

			case "voted":
			case "claimvote":
			case "claimed":
				EventWorker.submitHttpGetRequest("voting/claim/" + player.getName(), s -> {
					var type = new TypeToken<List<String>>() {
					}.getType();

					// Each entry is one server-verified claimed vote (see the website's
					// /api/vote/callback/{site} + /voting/claim/{username} endpoints).
					List<String> claimedVotes = s.getResponseObject(type);
					if (claimedVotes.isEmpty()) {
						player.sendMessage("<col=000080>You haven't voted yet! Type <col=800000>::vote<col=000080> to vote for "
								+ "Karn and earn rewards -- come back and use <col=800000>::claimvote<col=000080> once you have.");
						return;
					}

					// Points are per-site (not a flat per-vote amount), plus the usual
					// donator bonus added once per claim, plus a raffle ticket for
					// voting on both sites -- all handled by the shared grant method
					// (also used by ::forcevoteclaim for manual restitution) so both
					// paths apply the exact same per-site dedup and reward logic.
					VoteHandler.grantClaimedVotes(player, claimedVotes);
//					VotingWebhook.sendVoted(player);

					var dto = new JSONObject()
						.put("player", player.getName())
						.put("vote_streak", player.voteStreak)
						.put("hwid", player.hwid);
					//VotingHook.sendVoted(dto);

				}, f -> {
					player.sendMessage("You have no votes to claim, please try again later.");
				});
				return true;

			case "help":
			case "commands": {
				// the Zelus Command Codex (interface 1177): every player command by category, click to use, search
				io.ruin.model.inter.handlers.CommandCodex.open(player);
				return true;
			}

			case "presets": {
				/* Opens the bank first so GearPresetInterface's real entry point (which requires
				 * isVisibleInterface(BANK)) initializes and refreshes properly. */
				player.getBank().open();
				player.getGearPresetInterface().open(player);
				return true;
			}

			case "task":
			case "slayertask": {
				player.sendMessage("Your current slayer task is to kill " + VarPlayerRepository.SLAYER_TASK_AMOUNT.get(player)
						+ " " + SlayerUnlock.taskName(player, VarPlayerRepository.SLAYER_TASK.get(player)) + "s.");
				return true;
			}

			case "bosstask":
			case "bossslayertask": {
				player.sendMessage(
						"Your current boss task is to kill " + player.currentBossSlayerAmount + " " + player.bossSlayerName + "s.");
				return true;
			}

			case "instances": {
				List<String> text = new LinkedList<>();
				List<String> instances = new LinkedList<>();

				InstanceManager.instances.forEach((k, v) -> instances.add(k + " - " + v));
				text.add("<col=ff0000><shad=0000000>Instances Active:</col></shad> " + instances.size() + "");
				if (instances.isEmpty())
					text.add("None active!");
				else
					text.addAll(instances);
				player.sendScroll("Instances Active", text.toArray(new String[0]));
				return true;
			}

			case "raid":
			case "raids":
			case "enterraid":
			case "enterraids":
			case "raidstest":
			case "cox":
				teleport(player, 1254, 3558, 0);
				return true;

			case "clear":
			case "empty": {
				if (player.wildernessLevel > 0) {
					player.sendMessage("You cannot clear your inventory in the wilderness.");
					return true;
				}
				player.dialogue(
						new MessageDialogue("Warning! This removes all items from your inventory"),
						new OptionsDialogue("Are you sure you wish to preform this action?",
								new Option("Yes", () -> player.getInventory().clear()),
								new Option("No", () -> player.sendFilteredMessage("You did not empty your inventory."))));
				return true;
			}
			/*
			 * Teleport commands
			 */
			// case "gim": {
			// return true;
			// }

			case "edge": {
				teleport(player, 3085, 3492, 0);
				return true;
			}

			case "draco": {
				teleport(player, 3340, 3348, 0);
				return true;
			}

			case "claimdonortablet": {
				if (player.isDonator()) {
					if (player.getInventory().hasId(30611) || player.getBank().hasId(30611)) {
						player.sendMessage("You already have a donator teleport tablet.");
						return true;
					}
					if (player.getInventory().isFull()) {
						player.sendMessage("You need a free inventory slot to claim your tablet.");
						return true;
					}
					player.getInventory().add(new Item(30611, 1));
					player.sendMessage("You have claimed your unlimited use donator teleport tablet.");
				}
				return true;
			}

			case "itemstats":
			case "stats": {
				io.ruin.model.inter.handlers.ItemStatsViewer.search(player);
				return true;
			}
			case "upgrade": {
				player.dialogue(new io.ruin.model.inter.dialogue.OptionsDialogue("Which upgrade system would you like to open?",
					new io.ruin.model.inter.utils.Option("Item Upgrade", () -> player.getUpgradeSystemInterface().open(player)),
					new io.ruin.model.inter.utils.Option("Wilderness Upgrade", () -> io.ruin.model.content.wildernessforge.WildernessForge.open(player))));
				return true;
			}
			case "votestreak":
			case "dailyvote": {
				player.getDailyVote().open();
				return true;
			}
			case "loginstreak":
			case "dailylogin": {
				player.getDailyLogin().open();
				return true;
			}
			case "funpk": {
				player.getMovement().teleport(3329, 4751, 0);
				return true;
			}
			case "blackjack21": {
				// 2026-11-29: blackjack is played at the Karn Casino's tables (casino rules apply); ::casino goes to the island
				io.ruin.model.activities.casino.CasinoZone.openBlackjack(player);
				return true;
			}
			case "scoreboard":
			case "scores": {
				io.ruin.model.activities.scoreboard.Scoreboard.open(player);
				return true;
			}
			case "lottery":
			case "lotto": {
				io.ruin.model.activities.lottery.Lottery.open(player);
				return true;
			}
			case "deals":
			case "donatordeals": {
				io.ruin.model.content.donatordeals.DonatorDeals.open(player);
				return true;
			}
			case "capeforge": {
				io.ruin.model.content.capeforge.CapeForge.open(player);
				return true;
			}
			case "hotspot": {
				// 2026-11-29: the hotspot rotates every 30 min now -- say where it is and when it moves
				io.ruin.model.activities.wilderness.Hotspot hs = io.ruin.model.activities.wilderness.Hotspot.ACTIVE;
				long mins = Math.max(1, (io.ruin.model.activities.wilderness.Hotspot.nextMoveAt - System.currentTimeMillis()) / 60_000L);
				player.sendMessage("<col=ff4500>Wilderness hotspot: " + hs.name + "</col> (double PK points) -- moves in " + mins + " min."
					+ (World.doublePkp || io.ruin.model.activities.wilderness.PkRewards.weekendActive ? " <col=ff4500>Double PKP is also active!</col>" : ""));
				io.ruin.model.activities.wilderness.EdgevillePvpRewards.open(player);
				return true;
			}
			case "pvprewards":
			case "edgepvp":
			case "bhrewards": {
				io.ruin.model.activities.wilderness.EdgevillePvpRewards.open(player);
				return true;
			}
			case "title":
			case "titles": {
				io.ruin.model.content.loyaltytitles.LoyaltyTitleInterface.open(player);
				return true;
			}
			case "sigils": {
				io.ruin.model.content.sigils.SigilManager.openSigilList(player);
				return true;
			}
			case "casinoseed": {
				if (args.length < 1) {
					player.sendMessage("Usage: ::casinoseed <value>");
					return true;
				}
				io.ruin.model.content.casino.CasinoBlackjackInterface.setClientSeed(player, args[0]);
				return true;
			}
			case "globalboss":
			case "gb": {
				teleport(player, io.ruin.model.activities.bosses.EventBossArea.TELEPORT);
				return true;
			}
			case "reclaimcannon": {
				if (World.isLive() && Duration.between(Server.bootedAt, Instant.now()).getSeconds() < 600) {
					player.sendMessage("Workers are currently starting, try again later.");
					return true;
				}
				if (!player.getInventory().hasFreeSlots(DwarfCannon.CANNON_PARTS.length)) {
					player.sendMessage("You need " + DwarfCannon.CANNON_PARTS.length + " free inventory spaces to reclaim a cannon.");
					return true;
				}
				World.claimLostCannon(player.getName(), (reclaim) -> {
					if (reclaim) {
						Instant now = Instant.now();
						player.lastCannonClaimInEpoch = now.getEpochSecond();
						player.getInventory().addOrDrop(DwarfCannon.BARRELS, 1);
						player.getInventory().addOrDrop(DwarfCannon.STAND, 1);
						player.getInventory().addOrDrop(DwarfCannon.BASE, 1);
						player.getInventory().addOrDrop(DwarfCannon.FURNACE, 1);
						player.sendMessage("You have reclaimed your cannon!");
					} else {
						player.sendMessage("You don't have a cannon to reclaim!");
					}
				});
				return true;
			}

			case "explock": {
				player.experienceLock = !player.experienceLock;
				player.sendMessage("Your experience has been " + (player.experienceLock ? "locked" : "unlocked") + ".");
				return true;
			}

			case "spring",
					"summer",
					"fall",
					"karn": {
				String code;
				if (player.playTime / (24 * 3600) < 1)
					code = "newplayer";
				else
					code = "returning";
				RefSystem.claimReferral(player, code);
				io.ruin.model.content.codex.ZelusTask.AWAKENING_IN_ZELUS.step(player, io.ruin.model.content.codex.ZelusTask.STEP_KIT);
				return true;
			}

			// Refer-a-friend: links this account to an existing player's referral. Reward is
			// milestone-gated, see ReferralSystem. "ref" used to be the promo-code claim above
			// (see RefSystem) - that's retired, "ref" is now just an alias for "referfriend".
			case "referfriend",
					"invite",
					"refer",
					"ref": {
				return ReferralCommand.handle(player, args);
			}
			case "referrals",
					"referral": {
				io.ruin.model.content.referral.ReferralInterface.open(player);
				return true;
			}

			case "cas": {
				player.getCombatAchievementInterface().open(player);
				return true;
			}
			case "cacompletedtest": {
				List<CombatAchievements> easy = player.combatAchievementsList.stream()
					.filter(achievement ->
						achievement.getCombatAchievement().getTier() == CombatAchievement.Tier.EASY &&
							player.combatAchievementStore.getOrDefault(achievement.ordinal(), false)
					).toList();
				List<CombatAchievements> medium = player.combatAchievementsList.stream()
					.filter(achievement ->
						achievement.getCombatAchievement().getTier() == CombatAchievement.Tier.MEDIUM &&
							player.combatAchievementStore.getOrDefault(achievement.ordinal(), false)
					).toList();
				List<CombatAchievements> hard = player.combatAchievementsList.stream()
					.filter(achievement ->
						achievement.getCombatAchievement().getTier() == CombatAchievement.Tier.HARD &&
							player.combatAchievementStore.getOrDefault(achievement.ordinal(), false)
					).toList();
				List<CombatAchievements> elite = player.combatAchievementsList.stream()
					.filter(achievement ->
						achievement.getCombatAchievement().getTier() == CombatAchievement.Tier.ELITE &&
							player.combatAchievementStore.getOrDefault(achievement.ordinal(), false)
					).toList();
				List<CombatAchievements> master = player.combatAchievementsList.stream()
					.filter(achievement ->
						achievement.getCombatAchievement().getTier() == CombatAchievement.Tier.MASTER &&
							player.combatAchievementStore.getOrDefault(achievement.ordinal(), false)
					).toList();
				List<CombatAchievements> grandmaster = player.combatAchievementsList.stream()
					.filter(achievement ->
						achievement.getCombatAchievement().getTier() == CombatAchievement.Tier.GRANDMASTER &&
							player.combatAchievementStore.getOrDefault(achievement.ordinal(), false)
					).toList();



				player.sendMessage("Easy combat achievements completed: " + easy.size());
				player.sendMessage("Medium combat achievements completed: " + medium.size());
				player.sendMessage("Hard combat achievements completed: " + hard.size());
				player.sendMessage("Elite combat achievements completed: " + elite.size());
				player.sendMessage("Master combat achievements completed: " + master.size());
				player.sendMessage("Grandmaster combat achievements completed: " + grandmaster.size());
				return true;
			}
			case "sb":
			case "summerboss": {
				SummerEvent.teleportToBoss(player);
				return true;
			}
			case "home": {
				teleportHome(player, 3087, 3496, 0);
				return true;
			}
			case "pit":
			case "tournament":
			case "tournaments": {
				io.ruin.model.activities.tournament.TournamentHub.open(player);
				return true;
			}

			case "ab":
			case "activebosses": {
				SummerBossesInterface s = new SummerBossesInterface();
				s.open(player);
				return true;
			}
			case "balanceelemental": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.BALANCE_ELEMENTAL;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}

			case "armouredzombies": {
				teleport(player, new Position(3558, 9778, 0));
				return true;
			}

			case "brine":
			case "brineratcavern":
			case "brinerats": {
				teleport(player, new Position(2717, 10133, 0));
				return true;
			}

			case "monkeys": {
				teleport(player, new Position(2758, 9183, 0));
				return true;
			}

			case "star": {
				if (ShootingStars.ACTIVE == null) {
					player.sendMessage("There is current not an active star to teleport to.");
					return true;
				}
				Position pos = null;
				Position starPosition = ShootingStars.ACTIVE.starSpawn;
				Bounds starBounds = new Bounds(starPosition.getX() - 5, starPosition.getY() - 5, starPosition.getX() + 5,
						starPosition.getY() + 5, starPosition.getZ());
				while (pos == null) {
					Position teleportPosition = starBounds.randomPosition();
					if (Tile.get(teleportPosition, true) != null && Tile.get(teleportPosition, true).clipping == 0)
						pos = teleportPosition;
				}
				if (ShootingStars.ACTIVE != null)
					teleport(player, pos);
				return true;
			}

			case "breakvials": {
				player.breakVials = !player.breakVials;
				player.sendMessage("You have " + (player.breakVials ? "enabled" : "disabled") + " vial breaking.");
				return true;
			}

			case "slayer": {
				teleport(player, new Position(3104, 3490, 0));
				return true;
			}

			case "arg":
			case "argentavis": {
				teleport(player, 2143, 5526, 3);
				return true;
			}

			case "ophidia": {
				player.dialogue(new OptionsDialogue("Which Ophidia's Lair would you like to enter?",
						new Option("Global Ophidia's Lair", () -> {
							Position teleportPosition = new Position(3149, 4658, 0);
							teleport(player, teleportPosition);
						}),
						new Option("Instanced Ophidia's Lair", () -> {
							player.getInstanceTokenInterface().selectedBoss = InstanceMaps.OPHIDIA;
							player.getInstanceTokenInterface().startInstance(player, true);
						})));
				return true;
			}

			case "pm":
			case "muspah":
			case "phantommuspah": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.PHANTOM_MUSPAH;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}

			case "lev":
			case "levi":
			case "leviathan": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.LEVIATHAN;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}
			case "solheredit": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.SOL_HEREDIT;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}
			case "duke": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.DUKE;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}
			case "vard":
			case "vardorvis": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.VARDORVIS;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}

			case "whisp":
			case "whisperer": {
				player.getInstanceTokenInterface().selectedBoss = InstanceMaps.WHISPERER;
				player.getInstanceTokenInterface().startInstance(player, true);
				return true;
			}

			case "crazyarch": {
				teleportDangerous(player, 2978, 3702, 0);
				return true;
			}

			case "newcomer": {
				player.getNewcomerTaskInterface().openInterface(player);
				return true;
			}

			case "welcome": {
				io.ruin.model.content.welcome.WelcomeScreen.open(player);
				return true;
			}
			case "afk":
			case "afkzone":
			case "afkskilling": {
				io.ruin.model.activities.afk.AfkZone.command(player);
				return true;
			}
			case "fiveseals":
			case "seals": {
				io.ruin.model.activities.fiveseals.FiveSeals.command(player, args);
				return true;
			}
			case "battlepass":
			case "bp": {
				io.ruin.model.content.battlepass.BattlePass.open(player);
				return true;
			}
			case "bis":
			case "bestinslot": {
				io.ruin.model.content.bestinslot.BestInSlot.open(player);
				return true;
			}

			case "dailytasks":
			case "dailytask":
			case "dailies":
			case "dailys": {
				DailyTasksInterface dailyTasksInterface = new DailyTasksInterface();
				dailyTasksInterface.open(player);
				return true;
			}

			case "blackchins": {
				teleportDangerous(player, 3146, 3771, 0);
				return true;
			}

			case "elders": {
				teleportDangerous(player, 3236, 3633, 0);
				return true;
			}

			case "kbd": {
				teleportDangerous(player, 3069, 10255, 0);
				return true;
			}

			case "gauntlet": {
				teleport(player, ServerTeleports.THE_GAUNTLET.getTeleportPos());
				return true;
			}

			case "scorpia": {
				teleportDangerous(player, 3233, 3949, 0);
				return true;
			}

			case "pin": {
				io.ruin.model.entity.player.SecurityPin.prompt(player);
				return true;
			}

			case "changesecuritypin": {
				// a player held for their PIN (new device) must not be able to set a new one and "verify" with it, and
				// changing an existing PIN needs the current one
				if (io.ruin.model.entity.player.SecurityPin.isHeld(player)) {
					player.sendMessage("Enter your current security PIN first (::pin).");
					return true;
				}
				if (player.securityPin != 0) {
					player.integerInput("Enter your CURRENT security pin:", current -> {
						if (current != player.securityPin) {
							player.sendMessage("That's not your current security pin.");
							return;
						}
						io.ruin.model.entity.player.SecurityPin.CreateSecurityPin(player);
					});
					return true;
				}
				io.ruin.model.entity.player.SecurityPin.CreateSecurityPin(player);
				return true;
			}

			case "venenatis":
			case "ven": {
				teleportDangerous(player, 3320, 3795, 0);
				return true;
			}

			case "cal":
			case "callisto": {
				teleportDangerous(player, 3293, 3848, 0);
				return true;
			}

			case "shops": {
				teleport(player, 3089, 3507, 0); // user 2026-11-14: the shops hall
				return true;
			}

			case "mining": {
				teleport(player, 3043, 9740, 0);
				return true;
			}

			case "slay": {
				teleport(player, 3104, 3489, 0);
				return true;
			}

			case "edgepk": {
				teleport(player, 3088, 3523, 0);
				return true;
			}

			case "ld": {
				teleportDangerous(player, 3204, 3844, 0);
				return true;
			}

			case "vetion":
			case "vet": {
				teleportDangerous(player, 3223, 3789, 0);
				return true;
			}

			case "rogues": {
				teleportDangerous(player, 3286, 3922, 0);
				return true;
			}

			case "gdz": {
				teleportDangerous(player, 3292, 3886, 0);
				return true;
			}
			case "vorkath": {
				teleport(player, ServerTeleports.VORKATH.getTeleportPos());
				return true;
			}

			case "corp": {
				teleport(player, ServerTeleports.CORP.getTeleportPos());
				return true;
			}

			case "kq": {
				teleport(player, ServerTeleports.KQ.getTeleportPos());
				return true;
			}

			case "dks": {
				teleport(player, ServerTeleports.DKS.getTeleportPos());
				return true;
			}

			case "kraken": {
				teleport(player, ServerTeleports.KRAKEN.getTeleportPos());
				return true;
			}

			case "hydra": {
				teleport(player, ServerTeleports.HYDRA.getTeleportPos());
				return true;
			}

			case "cerberus":
			case "cerb": {
				teleport(player, ServerTeleports.CERBERUS.getTeleportPos());
				return true;
			}

			case "giantmole":
			case "rockon-homestead":
			case "mole": {
				teleport(player, ServerTeleports.GIANT_MOLE.getTeleportPos());
				return true;
			}

			case "skotizo": {
				teleport(player, ServerTeleports.SKOTIZO.getTeleportPos());
				return true;
			}

			case "demonics":
			case "demonicgorillas": {
				teleport(player, ServerTeleports.DEMONIC_GORILLA.getTeleportPos());
				return true;
			}

			case "nex": {
				teleport(player, ServerTeleports.NEX.getTeleportPos());
				return true;
			}

			case "nm":
			case "nightmare": {
				teleport(player, ServerTeleports.NIGHTMARE.getTeleportPos());
				return true;
			}

			case "wcguild": {
				teleport(player, ServerTeleports.WOODCUTTING_GUILD.getTeleportPos());
				return true;
			}

			case "seers": {
				teleport(player, ServerTeleports.SEERS.getTeleportPos());
				return true;
			}

			case "hardwoodgrove": {
				teleport(player, ServerTeleports.HARDWOOD_GROVE.getTeleportPos());
				return true;
			}

			case "abyss": {
				teleport(player, ServerTeleports.ABYSS.getTeleportPos());
				return true;
			}

			case "zmi": {
				teleport(player, ServerTeleports.ZMI.getTeleportPos());
				return true;
			}

			case "perk":
			case "perks": {
				teleport(player, 3116, 3487, 0);
				return true;
			}

			case "astrals": {
				teleport(player, 2156, 3864, 0);
				return true;
			}

			case "bloods": {
				teleport(player, 1719, 3828, 0);
				return true;
			}

			case "miningguild": {
				teleport(player, ServerTeleports.MINING_GUILD.getTeleportPos());
				return true;
			}

			case "mlm":
			case "motherloadmine": {
				teleport(player, ServerTeleports.MOTHERLOAD_MINE.getTeleportPos());
				return true;
			}

			case "amethyst": {
				teleport(player, ServerTeleports.AMETHYST_MINE.getTeleportPos());
				return true;
			}

			case "puropuro": {
				player.puropuroTravelledCounter++;
				if (player.puropuroTravelledCounter == Achievements.MIGHT_NEED_A_JAR_OR_TWO.getCompletionAmount())
					player.sendMessage("<col=000080>You have completed the achievement: <col=800000>"
							+ Achievements.MIGHT_NEED_A_JAR_OR_TWO.getAchievementName());
				teleport(player, ServerTeleports.PURO_PURO.getTeleportPos());
				return true;
			}

			case "ardy":
			case "ardougne": {
				teleport(player, ServerTeleports.ARDOUGNE.getTeleportPos());
				return true;
			}

			case "varrock": {
				teleport(player, ServerTeleports.VARROCK.getTeleportPos());
				return true;
			}

			case "prif":
			case "priff":
			case "prifddinas": {
				teleport(player, ServerTeleports.PRIFDDINAS.getTeleportPos());
				return true;
			}

			case "falador":
			case "fally": {
				teleport(player, ServerTeleports.FALADOR.getTeleportPos());
				return true;
			}

			case "lumbridge":
			case "lumby": {
				teleport(player, ServerTeleports.LUMBRIDGE.getTeleportPos());
				return true;
			}

			case "taverley": {
				teleport(player, ServerTeleports.TAVERLEY_DUNGEON.getTeleportPos());
				return true;
			}

			case "canifis": {
				teleport(player, ServerTeleports.CANIFIS.getTeleportPos());
				return true;
			}

			case "catherby": {
				teleport(player, ServerTeleports.CATHERBY_ALLOTMENT.getTeleportPos());
				return true;
			}

			case "pollnivneach": {
				teleport(player, ServerTeleports.POLLNIVNEACH.getTeleportPos());
				return true;
			}

			case "relleka": {
				teleport(player, ServerTeleports.RELLEKA.getTeleportPos());
				return true;
			}

			case "draynor": {
				teleport(player, ServerTeleports.DRAYNOR.getTeleportPos());
				return true;
			}

			case "alkharid": {
				teleport(player, ServerTeleports.AL_KHARID.getTeleportPos());
				return true;
			}

			case "gnomestronghold":
			case "stronghold": {
				teleport(player, ServerTeleports.GNOME_STRONGHOLD.getTeleportPos());
				return true;
			}

			case "tavdung": {
				teleport(player, ServerTeleports.TAVERLEY_DUNGEON.getTeleportPos());
				return true;
			}

			case "slayertower": {
				teleport(player, ServerTeleports.SLAYER_TOWER.getTeleportPos());
				return true;
			}

			case "strongholdcave": {
				teleport(player, ServerTeleports.STRONGHOLD_CAVE.getTeleportPos());
				return true;
			}

			case "catacombs": {
				teleport(player, ServerTeleports.KOUREND_CATACOMBS.getTeleportPos());
				return true;
			}

			case "fremslayer": {
				teleport(player, ServerTeleports.FREMENNIK_SLAYER_CAVE.getTeleportPos());
				return true;
			}

			case "mountkaruulm": {
				teleport(player, ServerTeleports.MOUNT_KARUULM.getTeleportPos());
				return true;
			}

			case "ancientcavern": {
				teleport(player, ServerTeleports.ANCIENT_CAVERN.getTeleportPos());
				return true;
			}

			case "fossilwyverns": {
				teleport(player, ServerTeleports.FOSSIL_ISLAND_WYVERN_CAVE.getTeleportPos());
				return true;
			}

			case "brimdung": {
				teleport(player, ServerTeleports.BRIMHAVEN_DUNGEON.getTeleportPos());
				return true;
			}

			case "darkbeasts": {
				teleport(player, ServerTeleports.DARK_BEAST.getTeleportPos());
				return true;
			}

			case "lumdung": {
				teleport(player, ServerTeleports.LUMMY_DUNGEON.getTeleportPos());
				return true;
			}

			case "ardydung": {
				teleport(player, ServerTeleports.ARDY_DUNGEON.getTeleportPos());
				return true;
			}

			case "lithkren": {
				teleport(player, ServerTeleports.LITHKREN.getTeleportPos());
				return true;
			}

			case "rockcrabs": {
				teleport(player, ServerTeleports.ROCK_CRABS.getTeleportPos());
				return true;
			}

			case "sanctum": {
				// the Sanctum hub (ToB Bloat room, 2026-10-16) -- see io.ruin.model.activities.bosses.sanctum.Sanctum
				io.ruin.model.activities.bosses.sanctum.Sanctum.teleportToHub(player);
				return true;
			}

			case "train":
			case "sandcrabs": {
				player.clanChatSpeeches++;
				if (player.clanChatSpeeches == 1)
					player.sendMessage("<col=000080>You have completed the newcomer task: <col=800000>"
							+ NewcomerTasks.MISSING_HOME.getFormattedName() + "!");

				// ::train -> the custom training area (region 10835, 2026-10-15); ::sandcrabs still goes to Sand Crabs
				teleport(player, command.equals("train") ? new Position(2707, 5348, 0) : ServerTeleports.SAND_CRABS.getTeleportPos());
				return true;
			}

			case "ammonitecrabs": {
				teleport(player, ServerTeleports.AMMONITE_CRABS.getTeleportPos());
				return true;
			}

			case "yaks": {
				teleport(player, ServerTeleports.YAKS.getTeleportPos());
				return true;
			}

			case "catalysts": {
				teleport(player, ServerTeleports.CATALYSTS.getTeleportPos());
				return true;
			}

			case "chickens": {
				teleport(player, ServerTeleports.CHICKENS.getTeleportPos());
				return true;
			}

			case "chaosdruids": {
				teleport(player, ServerTeleports.CHAOS_DRUID.getTeleportPos());
				return true;
			}

			case "experiments": {
				teleport(player, ServerTeleports.EXPERIMENTS.getTeleportPos());
				return true;
			}

			case "shamans": {
				teleport(player, ServerTeleports.SHAMANS.getTeleportPos());
				return true;
			}

			case "vyrewatches": {
				teleport(player, ServerTeleports.VYREWATCH_SENTINELS.getTeleportPos());
				return true;
			}

			case "birdhouse": {
				teleport(player, ServerTeleports.BIRDHOUSES.getTeleportPos());
				return true;
			}

			case "farmingguild": {
				teleport(player, ServerTeleports.FARMING_GUILD.getTeleportPos());
				return true;
			}

			case "smokedevil": {
				teleport(player, ServerTeleports.SMOKE_DEVIL.getTeleportPos());
				return true;
			}

			case "sire": {
				teleport(player, ServerTeleports.SIRE.getTeleportPos());
				return true;
			}

			case "zulrah": {
				teleport(player, ServerTeleports.ZULRAH.getTeleportPos());
				return true;
			}

			case "gwd":
			case "godwars": {
				teleport(player, 2882, 5311, 2);
				return true;
			}

			case "tob": {
				teleport(player, 3670, 3219, 0);
				return true;
			}

			case "cluearea":
			case "openclues": {
				teleport(player, 2649, 3159, 0);
				return true;
			}

			case "galvek": {
				player.dialogue(new OptionsDialogue("Which Galvek Lair would you like to enter?",
						new Option("Global Galvek Lair", () -> {
							ModernTeleport.teleport(player, ServerTeleports.GALVEK.getTeleportPos());
						}),
						new Option("Instanced Galvek Lair", () -> {
							player.getInstanceTokenInterface().selectedBoss = InstanceMaps.GALVEK;
							player.getInstanceTokenInterface().startInstance(player, true);
						})));
				return true;
			}

			case "warriorsguild": {
				teleport(player, ServerTeleports.WARRIORS_GUILD.getTeleportPos());
				return true;
			}

			case "barrows": {
				teleport(player, ServerTeleports.BARROWS.getTeleportPos());
				return true;
			}

			case "fightcaves": {
				teleport(player, ServerTeleports.FIGHT_CAVES.getTeleportPos());
				return true;
			}

			case "lunar": {
				teleport(player, ServerTeleports.LUNAR_ISLE.getTeleportPos());
				return true;
			}

			case "mosleharmless": {
				teleport(player, ServerTeleports.MOS_LE_HARMLESS.getTeleportPos());
				return true;
			}

			case "burthorpe": {
				teleport(player, ServerTeleports.BURTHORPE.getTeleportPos());
				return true;
			}

			case "shilo": {
				teleport(player, ServerTeleports.SHILO_VILLAGE.getTeleportPos());
				return true;
			}

			case "yanille": {
				teleport(player, ServerTeleports.YANILLE.getTeleportPos());
				return true;
			}

			case "portsarim": {
				teleport(player, ServerTeleports.PORT_SARIM.getTeleportPos());
				return true;
			}

			case "brimhaven": {
				teleport(player, ServerTeleports.BRIMHAVEN.getTeleportPos());
				return true;
			}

			case "apeatoll": {
				teleport(player, ServerTeleports.APE_ATOLL.getTeleportPos());
				return true;
			}

			case "inferno": {
				teleport(player, ServerTeleports.INFERNO.getTeleportPos());
				return true;
			}

			case "pestcontrol": {
				teleport(player, ServerTeleports.PEST_CONTROL.getTeleportPos());
				return true;
			}

			case "malakar": {
				teleport(player, DonationBossHandler.malakarTeleportPosition);
				return true;
			}

			case "wt":
			case "wintertodt": {
				teleport(player, ServerTeleports.WINTERTODT.getTeleportPos());
				return true;
			}

			case "tempoross": {
				teleport(player, ServerTeleports.TEMPOROSS.getTeleportPos());
				return true;
			}

			case "chaosele":
			case "ele": {
				teleportDangerous(player, 3262, 3919, 0);
				return true;
			}

			case "bonds":
			case "auras": {
				io.ruin.model.content.bonds.BondInterface.open(player);
				return true;
			}

			case "vaultloot": {
				player.bondVaultRouting = !player.bondVaultRouting;
				player.sendMessage("Bond of the Sovereign Monarch vault routing is now "
						+ (player.bondVaultRouting ? "ON: drops that don't fit your inventory go to your bank." : "OFF: they drop on the ground.")
						+ (player.getBondTier(io.ruin.model.content.bonds.BondType.UTILITY) < 5 ? " (Needs the bond attuned at MAX.)" : ""));
				return true;
			}

			case "jv":
			case "justvisiting": {
				teleport(player, 3296, 9436, 0);
				return true;
			}

			case "yell": {
				boolean shadow = false;
				if (Punishment.isMuted(player)) {
					if (!player.shadowMute) {
						player.sendMessage("You're muted and can't talk.");
						return true;
					}
					shadow = true;
				}
				String message;
				String title = "";
				if (query.length() < 5 || (message = query.substring(5).trim()).isEmpty()) {
					player.sendMessage("You can't yell an empty message.");
					return true;
				}

				message = BadWords.filterBadWords(message);

				io.ruin.model.content.loyaltytitles.LoyaltyTitle equippedLoyaltyTitle =
						io.ruin.model.content.loyaltytitles.LoyaltyTitleManager.getEquipped(player);
				if (equippedLoyaltyTitle != null && equippedLoyaltyTitle.prefix) {
					title = equippedLoyaltyTitle.text;
				} else if (player.titleId != -1 && player.titleId < Title.PRESET_TITLES.length
						&& Title.PRESET_TITLES[player.titleId] != null && Title.PRESET_TITLES[player.titleId].getPrefix() != null) {
					title = player.titleId == 22 ? player.customTitle : Title.PRESET_TITLES[player.titleId].getPrefix();
				}

				long ms = System.currentTimeMillis();
				long delay = player.yellDelay - ms;
				boolean canYell = player.isDonator() || player.isSuperDonator() || player.isEliteDonator()
						|| player.isNobleDonator() || player.isGoldDonator() || player.isPlatinumDonator()
						|| player.isLegendaryDonator() || player.isSupremeDonator() || player.isAdmin() || player.isSupport()
						|| player.isManager() || player.isModerator() || player.hasCommunityManagerTag;
				if (!canYell) {
					player.sendMessage("You must be a donator to yell!");
					return true;
				}
				if (delay > 0) {
					long seconds = delay / 1000L;
					if (seconds <= 1)
						player.sendMessage("You need to wait 1 more second before yelling again.");
					else
						player.sendMessage("You need to wait " + seconds + " more seconds before yelling again.");
					return true;
				}
				boolean bypassFilter = false;
				int delaySeconds = 60;
				if (player.isAdmin() || player.isSupport() || player.isManager() || player.isModerator() || player.hasCommunityManagerTag) {
					bypassFilter = true;
					delaySeconds = 0;
				} else if (player.isDonator()) {
					bypassFilter = false;
					delaySeconds = 0;

				}
				if (player.hasCommunityManagerTag) {
					message = Color.CYAN.wrap(("<shad=000000>") + "<img=1>[CM] " + ("<shad=000000>")
							+ Color.CYAN.wrap(title) + ("<shad=000000>") + Color.CYAN.wrap(player.getName() + ":") + " "
							+ ("<shad=000000>") + Color.CYAN.wrap(message));
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.OWNER)) {
					message = Color.BLACK.wrap("<shad><img=1>[Owner] ") + Color.VIOLET.wrap(title) + "<shad>"
							+ Color.BLACK.wrap(player.getName() + ":") + " " + Color.BLACK.wrap(message);
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.DEVELOPER)) {
					message = Color.DEV_YELL.wrap("<shad><img=80>[Developer] ") + Color.DEV_YELL.wrap(title) + "<shad>"
							+ Color.DEV_YELL.wrap(player.getName() + ":") + " " + Color.DEV_YELL.wrap(message);
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.ADMINISTRATOR)) {
					message = Color.PURPLE.wrap("<shad><img=1>[Head Admin] ") + Color.PURPLE.wrap(title) + "<shad>"
							+ Color.PURPLE.wrap(player.getName() + ":") + " " + Color.PURPLE.wrap(message);
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.COMMUNITY_ADMIN)) {
					message = Color.PURPLE.wrap("<shad><img=1>[Administrator] ") + Color.PURPLE.wrap(title) + "<shad>"
							+ Color.PURPLE.wrap(player.getName() + ":") + " " + Color.PURPLE.wrap(message);
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.HEAD_MODERATOR)) {
					message = Color.CANDY_PINK.wrap(("<shad=000000>") + "<img=0>[Head Mod] " + ("<shad=000000>")
							+ Color.CANDY_PINK.wrap(title) + ("<shad=000000>") + Color.CANDY_PINK.wrap(player.getName() + ":") + " "
							+ ("<shad=000000>") + Color.CANDY_PINK.wrap(message));
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.MODERATOR)) {
					message = Color.MOD_YELL.wrap(("<shad=000000>") + "<img=0>[Moderator] " + ("<shad=000000>")
							+ Color.MOD_YELL.wrap(title) + ("<shad=000000>") + Color.MOD_YELL.wrap(player.getName() + ":") + " "
							+ ("<shad=000000>") + Color.MOD_YELL.wrap(message));
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else if (player.isGroup(PlayerGroup.SUPPORT)) {
					message = Color.COOL_BLUE.wrap("<shad=000000><img=101>[Support] ") + Color.COOL_BLUE.wrap(title)
							+ "<shad=000000>" + Color.COOL_BLUE.wrap(player.getName() + ":") + " " + Color.COOL_BLUE.wrap(message);
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = "<img=97>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = "<img=94>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = "<img=102>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = "<img=95>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = "<img=96>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = "<img=91>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = "<img=98>" + message;
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = "<img=90>" + message;
					}
				} else {
					if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) {
						message = Color.ORANGE2.wrap("<shad><img=97>[Supreme Donator] ") + Color.ORANGE2.wrap(title) + "<shad>"
								+ Color.ORANGE2.wrap(player.getName() + ":") + " " + Color.ORANGE2.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
						message = Color.MAGENTA.wrap("<shad><img=94>[Legendary Donator] ") + Color.MAGENTA.wrap(title) + "<shad>"
								+ Color.MAGENTA.wrap(player.getName() + ":") + " " + Color.MAGENTA.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
						message = Color.ONYX.wrap("<shad><img=102>[Platinum Donator] ") + Color.ONYX.wrap(title) + "<shad>"
								+ Color.ONYX.wrap(player.getName() + ":") + " " + Color.ONYX.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
						message = Color.GOLD2.wrap("<shad><img=95>[Gold Donator] ") + Color.GOLD2.wrap(title) + "<shad>"
								+ Color.GOLD2.wrap(player.getName() + ":") + " " + Color.GOLD2.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
						message = Color.NOBLE.wrap("<shad><img=96>[Noble Donator] ") + Color.NOBLE.wrap(title) + "<shad>"
								+ Color.NOBLE.wrap(player.getName() + ":") + " " + Color.NOBLE.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
						message = Color.GREEN.wrap("<shad><img=91>[Elite Donator] ") + Color.GREEN.wrap(title) + "<shad>"
								+ Color.GREEN.wrap(player.getName() + ":") + " " + Color.GREEN.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
						message = Color.BABY_BLUE.wrap("<shad><img=98>[Super Donator] ") + Color.BABY_BLUE.wrap(title) + "<shad>"
								+ Color.BABY_BLUE.wrap(player.getName() + ":") + " " + Color.BABY_BLUE.wrap(message);
					} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
						message = Color.LIGHT_RED.wrap("<shad><img=90>[Donator] ") + Color.LIGHT_RED.wrap(title) + "<shad>"
								+ Color.LIGHT_RED.wrap(player.getName() + ":") + " " + Color.LIGHT_RED.wrap(message);
					}
				}

				if (player.getGameMode().isIronMan()) {
					if (player.getGameMode().isHardcoreIronman()) {
						message = "<img=10>" + message;
					} else if (player.getGameMode().isUltimateIronman()) {
						message = "<img=3>" + message;
					} else if (player.getGameMode().isGroupIronman()) {
						message = "<img=41>" + message;
					} else if (player.getGameMode().isHardcoreGroupIronman()) {
						message = "<img=42>" + message;
					} else {
						message = "<img=2>" + message;
					}
				}

				player.yellDelay = ms + (delaySeconds * 1000L);
				if (shadow) {
					player.getPacketSender().sendMessage(message, player.getName(), 105);
				}

				for (Player p : World.players()) {
					if (!bypassFilter && p.yellFilter && p.getUserId() != player.getUserId())
						continue;
					p.getPacketSender().sendMessage(message, player.getName(), 105);
				}
				Loggers.logYell(player.getUserId(), player.getName(), player.getIp(), message);
				return true;
			}

			/*
			 * case "gamble" : {
			 * long playtime = player.playTime * Server.tickMs();
			 * long days = TimeUnit.MILLISECONDS.toDays(playtime);
			 * if(days < 7) {
			 * player.sendMessage("You are not experienced enough to gamble.");
			 * return false;
			 * }
			 * teleport(player, 1371, 2529, 1);
			 * return true;
			 * }
			 */

			case "dz":
			case "donatorzone":
			case "donatorszone":
			case "donorzone":
			case "dzone": {
				if (player.isDonator()) {
					teleport(player, 1248, 2604, 2);
					HomeHandler.drinkFromPool(player);
				} else {
					player.sendMessage("You need to be a donator to use the donator zone.");
				}
				return true;
			}

			case "dzd": {
				if (player.isDonator()) {
					teleport(player, 1232, 2567, 2);
					HomeHandler.drinkFromPool(player);
				} else {
					player.sendMessage("You need to be a donator to use the donator zone.");
				}
				return true;
			}

			case "ge": {
				teleport(player, 3162, 3486, 0);
				return true;
			}

			case "volcano": {
				teleportDangerous(player, 3367, 3929, 0);
				return true;
			}

			case "arena":
			case "stake":
			case "duel":
			case "da": {
				teleport(player, 3367, 3265, 0);
				return true;
			}

			case "magebank":
			case "mb": {
				teleport(player, 2539, 4716, 0);
				return true;
			}

			case "revs": {
				teleportDangerous(player, 3127, 3832, 0);
				return true;
			}

			case "easts": {
				teleportDangerous(player, 3364, 3666, 0);
				return true;
			}

			case "wests": {
				teleportDangerous(player, 2983, 3598, 0);
				return true;
			}

			case "50":
			case "50s": {
				teleportDangerous(player, 3314, 3912, 0);
				return true;
			}

			case "44":
			case "44s": {
				teleportDangerous(player, 2972, 3869, 0);
				return true;
			}

			case "chins": {
				teleportDangerous(player, 3129, 3777, 0);
				return true;
			}

			case "graves": {
				teleportDangerous(player, 3143, 3677, 0);
				return true;
			}

			case "lms": {
				teleport(player, 3405, 3178, 0);
				return true;
			}

			case "wraths": {
				teleport(player, 2335, 4828, 0);
				return true;
			}

			case "char": {
				if (!player.getEquipment().isEmpty()) {
					player.dialogue(new MessageDialogue("Please remove what your equipment before doing that."));
					return true;
				}
				player.openInterface(ToplevelComponent.MAINMODAL, Interface.MAKE_OVER_MAGE);
				return true;
			}

			case "wyverns":
			case "wyvern": {
				teleport(player, 3604, 10230, 0);
				return true;
			}

			case "skull": {
				if (!player.getCombat().isDead())
					EmblemTrader.skull(player);
				return true;
			}

			case "staff":
			case "staffonline": {
				List<String> text = new LinkedList<>();
				List<String> admin = new LinkedList<>();
				List<String> admins = new LinkedList<>();
				List<String> mods = new LinkedList<>();
				List<String> slaves = new LinkedList<>();
				World.players().forEach(p -> {
					// TODO: If admin has PMs off, ignore
					if (p.isAdmin())
						admin.add(p.getName());
					else if (p.isManager())
						admins.add(p.getName());
					else if (p.isModerator())
						mods.add(p.getName());
					else if (p.isSupport())
						slaves.add(p.getName());
				});

				text.add("<img=1><col=bbbb00><shad=0000000> Admins</col></shad>");
				if (admin.isEmpty())
					text.add("None online!");
				else
					text.addAll(admin);
				text.add("");

				text.add("<img=1><col=bbbb00><shad=0000000> Community Admins</col></shad>");
				if (admins.isEmpty())
					text.add("None online!");
				else
					text.addAll(admins);
				text.add("");

				text.add("<img=0><col=b2b2b2><shad=0000000> Moderators<col></shad>");
				if (mods.isEmpty())
					text.add("None online!");
				else
					text.addAll(mods);
				text.add("");

				text.add("<img=18><col=5bccc4><shad=0000000> Supports</col></shad>");
				if (slaves.isEmpty())
					text.add("None online!");
				else
					text.addAll(slaves);

				player.sendScroll("Staff Online", text.toArray(new String[0]));
				return true;
			}

			case "perktask": {
				player.getPlayerPerkHandler().sendTaskStatus(player);
				return true;
			}

			case "players":
			case "online": {
				List<String> text = new LinkedList<>();
				List<String> players = new LinkedList<>();
				Iterable<Player> worldPlayers = World.players();
				if (worldPlayers != null) {
					worldPlayers.forEach(p -> {
						String playerName = (p.getName() != null) ? p.getName() : "Unknown Players";
						players.add(playerName);
					});
				}
				text.add("<col=ff0000><shad=0000000>Players Online:</col></shad> " + players.size());

				int maxPlayersToDisplay = 100;
				if (!players.isEmpty()) {
					for (int i = 0; i < Math.min(players.size(), maxPlayersToDisplay); i++) {
						text.add(players.get(i));
					}
				}
				if (players.size() > maxPlayersToDisplay) {
					text.add("...and " + (players.size() - maxPlayersToDisplay) + " more players.");
				}
				try {
					player.sendScroll("Players Online", text.toArray(new String[0]));
				} catch (Exception e) {
					e.printStackTrace();
					player.sendMessage("Error displaying the player list.");
				}
				return true;
			}

			case "rules": {
				player.openUrl(World.type.getWorldName().concat(" Rules"),
						"https://discord.gg/sVrcatBdyG");
				return true;
			}

			case "reasonwiki":
			case "wiki": {
				player.openUrl(World.type.getWorldName() + " Wiki", "https://karnps.com/");
				return true;
			}
			case "vote": {
				// The website's vote page (a client-side React route) only
				// recognises the exact path "/vote" -- there's no "/vote/{username}"
				// sub-route, so appending the username here (as before) silently
				// fell through to the homepage instead. The page collects the
				// player's username itself once they're on it.
				player.openUrl(World.type.getWorldName() + " Vote", "https://karnps.com/vote");
				return true;
			}

			//case "zig": {
				//player.openUrl("PkedByZig", "https://www.youtube.com/@pkedbyzigrsps663");
				//return true;
			//}

			case "highscores":
			case "hiscores": {
				player.openUrl(World.type.getWorldName() + " Hiscores", "https://karnps.com/highscores");
				return true;
			}

			case "donate":
			case "store": {
				player.openUrl(World.type.getWorldName() + " Store", "https://karnps.com/store");
				return true;
			}

			case "changepass": {
				if (query.length() <= command.length() + 1) {
					player.sendMessage("Please use ::changepass newpassword");
					return true;
				}
				String password = query.substring(command.length() + 1);

				if (password.trim().length() < 6) {
					player.sendMessage("Your password must be at least 6 characters long.");
					return true;
				}

				if (password.length() > 20) {
					player.sendMessage("Your password can only be a maximum of 20 characters long.");
					return true;
				}

				player.password = BCrypt.hashpw(password, BCrypt.gensalt());
				player.sendMessage("You have changed your password.");
				return true;
			}

		}
		return false;

	}
}

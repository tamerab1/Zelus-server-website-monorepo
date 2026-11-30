package io.ruin.model.combat;

import io.ruin.HooksV2;
import io.ruin.api.utils.Random;
import io.ruin.api.utils.TimeUtils;
import io.ruin.cache.Color;
import io.ruin.cache.Icon;
import io.ruin.model.World;
import io.ruin.model.activities.tasks.DailyTask;
import io.ruin.model.activities.wilderness.Hotspot;
import io.ruin.model.activities.wilderness.PkRewards;
import io.ruin.model.activities.wilderness.ResourceArea;
import io.ruin.model.activities.wilderness.StaffBounty;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.player.SecondaryGroup;
import io.ruin.model.item.Item;
import io.ruin.model.item.actions.impl.DonatorLamp;
import io.ruin.model.item.actions.impl.WildernessDeadmanKey;
import io.ruin.model.item.actions.impl.boxes.WildernessRewardBox;
import io.ruin.model.map.Bounds;
import io.ruin.model.stat.StatType;
import io.ruin.model.var.VarPlayerRepository;
import io.ruin.services.Loggers;
import io.ruin.services.discord.old.impl.KillingSpreeEmbedMessage;
import io.ruin.services.discord.old.impl.ShutdownEmbedMessage;
import io.ruin.utility.Broadcast;

public class Killer {
	public static final Bounds EDGEVILLE_FARM_SKIP_BOUNDS = new Bounds(3034, 3523, 3125, 3574, 0);

	public static int BASE_BM_REWARD = 50;
	/** Cap on the blood money one kill can pay (a long streak shutdown included). */
	public static int MAX_BM_REWARD = 1_000;

	/**
	 * Extension point for economy/anti-farm modules that need to veto a kill
	 * reward (PKP, BH credit, killer-directed drops) before it's paid out.
	 * A listener signals a veto by setting {@link Verdict#blocked} to true on
	 * the context it receives.
	 */
	public static interface Hook {
		record ValidateKill(Killer killer, Player pKilled, Verdict verdict) implements Hook {
		};
	}

	public static HooksV2<Hook> hooks = new HooksV2<>(Hook.class);

	public static final class Verdict {
		public boolean blocked;
		public String reason;
	}

	public Player player;

	public int damage;

	/** Timestamp (ms) of the first damage this attacker dealt to the current victim. */
	public long firstDamageMs;

	/** Set true when {@link #reward} was vetoed by a {@link Hook.ValidateKill} listener. */
	public boolean rewardBlocked;

	/** Set by PlayerCombat for a PvP Preset death: the victim risked nothing, so the kill pays no blood money. */
	public boolean presetKill;

	/**
	 * Tells the killer why a kill paid nothing (user 2026-11-30: a kill at Ferox paid no PKP and said nothing). The
	 * anti-farm checks stay as they were; only the silence is gone.
	 */
	private void noReward(String why) {
		player.sendMessage(Color.PVP_RED.wrap("No PK points for this kill: " + why));
	}

	/** The player-facing reason for a KillValidationPipeline veto (its reasons are written for the audit log). */
	private static String blockedReason(String reason) {
		if (reason == null)
			return "the kill didn't pass the anti-farm checks.";
		if (reason.contains("HWID"))
			return "you and your victim have played from the same computer.";
		if (reason.contains("IP") || reason.contains("subnet"))
			return "you and your victim are on the same network.";
		if (reason.contains("damage"))
			return "you dealt less than 40% of their hitpoints yourself.";
		if (reason.contains("duration"))
			return "the fight was too short (it must last at least 15 seconds).";
		return "the kill didn't pass the anti-farm checks.";
	}

	public void reward(Player pKilled, boolean bhTarget) {
		Verdict verdict = new Verdict();
		hooks.handle(new Hook.ValidateKill(this, pKilled, verdict));
		if (verdict.blocked) {
			rewardBlocked = true;
			noReward(blockedReason(verdict.reason));
			return;
		}

		/*
		 * Farming checks
		 */
		long ms = System.currentTimeMillis();
		boolean testMode = PkRewards.identityChecksOff(); // ::pktest on a DEV world only
		if (!testMode && player.getIpInt() == pKilled.getIpInt()) { //don't reward bm for killing someone on your same ip
			noReward("you and " + pKilled.getName() + " are on the same network.");
			return;
		}
		// 5-minute repeat-victim cooldown, everywhere: it used to be skipped in EDGEVILLE_FARM_SKIP_BOUNDS (Edge low
		// wilderness), which let two players kill-trade there for unlimited blood money and PK points (2026-10-15)
		boolean logged = player.bmIpLogs.contains(pKilled.getIpInt(), ms, 5L)
			|| player.bmUserLogs.contains(pKilled.getUserId(), ms, 5L);
		player.bmIpLogs.add(pKilled.getIpInt(), ms);
		player.bmUserLogs.add(pKilled.getUserId(), ms);
		if (logged && !testMode) {
			noReward("you killed " + pKilled.getName() + " less than 5 minutes ago.");
			return;
		}


		VarPlayerRepository.SPECIAL_ENERGY.set(player, 1000);

		/*
		 * Increment killer kills & spree.
		 */
		VarPlayerRepository.PVP_KILLS.increment(player, 1);
		io.ruin.model.activities.scoreboard.Scoreboard.onPvpKill(player, pKilled);
		int killerSpree = ++player.currentKillSpree;

		// PK points (2026-11-29, PK Phase 1): by the victim's risk + shutdown + own streak, x donator, x2 hotspot,
		// x2 ::doublepkp / Double PKP Weekend, capped -- see PkRewards. Was a flat 4-10 and ignored ::doublepkp.
		// A rental-preset kill (presetKill) keeps its own flat PRESET_KILL_PKP_REWARD from PvpPresetManager instead.
		if (!presetKill) {
			PkRewards.Payout payout = PkRewards.pkp(player, pKilled, killerSpree, pKilled.currentKillSpree);
			player.updatePKPoints(payout.total);
			player.sendMessage(PkRewards.describe(payout, pKilled, player.getPKPoints()));
		}
		if (killerSpree > player.highestKillSpree)
			player.highestKillSpree = killerSpree;
		if (killerSpree >= 5 && killerSpree % 5 == 0) // website Live Game Feed: milestones only (5, 10, 15, ...)
			io.ruin.services.LiveFeed.push("killstreak", player.getName(), player.getName() + " is on a " + killerSpree + "-kill streak in the Wilderness!");
		if (killerSpree > 1) {
			player.sendMessage("You are currently on a killing spree of " + killerSpree + "!");
			if (killerSpree % 5 == 0 || killerSpree > 15) {
				String spreeMessage = player.getName() + " is on a killing spree of " + killerSpree + ". Kill "
					+ (player.getAppearance().isMale() ? "him" : "her") + " for a bounty reward of " + (BASE_BM_REWARD + bountyValue(killerSpree)) + " Blood money!";
				Broadcast.WORLD.sendPlain(KillingSpree.imgTag(killerSpree) + Color.PVP_RED.tag() + " " + spreeMessage);
				KillingSpreeEmbedMessage.sendDiscordMessage(spreeMessage);
			}
			if (player.getCombat().isSkulled()) //Overheads start at sprees of 2, so this fits here.
				player.getAppearance().setSkullIcon(KillingSpree.overheadId(player));
		}
		/*
		 * Check for shutdown
		 */
		int targetSpree = pKilled.currentKillSpree; //Spree is set to 0 in death method. (After this method)
		if (targetSpree >= 5) {
			String shutdownMessage = KillingSpree.shutdownMessage(player.getName(), pKilled.getName(), targetSpree);
			Broadcast.WORLD.sendPlain(Icon.PK_SWORDS.tag() + " " + Color.PVP_RED.tag() + shutdownMessage);
			ShutdownEmbedMessage.sendDiscordMessage(shutdownMessage);
			if (targetSpree > player.highestShutdown)
				player.highestShutdown = targetSpree;
		}





		/*
		 * Blood money for the kill (only reached past the farming checks above): a base, the killer's own streak, and
		 * the bounty on the victim's streak that the spree broadcast promises, with the donator bonus, capped.
		 */
		int bloodMoney = (int) ((BASE_BM_REWARD + Math.min(100, streakValue(killerSpree)) + bountyValue(targetSpree))
			* donatorBonus(player));
		// x the server's blood money event (World.boostBM: "Blood money drops from player kills are now doubled!")
		if (!presetKill)
			player.rewardBm(pKilled, Math.min(MAX_BM_REWARD, bloodMoney) * Math.max(1, World.bmMultiplier));

		/*
		 * Finally refill their special attack
		 */
		if (player.getPosition().isWithinDistance(pKilled.getPosition(), 32)) {
			// only restore special if they're within a 32 tile radius
			// this was orig being abused to refill special in different places of the world by getting alt accounts low
			// health and then killing them with an alt to receive the special restore
			player.getCombat().restoreSpecial(100);
		}


		/*
		 * Roll for the wilderness reward box
		 */
		int wildernessRewardBox = WildernessRewardBox.rollForDrop(player);
		if (wildernessRewardBox != -1) {
			player.getInventory().addOrDrop(new Item(wildernessRewardBox, 1));
		}

		/*
		 * Roll for a wilderness key which can be exchanged for OSRS gold
		 */
//        if(World.wildernessKeyEvent) {
//            WildernessKey.rollForPlayerKill(player, pKilled);
//        }


		if (player.insideWildernessAgilityCourse) {
			player.getStats().addXp(StatType.Agility, 50000, false);
			player.getInventory().addOrDrop(11849, 10);
			player.sendFilteredMessage("<col=6f0000> You receive 50,000 agility experience and 10 marks of grace for killing a player inside the Agility course.");
		}


		/*
		 * Adjust wilderness elo
		 */
		WildernessRating.adjustEloRatings(pKilled, player);

		/*
		 * Check daily
		 */
		DailyTask.checkPlayerKill(player, pKilled);
	}

	private static double donatorBonus(Player player) {
		if (player.isSecondaryGroup(SecondaryGroup.SUPREME_DONATOR)) { // was missing: the top rank got no bonus (2026-10-15)
			return 1.30;
		} else if (player.isSecondaryGroup(SecondaryGroup.LEGENDARY_DONATOR)) {
			return 1.25;
		} else if (player.isSecondaryGroup(SecondaryGroup.PLATINUM_DONATOR)) {
			return 1.20;
		} else if (player.isSecondaryGroup(SecondaryGroup.GOLD_DONATOR)) {
			return 1.15;
		} else if (player.isSecondaryGroup(SecondaryGroup.NOBLE_DONATOR)) {
			return 1.10;
		} else if (player.isSecondaryGroup(SecondaryGroup.ELITE_DONATOR)) {
			return 1.05;
		} else if (player.isSecondaryGroup(SecondaryGroup.DONATOR)) {
			return 1.00;
		} else if (player.isSecondaryGroup(SecondaryGroup.SUPER_DONATOR)) {
			return 1.00;
		} else {
			return 1.00;
		}
	}

	private static int bountyValue(int spree) {
		return (10 * spree + 50 * (spree / 10));
	}

	private static int streakValue(int spree) {
		return 5 * spree;
	}


}
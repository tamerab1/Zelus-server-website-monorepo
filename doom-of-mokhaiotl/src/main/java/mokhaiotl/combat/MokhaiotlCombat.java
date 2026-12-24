package mokhaiotl.combat;

import core.api.Random;
import io.ruin.model.World;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.map.object.GameObject;
import io.ruin.utility.TickDelay;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import mokhaiotl.combat.attacks.flows.AttackFlow;
import mokhaiotl.combat.attacks.impl.ChargeBlastAttack;
import mokhaiotl.loot.RewardGenerator;
import mokhaiotl.npc.DoomOfMokhaiotl;

import java.util.List;
import java.util.Objects;

import static io.ruin.model.inter.handlers.EquipmentStats.MELEE_STRENGTH;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-29
 */
@Slf4j
public class MokhaiotlCombat extends NPCCombat {

	/**
	 * Animation List
	 * 12405 -> standSeq
	 * 12408 -> Entering Shielded Charge
	 * 12409 -> Shielded standSeq
	 * 12410 -> Shielded ending/breaking free
	 * 12411 -> Standing back after changing
	 * 12412 -> performing an attack... throwing the rocks?
	 * 12413 -> performing an attack... buzzing?
	 * 12414 -> performing a melee stomp
	 * 12415 -> returning from said melee stoping
	 * 12416 -> throwing head up... maybe throwing the rocks?
	 * 12417 -> buried and buzzing
	 * 12418 -> leaving the buried attack/phase
	 * 12419 -> Car Slam
	 * 12420 -> Digging herself into the ground for the burred transformation
	 * 12421 -> buried mode standSeq
	 * 12422 -> Death, orr burying herself into the depth of the dungeon
	 * <p>
	 * Graphics List:
	 * 3384 -> Rock projectile
	 * 3385 -> Blue rock projectile
	 * 3386 -> Rock blowing up
	 * 3387 -> Blue rock blowing up
	 * 3388 - 3403 -> Debris after the rock explodes in the air
	 * 3404 -> Debris
	 * 3412 -> Burrowed charge
	 * 3413 -> Charge Attack full
	 * 3414 -> Shield charge
	 * 3415 -> Eye for burrowed phase
	 * 3416 -> Eye leaving
	 * 3417 -> Shadow of falling larvae
	 * 3427 - 3444 -> Acid splatches
	 * 3445 -> Acid projectile
	 * 3446 -> graphic of the hole spawning in?
	 * 3452 -> Some form of attack... magic?
	 * 3453 -> puff of smoke, moving
	 */
	public static final int NORMAL_ID = 14707;
	public static final int SHIELDED_ID = 14708;
	public static final int BURROWED_ID = 14709;
	/** Set on the player once the Doom of their current delve is dead; required to descend or claim. */
	public static final String CAN_DESCEND_KEY = "MOKHAIOTL_CAN_DESCEND";

	private static final int BURROW_HOLE_ID = 57285;
	private static final int CHARGE_TICKS = 25;
	private static final int ACID_RANGE = 5;

	@Getter
	private final TickDelay shieldedPhaseTimer = new TickDelay();

	private int shieldedTickCounter = 0;

	@Getter @Setter
	private boolean burrowed = false;
	@Getter @Setter
	private boolean charging = false;
	@Getter @Setter
	private boolean shielded = false;

	@Setter
	private Player targetedPlayer;

	private final AttackFlow attackFlow = new AttackFlow();

	@Override
	public void init() {
		// setup the larger health bar
		getNpc().hitsUpdate.hpbarId = 22;
		attackFlow.init();
		// load up hitListeners
		getDoomOfMokhaiotl().hitListener = new HitListener()
			.preDamage(this::preDamage)
			.postDamage(this::postDamage);
	}

	@Override
	public boolean attack() {
		if (targetedPlayer == null && target != null && target.isPlayer())
			targetedPlayer = target.player;
		if (target == null || !target.isPlayer())
			return false;
		return attackFlow.handleAttackFlow(target.player, this);
	}

	/** OSRS attack speed: 6 ticks at delves 1-2, 5 at 3-6 and 4 from delve 7. */
	private int getAttackSpeed() {
		var delveLevel = getDoomOfMokhaiotl().getDelveLevel();
		if (delveLevel <= 2)
			return 6;
		return delveLevel <= 6 ? 5 : 4;
	}

	/** Next-attack delay after a melee punish: 8 ticks at delves 1-2, 7 at 3-6 and 6 from delve 7. */
	private int getPunishDelay() {
		var delveLevel = getDoomOfMokhaiotl().getDelveLevel();
		if (delveLevel <= 2)
			return 8;
		return delveLevel <= 6 ? 7 : 6;
	}

	@Override
	protected void afterAttack() {
		// the json attack_ticks is shared by every Doom instance, so the per-delve speed is applied here
		updateLastAttack(getAttackSpeed());
	}

	public void resetBurrowed() {
		getDoomOfMokhaiotl().animate(12410);
		getDoomOfMokhaiotl().startEvent(event -> {
			event.delay(3);
			getDoomOfMokhaiotl().transformDoom(NORMAL_ID);
			setBurrowed(false);
			attackFlow.onCarPhaseEnded();
			// Remember to unlock!
			getDoomOfMokhaiotl().unlock();
		});
	}

	/**
	 * Acid blood (delve 3+): 2-3 splats per hit (4 at delve 8+) in one random cardinal direction,
	 * up to 5 tiles out from the Doom or under it.
	 */
	private void sprayAcidBlood(Player player) {
		var delveLevel = getDoomOfMokhaiotl().getDelveLevel();
		var splats = delveLevel >= 8 ? 4 : Random.get(2, 3);
		var bounds = getDoomOfMokhaiotl().getBounds();
		var direction = Random.get(3);
		var bossPos = getDoomOfMokhaiotl().getCentrePosition();
		for (int i = 0; i < splats; i++) {
			var along = Random.get(bounds.swX, bounds.neX);
			var across = Random.get(bounds.swY, bounds.neY);
			var targetPosition = switch (direction) {
				case 0 -> Position.of(along, Random.get(bounds.swY, bounds.neY + ACID_RANGE), bossPos.getZ());
				case 1 -> Position.of(along, Random.get(bounds.swY - ACID_RANGE, bounds.neY), bossPos.getZ());
				case 2 -> Position.of(Random.get(bounds.swX, bounds.neX + ACID_RANGE), across, bossPos.getZ());
				default -> Position.of(Random.get(bounds.swX - ACID_RANGE, bounds.neX), across, bossPos.getZ());
			};

			var projectile = new Projectile(3445, 40, 0, 10, 30, 5, 0, 0);
			var delay = projectile.send(getDoomOfMokhaiotl(), targetPosition);
			World.startEvent(World.getTicks(delay), ignored -> {
				if (getNpc().isRemoved())
					return;
				World.sendGraphics(getAcidHitGraphic(), 0, 0, targetPosition);
				var acidPool = GameObject.spawnUnclipped(getAcidObject(), targetPosition, 10, Random.get(0, 3));
				if (Objects.nonNull(player.currentDynamicMap))
					player.currentDynamicMap.addSpawnedObject(acidPool);
			});
		}
	}

	private int getAcidHitGraphic() {
		return Random.get(List.of(3427, 3428, 3429, 3430, 3431, 3432, 3433, 3434, 3435, 3436));
	}

	private int getAcidObject() {
		return Random.get(List.of(57283, 57284));
	}

	private void preDamage(Hit hit) {
		// Melee charge: the Doom prays magic + ranged and only a melee hit interrupts it
		if (getDoomOfMokhaiotl().getId() != SHIELDED_ID)
			return;
		if (hit.attackStyle == null)
			return;
		if (!hit.attackStyle.isMelee()) {
			hit.block();
			return;
		}
		// Melee punish: bonus damage of floor(visible strength bonus / 5)
		if (hit.attacker != null && hit.attacker.isPlayer()) {
			var strengthBonus = hit.attacker.player.getEquipment().bonuses[MELEE_STRENGTH];
			var bonusDamage = strengthBonus / 5;
			if (bonusDamage > 0)
				getNpc().hit(new Hit().fixedDamage(bonusDamage));
		}
		resetShieldedState();
		updateLastAttack(getPunishDelay());
	}

	private void postDamage(Hit hit) {
		// Unlike OSRS, we have no thralls, thus we're only checking if the attacker is a player
		if (hit.attacker instanceof Player p) {
			if (p.getHealthHud().isOpened())
				p.getHealthHud().updateValue(getNpc().getHp());

			if (getDoomOfMokhaiotl().getDelveLevel() >= 3 && getDoomOfMokhaiotl().getId() == NORMAL_ID
				&& hit.damage > 0 && !isDead())
				sprayAcidBlood(p);
		}
	}

	@Override
	public void startDeath(Hit killHit) {
		// two hits can zero the Doom in the same tick: only the first may end the delve
		if (isDead())
			return;
		var player = targetedPlayer;
		if (player == null && killHit != null && killHit.attacker instanceof Player p)
			player = p;
		if (player != null) {
			if (player.delveTimer != null)
				storeBestTime(player, player.delveTimer.stop(player, getBestTime(player)));
			// generate the loot
			player.mokhaiotlRewardItems.addAll(new RewardGenerator().generateLoot(player));
			player.set(CAN_DESCEND_KEY, true);
		}

		var hudPlayer = player;
		World.sendGraphics(3446, 0, 0, getDoomOfMokhaiotl().getCentrePosition());
		World.startEvent(getInfo().death_ticks, ignored -> {
			var hole = GameObject.spawn(BURROW_HOLE_ID, getDoomOfMokhaiotl().getPosition(), 10, 0);
			if (hudPlayer != null && Objects.nonNull(hudPlayer.currentDynamicMap))
				hudPlayer.currentDynamicMap.addSpawnedObject(hole);
		});

		super.startDeath(killHit);
	}

	private long getBestTime(Player player) {
		return switch (getDoomOfMokhaiotl().getDelveLevel()) {
			case 1 -> player.delveOneBestTime;
			case 2 -> player.delveTwoBestTime;
			case 3 -> player.delveThreeBestTime;
			case 4 -> player.delveFourBestTime;
			case 5 -> player.delveFiveBestTime;
			case 6 -> player.delveSixBestTime;
			case 7 -> player.delveSevenBestTime;
			case 8 -> player.delveEightBestTime;
			default -> player.delveBestTime;
		};
	}

	private void storeBestTime(Player player, long bestTime) {
		switch (getDoomOfMokhaiotl().getDelveLevel()) {
			case 1 -> player.delveOneBestTime = bestTime;
			case 2 -> player.delveTwoBestTime = bestTime;
			case 3 -> player.delveThreeBestTime = bestTime;
			case 4 -> player.delveFourBestTime = bestTime;
			case 5 -> player.delveFiveBestTime = bestTime;
			case 6 -> player.delveSixBestTime = bestTime;
			case 7 -> player.delveSevenBestTime = bestTime;
			case 8 -> player.delveEightBestTime = bestTime;
			default -> player.delveBestTime = bestTime;
		}
	}

	public DoomOfMokhaiotl getDoomOfMokhaiotl() {
		return ((DoomOfMokhaiotl) getNpc());
	}

	@Override
	public void process() {
		if (!isDead() && getDoomOfMokhaiotl().getId() == SHIELDED_ID) {
			getNpc().animate(12409);
			getNpc().graphics(3412);
			// if the charge phase is over, reset the state
			if (shieldedPhaseTimer.finished()) {
				resetShieldedState();
				return;
			}
			// update the yellow health bar with the shieldTickCounter
			getNpc().hitsUpdate.add(8, shieldedTickCounter++, CHARGE_TICKS);
			// Charge is at full, blast the Player
			if (shieldedTickCounter >= CHARGE_TICKS) {
				if (targetedPlayer != null && targetedPlayer.isOnline())
					new ChargeBlastAttack().invoke(targetedPlayer, this);
				resetShieldedState();
			}
		}
	}

	private void resetShieldedState() {
		getDoomOfMokhaiotl().animate(12410);
		getDoomOfMokhaiotl().transformDoom(NORMAL_ID);
		getDoomOfMokhaiotl().removeHeadIcon();
		shieldedTickCounter = 0;
		setCharging(false);
	}

	@Override
	public void follow() {}

	@Override
	public boolean allowRespawn() {
		return false;
	}

	@Override
	public int getAggressionRange() {
		return 12;
	}

	@Override
	public int getAttackBoundsRange() {
		return 16;
	}
}

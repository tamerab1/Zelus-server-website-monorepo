package io.ruin.model.activities.bosses.araxxor;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.cache.ItemID;
import io.ruin.model.World;
import io.ruin.model.activities.ActivityTimer;
import io.ruin.model.activities.perktree.Perks;
import io.ruin.model.activities.perktree.perks.SecuringTheBag;
import io.ruin.model.activities.perktree.perks.ThePetHunter;
import io.ruin.model.combat.AttackStyle;
import io.ruin.model.combat.Hit;
import io.ruin.model.combat.HitType;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCAction;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.model.inter.dialogue.YesNoDialogue;
import io.ruin.model.inter.handlers.EquipmentStats;
import io.ruin.model.item.containers.Equipment;
import io.ruin.model.item.Item;
import io.ruin.model.item.actions.impl.pet.Pet;
import io.ruin.model.item.loot.LootItem;
import io.ruin.model.item.loot.LootTable;
import io.ruin.model.map.Direction;
import io.ruin.model.map.Position;
import io.ruin.model.map.Projectile;
import io.ruin.model.map.Tile;
import io.ruin.model.map.ground.GroundItem;
import io.ruin.model.map.object.GameObject;
import io.ruin.model.skills.prayer.Prayer;
import io.ruin.model.stat.StatType;
import io.ruin.utility.Broadcast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Araxxor extends NPCCombat {

	List<Position> venomPools = new ArrayList<>();
	List<GameObject> acidPoolsObjects = new ArrayList<>();
	List<NPC> spiders = new ArrayList<>();
	List<NPC> spiderEggs = new ArrayList<>();
	List<Position> eggSpawns = new ArrayList<>();
	List<GameObject> eggObjects = new ArrayList<>();

	private static final Projectile RANGED_PROJECTILE = new Projectile(1622, 60, 31, 35, 35, 10, 0, 32);
	private static final int RANGED_ANIM = 11484;

	private static final Projectile MAGIC_PROJECTILE = new Projectile(1622, 60, 31, 25, 35, 10, 0, 32);
	private static final int MAGIC_ANIM = 11484;

	private static final Projectile ACID_POOL_PROJECTILE = new Projectile(1481, 25 + 10, 0, 30 + 20, 180 - 30, 0, 55,
			255);
	private static final Projectile ACID_STRIKE_PROJECTILE = new Projectile(1481, 25 + 10, 0, 30 + 20, 180 - 30, 0, 55,
			255);

	/** Enrage threshold as a fraction of max HP (OSRS: below 255 of 1020). */
	private static final double ENRAGE_HP_FRACTION = 0.25;
	private static final int ATTACK_TICKS = 6;
	private static final int ENRAGED_ATTACK_TICKS = 4;

	private static final int MELEE_MAX = 38;
	private static final int MELEE_PROTECTED_MAX = 5;
	private static final int RANGED_MAX = 34;
	private static final int RANGED_PROTECTED_MAX = 18;
	private static final int MAGIC_MAX = 21;
	private static final int MAGIC_PROTECTED_MAX = 10;
	private static final int CLEAVE_MAX = 38;
	private static final int CLEAVE_PROTECTED_MAX = 13;

	boolean enraged = false;

	List<NPC> mirrorbacks = new ArrayList<>();

	/** Egg id of the first egg to hatch; its colour decides the special for the whole fight. */
	int specialEgg = -1;
	private final Map<Player, Integer> ticksOnPool = new HashMap<>();

	@Override
	public void init() {
		eggSpawns.add(0,
				new Position(npc.getPosition().getRegion().baseX + 58, npc.getPosition().getRegion().baseY + 16, 0));
		eggSpawns.add(1,
				new Position(npc.getPosition().getRegion().baseX + 55, npc.getPosition().getRegion().baseY + 12, 0));
		eggSpawns.add(2,
				new Position(npc.getPosition().getRegion().baseX + 45, npc.getPosition().getRegion().baseY + 13, 0));
		eggSpawns.add(3,
				new Position(npc.getPosition().getRegion().baseX + 38, npc.getPosition().getRegion().baseY + 26, 0));
		eggSpawns.add(4,
				new Position(npc.getPosition().getRegion().baseX + 46, npc.getPosition().getRegion().baseY + 33, 0));
		eggSpawns.add(5,
				new Position(npc.getPosition().getRegion().baseX + 54, npc.getPosition().getRegion().baseY + 33, 0));
		eggSpawns.add(6,
				new Position(npc.getPosition().getRegion().baseX + 59, npc.getPosition().getRegion().baseY + 31, 0));
		eggSpawns.add(7,
				new Position(npc.getPosition().getRegion().baseX + 39, npc.getPosition().getRegion().baseY + 19, 0));
		eggSpawns.add(8,
				new Position(npc.getPosition().getRegion().baseX + 41, npc.getPosition().getRegion().baseY + 32, 0));
		spawnEggs();
		npc.getDef().occupyTiles = false;
		npc.hitListener = new HitListener().postDamage(this::postDamage).preDamage(this::redirectToMirrorbacks);
		npc.deathEndListener = (entity, killer, killHit) -> onDeath(killer == null ? null : killer.player);
	}

	/** A living Mirrorback absorbs 20% of the damage Araxxor takes (it reflects half of that itself). */
	private void redirectToMirrorbacks(Hit hit) {
		mirrorbacks.removeIf(m -> m.isRemoved() || m.getHp() < 1);
		if (mirrorbacks.isEmpty() || hit.damage <= 0 || hit.attacker == null || target == null)
			return;
		for (NPC mirrorback : mirrorbacks) {
			if (mirrorback.getPosition().distance(target.getPosition()) >= 7)
				continue;
			int absorbed = hit.damage / 5;
			if (absorbed < 1)
				continue;
			hit.damage -= absorbed;
			mirrorback.hit(new Hit(hit.attacker).fixedDamage(absorbed));
		}
	}

	boolean canAttack = true;

	private void postDamage(Hit hit) {
		if (enraged || npc.getHp() < 1 || npc.getHp() > npc.getMaxHp() * ENRAGE_HP_FRACTION)
			return;
		enraged = true;
		canAttack = false;
		npc.animate(11488);
		npc.getCombat().getStat(StatType.Defence).alter(npc.getCombat().getStat(StatType.Defence).currentLevel + 35);
		npc.getCombat().getStat(StatType.Magic).alter(npc.getCombat().getStat(StatType.Magic).currentLevel + 28);
		npc.getCombat().getStat(StatType.Ranged).alter(npc.getCombat().getStat(StatType.Ranged).currentLevel + 31);
		World.startEvent(e -> {
			e.delay(3);
			canAttack = true;
		});
	}

	/** Attack speed is per fight; never write it into the shared combat info. */
	@Override
	protected void afterAttack() {
		updateLastAttack(enraged ? ENRAGED_ATTACK_TICKS : ATTACK_TICKS);
	}

	@Override
	public void follow() {
		follow(0);
	}

	int standardAttacks = 0;
	boolean specialPending = false;
	boolean timerStarted = false;

	@Override
	public boolean attack() {
		if (npc.getId() == 13669 || npc.isHidden() || !canAttack || !target.isPlayer())
			return false;
		if (!timerStarted) {
			timerStarted = true;
			target.player.araxxorTimer = new ActivityTimer();
		}
		if (specialPending) {
			specialPending = false;
			switch (specialEgg) {
				case RED_EGG -> acidDrip(target.player);
				case WHITE_EGG -> {
					npc.animate(11476);
					acidDisperse(target.player);
				}
				default -> {
					npc.animate(11476);
					fireVenomBall(target.player);
				}
			}
			return true;
		}
		if (enraged && withinDistance(2)) {
			cleaveAttack(target.player);
		} else if (!enraged && withinDistance(1)) {
			meleeAttack();
		} else {
			int magicDefence = target.player.getEquipment().bonuses[EquipmentStats.MAGIC_DEFENCE];
			int rangedDefence = target.player.getEquipment().bonuses[EquipmentStats.RANGE_DEFENCE];
			if (magicDefence > rangedDefence) {
				magicAttack();
			} else {
				rangedAttack();
			}
		}
		// OSRS: first egg hatches after 3 standard attacks, then one every 6; a special follows every 6th.
		standardAttacks++;
		if (standardAttacks == 3 || (standardAttacks > 3 && (standardAttacks - 3) % 6 == 0))
			hatchEgg();
		if (standardAttacks % 6 == 0)
			specialPending = true;
		return true;
	}

	private boolean prays(Prayer prayer) {
		return target.isPlayer() && target.player.getPrayer().isActive(prayer);
	}

	private void meleeAttack() {
		npc.animate(11480);
		int maxHit = prays(Prayer.PROTECT_FROM_MELEE) ? MELEE_PROTECTED_MAX : MELEE_MAX;
		target.hit(new Hit(npc, AttackStyle.SLASH).randDamage(maxHit).ignorePrayer());
	}

	private void rangedAttack() {
		npc.animate(RANGED_ANIM);
		int delay = RANGED_PROJECTILE.send(npc, target);
		int maxHit = prays(Prayer.PROTECT_FROM_MISSILES) ? RANGED_PROTECTED_MAX : RANGED_MAX;
		Hit hit = new Hit(npc, AttackStyle.RANGED)
				.randDamage(maxHit)
				.ignorePrayer()
				.clientDelay(delay);
		hit.postDamage(t -> {
			if (hit.damage > 0 && t.isPlayer())
				t.player.getStats().get(StatType.Defence).drain(0.09);
		});
		target.hit(hit);
	}

	private void magicAttack() {
		npc.animate(MAGIC_ANIM);
		int delay = MAGIC_PROJECTILE.send(npc, target);
		int maxHit = prays(Prayer.PROTECT_FROM_MAGIC) ? MAGIC_PROTECTED_MAX : MAGIC_MAX;
		Hit hit = new Hit(npc, AttackStyle.MAGIC)
				.randDamage(maxHit)
				.ignorePrayer()
				.clientDelay(delay);
		hit.postDamage(t -> {
			if (hit.damage > 0 && t.isPlayer())
				t.player.getStats().get(StatType.Prayer).drain(0.09);
		});
		target.hit(hit);
	}

	private void cleaveAttack(Player player) {
		final Position[] centrePos = {player.getPosition().copy()};

		List<Position> impactPositions = new ArrayList<>();
		npc.animate(11487);
		npc.forceText("Skreee!");
		impactPositions.add(centrePos[0]);
		Direction direction = Direction.getDirection(npc.getCentrePosition(), player.getPosition());
		int deltaX = centrePos[0].getX() - npc.getCentrePosition().getX();
		int deltaY = centrePos[0].getY() - npc.getCentrePosition().getY();

		World.startEvent(e -> {
			if (direction == Direction.NORTH || direction == Direction.SOUTH || (deltaX == 2 && deltaY == 4)
					|| (deltaX == 1 && deltaY == 4)
					|| (deltaX == -1 && deltaY == 4) || (deltaX == -2 && deltaY == -4) || (deltaX == -1 && deltaY == -4)
					|| (deltaX == 1 && deltaY == -4)) {
				impactPositions.add(new Position(centrePos[0].getX() + 1, centrePos[0].getY(), centrePos[0].getZ()));
				impactPositions.add(new Position(centrePos[0].getX() - 1, centrePos[0].getY(), centrePos[0].getZ()));
			} else if (direction == Direction.EAST || direction == Direction.WEST || (deltaX == 4 && deltaY == -2)
					|| (deltaX == 4 && deltaY == -1)
					|| (deltaX == 4 && deltaY == 1) || (deltaX == -4 && deltaY == -3) || (deltaX == -4 && deltaY == 2)
					|| (deltaX == -4 && deltaY == 1)
					|| (deltaX == -4 && deltaY == -1)) {
				impactPositions.add(new Position(centrePos[0].getX(), centrePos[0].getY() + 1, centrePos[0].getZ()));
				impactPositions.add(new Position(centrePos[0].getX(), centrePos[0].getY() - 1, centrePos[0].getZ()));
			} else if (direction == Direction.SOUTH_EAST) {
				centrePos[0] = new Position(npc.getCentrePosition().getX() + 2, npc.getCentrePosition().getY() - 4,
						npc.getPosition().getZ());
				impactPositions.add(centrePos[0]);
			} else if (direction == Direction.SOUTH_WEST) {
				centrePos[0] = new Position(npc.getCentrePosition().getX() - 3, npc.getCentrePosition().getY() - 4,
						npc.getPosition().getZ());
				impactPositions.add(centrePos[0]);
			} else if (direction == Direction.NORTH_EAST) {
				centrePos[0] = new Position(npc.getCentrePosition().getX() + 2, npc.getCentrePosition().getY() + 4,
						npc.getPosition().getZ());
				impactPositions.add(centrePos[0]);
			} else if (direction == Direction.NORTH_WEST) {
				centrePos[0] = new Position(npc.getCentrePosition().getX() + 4, npc.getCentrePosition().getY() + 3,
						npc.getPosition().getZ());
				impactPositions.add(centrePos[0]);
			}
			e.delay(2);
			if (npc.getHp() < 1)
				return;
			impactPositions.forEach(this::addPool);
			for (NPC n : npc.localNpcs()) {
				if (impactPositions.stream().anyMatch(pos -> n.getPosition().distance(pos) < 1))
					n.hit(new Hit().randDamage(CLEAVE_MAX));
			}
			for (Player p : npc.localPlayers()) {
				if (impactPositions.stream().anyMatch(pos -> p.getPosition().distance(pos) < 1)) {
					int maxHit = p.getPrayer().isActive(Prayer.PROTECT_FROM_MELEE) ? CLEAVE_PROTECTED_MAX : CLEAVE_MAX;
					p.hit(new Hit().randDamage(maxHit));
				}
			}
		});
	}

	private void acidDrip(Player player) {
		player.sendMessage(Color.RED.wrap("You have been soaked in venom!"));
		npc.animate(11477);
		World.startEvent(e -> {
			e.setCancelCondition(() -> player == null || npc == null || npc.getHp() < 1 || player.getHp() < 1
					|| player.getPosition().regionId() != npc.getPosition().regionId());
			for (int i = 0; i < 6; i++) {
				e.delay(1);
				addPool(player.getPosition().copy());
			}
		});
	}

	private void acidDisperse(Player player) {
		List<Position> positions = new ArrayList<>();
		for (int x = 0; x < 5; x++) {
			for (int y = 0; y < 5; y++) {
				positions.add(new Position(player.getPosition().getX() + x, player.getPosition().getY() + y,
						player.getPosition().getZ()));
			}
		}
		for (int i = 0; i < 9; i++) {
			Position pos = Random.get(positions);
			positions.remove(pos);
			World.startEvent(e -> {
				int delay = ACID_POOL_PROJECTILE.send(npc, pos.getX(), pos.getY());
				e.delay(World.getTicks(delay) + 1);
				if (npc.getHp() > 0)
					addPool(pos);
			});
		}
	}

	private void onDeath(Player player) {
		clearArena();
		npc.transform(13669);
		if (player != null && player.araxxorTimer != null)
			player.araxxorBestTime = player.araxxorTimer.stop(player, player.araxxorBestTime);
	}

	private void clearArena() {
		acidPoolsObjects.forEach(GameObject::remove);
		acidPoolsObjects.clear();
		venomPools.clear();
		spiders.forEach(NPC::remove);
		spiders.clear();
		eggObjects.forEach(GameObject::remove);
		eggObjects.clear();
		spiderEggs.forEach(NPC::remove);
		spiderEggs.clear();
		mirrorbacks.forEach(NPC::remove);
		mirrorbacks.clear();
		ticksOnPool.clear();
		enraged = false;
	}

	private void addPool(Position pos) {
		if (venomPools.stream().noneMatch(p -> p.equals(pos)))
			venomPools.add(pos);
	}

	@Override
	public void process() {
		// The instance was torn down (player left/logged out): take the spawned eggs, araxytes and pools with us.
		if (npc.getPosition().getRegion().dynamicData == null) {
			clearArena();
			npc.remove();
			return;
		}
		if (npc.isHidden() || npc.getId() == 13669 || npc.getHp() < 1)
			return;
		for (Position pos : venomPools) {
			if (Tile.getObject(54148, pos.getX(), pos.getY(), pos.getZ()) == null) {
				GameObject pool = new GameObject(54148, pos, 10, 0).spawn();
				acidPoolsObjects.add(pool);
			}
		}
		for (Player p : npc.localPlayers()) {
			boolean onPool = venomPools.stream().anyMatch(pos -> p.getPosition().distance(pos) < 1);
			if (!onPool) {
				ticksOnPool.remove(p);
				continue;
			}
			// OSRS: pools start at 4 and hit harder the longer you stand in them.
			int ticks = ticksOnPool.merge(p, 1, Integer::sum);
			p.hit(new Hit(HitType.VENOM).fixedDamage(Math.min(4 + (ticks - 1), 12)));
		}
	}

	final int WHITE_EGG = 13670;
	final int GREEN_EGG = 13674;
	final int RED_EGG = 13672;

	final int GREEN_SPIDER = 13675;
	final int WHITE_SPIDER = 13671;
	final int RED_SPIDER = 13673;

	int getEggFromPattern(int pattern) {
		return switch (pattern) {
			case 0 -> RED_EGG;
			case 1 -> GREEN_EGG;
			case 2 -> WHITE_EGG;
			default -> -1;
		};
	}

	int getSpiderIdFromEgg(int egg) {
		return switch (egg) {
			case GREEN_EGG -> GREEN_SPIDER;
			case WHITE_EGG -> WHITE_SPIDER;
			case RED_EGG -> RED_SPIDER;
			default -> -1;
		};
	}

	private void spawnEggs() {
		int pattern = Random.get(2);
		for (int i = 0; i < 9; i++) {
			if (pattern > 2)
				pattern = 0;
			int egg = getEggFromPattern(pattern);
			if (i == 0)
				specialEgg = egg;
			NPC eggNPC = new NPC(egg).spawn(eggSpawns.get(i));
			eggNPC.getCombat().setAllowRetaliate(false);
			spiderEggs.add(eggNPC);
			pattern++;
		}
	}

	private void hatchEgg() {
		if (spiderEggs.isEmpty())
			return;
		NPC egg = spiderEggs.getFirst();
		// An egg destroyed before hatching uses up its slot; the next one hatches 6 attacks later.
		if (egg.isRemoved() || egg.getHp() < 1) {
			spiderEggs.removeFirst();
			return;
		}
		spiderEggs.getFirst().getCombat().setAllowRetaliate(true);
		spiderEggs.getFirst().transform(spiderEggs.getFirst().getId() + 1);
		spiderEggs.getFirst().animate(11503);
		spiderEggs.getFirst().getCombat().setTarget(target);
		spiders.add(spiderEggs.getFirst());
		if (spiderEggs.getFirst().getId() == WHITE_SPIDER)
			mirrorbacks.add(spiderEggs.getFirst());
		spiderEggs.removeFirst();
	}

	private void fireVenomBall(Player player) {
		// The ball travels along the dominant axis from Araxxor's centre towards the player.
		int dx = player.getPosition().getX() - npc.getCentrePosition().getX();
		int dy = player.getPosition().getY() - npc.getCentrePosition().getY();
		Direction direction = Math.abs(dx) >= Math.abs(dy)
				? (dx >= 0 ? Direction.EAST : Direction.WEST)
				: (dy >= 0 ? Direction.NORTH : Direction.SOUTH);
		switch (direction) {
			case NORTH -> {
				Position startPosition = new Position(player.getPosition().getX(), npc.getCentrePosition().getY() + 2,
						npc.getCentrePosition().getZ());
				Position targetPos = new Position(player.getPosition().getX(), npc.getCentrePosition().getY() + 14,
						npc.getCentrePosition().getZ());
				int delay = ACID_STRIKE_PROJECTILE.send(npc, targetPos.getX(), targetPos.getY());
				World.startEvent(e -> {
					Position currentPosition = startPosition.copy();
					boolean[] struck = {false};
					for (int i = 0; i < 6; i++) {
						e.delay(1);
						for (int j = 0; j < 2; j++) {
							if (!struck[0] && player.getPosition().distance(currentPosition) < 2) {
								struck[0] = true; // one hit per ball (OSRS ~18 venom), not one per tile
								player.hit(new Hit(HitType.VENOM).randDamage(18));
							}
							addPool(currentPosition);
							currentPosition = new Position(currentPosition.getX(), currentPosition.getY() + 1,
									currentPosition.getZ());
						}
					}
				});
			}
			case SOUTH -> {
				Position startPosition = new Position(player.getPosition().getX(), npc.getCentrePosition().getY() - 2,
						npc.getCentrePosition().getZ());
				Position targetPos = new Position(player.getPosition().getX(), npc.getCentrePosition().getY() - 14,
						npc.getCentrePosition().getZ());
				int delay = ACID_STRIKE_PROJECTILE.send(npc, targetPos.getX(), targetPos.getY());
				World.startEvent(e -> {
					Position currentPosition = startPosition.copy();
					boolean[] struck = {false};
					for (int i = 0; i < 6; i++) {
						e.delay(1);
						for (int j = 0; j < 2; j++) {
							if (!struck[0] && player.getPosition().distance(currentPosition) < 2) {
								struck[0] = true; // one hit per ball (OSRS ~18 venom), not one per tile
								player.hit(new Hit(HitType.VENOM).randDamage(18));
							}
							addPool(currentPosition);
							currentPosition = new Position(currentPosition.getX(), currentPosition.getY() - 1,
									currentPosition.getZ());
						}
					}
				});
			}
			case EAST -> {
				Position startPosition = new Position(npc.getCentrePosition().getX() + 2, player.getPosition().getY(),
						npc.getCentrePosition().getZ());
				Position targetPos = new Position(npc.getCentrePosition().getX() + 14, player.getPosition().getY(),
						npc.getCentrePosition().getZ());
				int delay = ACID_STRIKE_PROJECTILE.send(npc, targetPos.getX(), targetPos.getY());
				World.startEvent(e -> {
					Position currentPosition = startPosition.copy();
					boolean[] struck = {false};
					for (int i = 0; i < 6; i++) {
						e.delay(1);
						for (int j = 0; j < 2; j++) {
							if (!struck[0] && player.getPosition().distance(currentPosition) < 2) {
								struck[0] = true; // one hit per ball (OSRS ~18 venom), not one per tile
								player.hit(new Hit(HitType.VENOM).randDamage(18));
							}
							addPool(currentPosition);
							currentPosition = new Position(currentPosition.getX() + 1, currentPosition.getY(),
									currentPosition.getZ());
						}
					}
				});
			}
			case WEST -> {
				Position startPosition = new Position(npc.getCentrePosition().getX() - 2, player.getPosition().getY(),
						npc.getCentrePosition().getZ());
				Position targetPos = new Position(npc.getCentrePosition().getX() - 14, player.getPosition().getY(),
						npc.getCentrePosition().getZ());
				int delay = ACID_STRIKE_PROJECTILE.send(npc, targetPos.getX(), targetPos.getY());
				World.startEvent(e -> {
					Position currentPosition = startPosition.copy();
					boolean[] struck = {false};
					for (int i = 0; i < 6; i++) {
						e.delay(1);
						for (int j = 0; j < 2; j++) {
							if (!struck[0] && player.getPosition().distance(currentPosition) < 2) {
								struck[0] = true; // one hit per ball (OSRS ~18 venom), not one per tile
								player.hit(new Hit(HitType.VENOM).randDamage(18));
							}
							addPool(currentPosition);
							currentPosition = new Position(currentPosition.getX() - 1, currentPosition.getY(),
									currentPosition.getZ());
						}
					}
				});
			}
		}
	}

	/*
	 * OSRS rates: noxious point/blade/pommel 1/200 each, araxyte fang 1/600 (unique table 135/8100 = 1/60),
	 * araxyte head ~1/250, jar of venom ~1/1500.
	 */
	public static LootTable table = new LootTable()
			.addTable(135,
					new LootItem(29794, 1, 3).broadcast(Broadcast.GLOBAL),
					new LootItem(29790, 1, 3).broadcast(Broadcast.GLOBAL),
					new LootItem(29792, 1, 3).broadcast(Broadcast.GLOBAL),
					new LootItem(29799, 1, 1).broadcast(Broadcast.GLOBAL))
			.addTable(2065,
					new LootItem(ItemID.RUNE_KITESHIELD + 1, 2, 4),
					new LootItem(ItemID.RUNE_PLATELEGS + 1, 2, 4),
					new LootItem(ItemID.DRAGON_MACE, 2, 4),
					new LootItem(ItemID.RUNE_2H_SWORD + 1, 5, 1),
					new LootItem(ItemID.DRAGON_PLATELEGS + 1, 2, 1),
					new LootItem(29784, 2, 4))
			.addTable(1180,
					new LootItem(ItemID.DEATH_RUNE, 250, 6),
					new LootItem(ItemID.NATURE_RUNE, 80, 3),
					new LootItem(ItemID.MUD_RUNE, 100, 1),
					new LootItem(ItemID.BLOOD_RUNE, 180, 1))
			.addTable(1003,
					new LootItem(ItemID.YEW_SEED, 1, 6),
					new LootItem(ItemID.TOADFLAX_SEED, 4, 4),
					new LootItem(ItemID.RANARR_SEED, 3, 1),
					new LootItem(ItemID.SNAPDRAGON_SEED, 3, 1),
					new LootItem(ItemID.MAGIC_SEED, 2, 1))
			.addTable(1121,
					new LootItem(ItemID.RANARR_SEED, 1, 12),
					new LootItem(ItemID.SNAPDRAGON_SEED, 1, 11),
					new LootItem(ItemID.TORSTOL_SEED, 1, 10),
					new LootItem(ItemID.WATERMELON_SEED, 15, 10),
					new LootItem(ItemID.WILLOW_SEED, 1, 8),
					new LootItem(ItemID.MAHOGANY_SEED, 1, 8),
					new LootItem(ItemID.MAPLE_SEED, 1, 8),
					new LootItem(ItemID.TEAK_SEED, 1, 8),
					new LootItem(ItemID.YEW_SEED, 1, 8),
					new LootItem(ItemID.PAPAYA_TREE_SEED, 1, 5),
					new LootItem(ItemID.MAGIC_SEED, 1, 3),
					new LootItem(ItemID.PALM_TREE_SEED, 1, 3),
					new LootItem(ItemID.SPIRIT_SEED, 1, 2),
					new LootItem(ItemID.DRAGONFRUIT_TREE_SEED, 1, 2),
					new LootItem(ItemID.CELASTRUS_SEED, 1, 1),
					new LootItem(ItemID.REDWOOD_TREE_SEED, 1, 1))
			.addTable(1121,
					new LootItem(ItemID.COAL + 1, 120, 6),
					new LootItem(ItemID.ADAMANTITE_ORE + 1, 85, 6),
					new LootItem(ItemID.RAW_SHARK + 1, 21, 6),
					new LootItem(ItemID.YEW_LOGS + 1, 70, 5),
					new LootItem(ItemID.RUNITE_ORE + 1, 12, 3),
					new LootItem(ItemID.RAW_SHARK + 1, 100, 2),
					new LootItem(ItemID.RAW_MONKFISH + 1, 120, 2),
					new LootItem(ItemID.PURE_ESSENCE + 1, 1200, 2))
			.addTable(1475,
					new LootItem(29782, 3, 50),
					new LootItem(ItemID.EARTH_ORB + 1, 45, 42),
					new LootItem(29784, 6, 40),
					new LootItem(ItemID.MORT_MYRE_FUNGUS + 1, 25, 35),
					new LootItem(ItemID.ANTIDOTE3 + 1, 6, 35),
					new LootItem(ItemID.WINE_OF_ZAMORAK + 1, 8, 25),
					new LootItem(ItemID.RED_SPIDERS_EGGS + 1, 40, 17),
					new LootItem(29784, 12, 17),
					new LootItem(ItemID.BARK, 15, 11),
					new LootItem(29788, 1, 6),
					new LootItem(29786, 1, 1));

	boolean looted = false;

	public static void register() {
		AraxyteVenomSack.register();

		NPCAction.register(13669, "harvest", (player, npc) -> {
			Araxxor combat = (Araxxor) npc.getCombat();
			if (combat.looted || npc.isRemoved())
				return;
			combat.looted = true;
			player.animate(832);
			int rolls = 1;
			if (player.getEquipment().get(Equipment.SLOT_RING) != null
					&& player.getEquipment().get(Equipment.SLOT_RING).getId() == 30592 && Random.get(3) == 0)
				rolls++;
			if (player.doubleDropBonus.remaining() > 0)
				rolls *= 2;
			if (NPCCombat.rollExtraDonatorDrop(player))
				rolls++;
			if (io.ruin.model.content.fortune.StatueOfFortune.rollExtraDrop())
				rolls++;
			if (player.getPlayerPerkHandler().getActivePerks(player).contains(Perks.SECURING_THE_BAG)) {
				int perkIndex = player.getPlayerPerkHandler().getActivePerkIndex(player, Perks.SECURING_THE_BAG);
				SecuringTheBag c = (SecuringTheBag) player.getPlayerPerkHandler().getActivePerks(player).get(perkIndex)
						.getPerk(player);
				assert c != null;
				if (Random.rollPercent(c.getAnotherRollChance())) {
					rolls++;
				}
			}
			for (int i = 0; i < rolls; i++) {
				Item item = table.rollItem();
				if (item.lootBroadcast != null) {
					npc.getCombat().getRareDropAnnounce(player, item, npc);
				}
				player.addToCollectionLog(item);
				new GroundItem(item.getId(), item.getAmount()).owner(player).position(npc.getPosition()).spawn();
			}
			// Harvesting keeps the regular pet roll; destroying doubles it.
			maybeDropPet(player, HARVEST_PET_RATE);
			npc.remove();
			respawnAfterLoot(player, npc);
		});

		NPCAction.register(13669, "destroy", (player, npc) -> {
			if (npc.isRemoved() || ((Araxxor) npc.getCombat()).looted)
				return;
			player.dialogue(
					new YesNoDialogue("Are you sure you want to destroy your regular loot for a chance at receiving nid?",
							"This roll is 2x more common to roll the pet.", new Item(29836), () -> {
								Araxxor combat = (Araxxor) npc.getCombat();
								// The dialogue can be confirmed after the corpse was already harvested/destroyed.
								if (npc.isRemoved() || combat.looted)
									return;
								combat.looted = true;
								npc.remove();
								maybeDropPet(player, HARVEST_PET_RATE / 2);
								respawnAfterLoot(player, npc);
							}));
		});
	}

	/** Server pet rate for a harvest; the 'destroy' option halves it (OSRS: 1/3000 harvest, 1/1500 destroy). */
	private static final float HARVEST_PET_RATE = 1000.0F;

	private static void respawnAfterLoot(Player player, NPC corpse) {
		int x = corpse.getPosition().getRegion().baseX + 49;
		int y = corpse.getPosition().getRegion().baseY + 24;
		int regionId = corpse.getPosition().regionId();
		World.startEvent(e -> {
			e.delay(10);
			// Don't respawn into an instance that was torn down while we waited.
			if (corpse.getPosition().getRegion().dynamicData == null || player.getPosition().regionId() != regionId)
				return;
			new NPC(13668).spawn(x, y, 0, 4);
		});
	}

	private static void maybeDropPet(Player player, float petDropAverage) {
		var pPerks = player.getPlayerPerkHandler();
		if (pPerks.getActivePerks(player).contains(Perks.THE_PET_HUNTER)) {
			var perkIndex = pPerks.getActivePerkIndex(player, Perks.THE_PET_HUNTER);
			var c = (ThePetHunter) pPerks.getActivePerks(player).get(perkIndex).getPerk(player);
			petDropAverage *= (float) c.getPetChanceBoost();
		}

		if (player.petDropBonus.isDelayed()) {
			petDropAverage *= 0.8f;
		}

		petDropAverage *= io.ruin.model.content.fortune.StatueOfFortune.petChanceMultiplier();

		if (Random.get(0, (int) petDropAverage) == 0) {
			Pet.NID.unlock(player, 13668);
		}
	}
}

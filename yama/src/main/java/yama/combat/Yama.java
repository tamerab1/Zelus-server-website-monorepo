package yama.combat;


import io.ruin.model.World;
import io.ruin.model.combat.Hit;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCCombat;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.shared.listeners.HitListener;
import io.ruin.model.activities.perktree.Perks;
import io.ruin.model.activities.perktree.perks.ThePetHunter;
import io.ruin.model.content.codex.ZelusTask;
import io.ruin.model.inter.handlers.EquipmentStats;
import io.ruin.model.skills.slayer.master.BossMaster;
import io.ruin.model.item.actions.impl.pet.Pet;
import io.ruin.model.map.Position;
import io.ruin.model.map.Tile;
import io.ruin.model.map.object.GameObject;
import io.ruin.utility.Random;
import io.ruin.utility.TickDelay;
import lombok.Getter;
import lombok.Setter;
import yama.combat.attacks.MeleeAttack;
import yama.combat.hazards.FireStreaks;
import yama.combat.hazards.ShadowWaves;
import yama.combat.hazards.VoidFlares;
import yama.combat.specials.*;
import yama.combat.util.AttackStyle;
import yama.combat.util.Direction;
import yama.combat.util.Hazard;
import yama.combat.util.Phase;
import yama.combat.util.YamaMapHandler;

import java.util.*;

public class Yama extends NPCCombat {
	@Getter List<Glyph> glyphs = new ArrayList<>();

	AttackStyle attackStyle;
	int attacksUntilSpecial = 1;
	public Phase phase;
	int specialCycle = 0;

	@Getter boolean inIntermission = false;

	TickDelay shadowCrashDelay = new TickDelay();
	TickDelay shadowWaveDelay = new TickDelay();
	TickDelay voidFlareDelay = new TickDelay();
	TickDelay hazardDelay = new TickDelay();
	List<Hazard> hazards = new ArrayList<>();

	@Getter @Setter
	private int shadowImmunityTicks = 0;

	@Getter @Setter
	private int fireImmunityTicks = 0;

	@Getter @Setter
	private boolean canAttack = true;

	private boolean dead = false;

	/** Ticks the arena has had nobody in it; the instance's own cleanup doesn't know about Yama's spawns. */
	private int emptyTicks = 0;

	/** OSRS: 8 ticks in phases 1-2, 7 in phase 3. Kept here because the json info is shared by every Yama. */
	private static final int PHASE_THREE_ATTACK_TICKS = 7;

	@Getter private final Map<Direction, Integer> occupiedVoidflarePositions = new EnumMap<>(Direction.class);



	@Override
	public void init() {
		List<Position> positions = glyphPositions();
		for(int i = 0; i < 5; i++) {
			GameObject glyphGameObject = Tile.getObject(56337, positions.get(i).x(), positions.get(i).y(), positions.get(i).plane());
			if(glyphGameObject != null) {
				Glyph glyph = new Glyph(glyphGameObject, npc);
				glyphs.add(glyph);
			} else {
				System.out.println("Yama glyph object not found at position: " + positions.get(i));
			}
		}
		npc.attackNpcListener = (player, npc1, message) -> !inIntermission;
		setInitialAttackStyle();
		phase = Phase.ONE;
		hazardDelay.delay(10);
		hazards.add(new FireStreaks());
		hazards.add(new ShadowWaves());
		hazards.add(new VoidFlares());
		npc.hitsUpdate.hpbarId = 22;
		npc.hitListener = new HitListener()
			.postDamage(hit -> {
				if (hit.attacker != null && hit.attacker.isPlayer()) {
					if (!hit.attacker.player.getHealthHud().isOpened())
						hit.attacker.player.getHealthHud().open(true, npc.getId(), npc.getMaxHp());
					hit.attacker.player.getHealthHud().updateValue(npc.getHp());
				}
			}).preDamage(this::preDamage)
			.preDefend(this::updateMagicDefenceStance);
	}

	/** OSRS: magic defence is -30 against a meleeing target and +60 against a maging one (phases 1-2). */
	private void updateMagicDefenceStance(Hit hit) {
		if (phase == Phase.THREE || target == null || hit.attackStyle == null || hit.attacker != target)
			return;
		if (hit.attackStyle.isMagic())
			setBonus(EquipmentStats.MAGIC_DEFENCE, 60);
		else if (hit.attackStyle.isMelee())
			setBonus(EquipmentStats.MAGIC_DEFENCE, -30);
	}

	private void applyPhaseThreeBonuses() {
		setBonus(EquipmentStats.STAB_DEFENCE, 135);
		setBonus(EquipmentStats.SLASH_DEFENCE, 108);
		setBonus(EquipmentStats.CRUSH_DEFENCE, 449);
		setBonus(EquipmentStats.MAGIC_DEFENCE, 81);
		// one ranged slot here: 300 sits between OSRS 333 light/heavy and 220 standard, so scale it the same way (449/297)
		setBonus(EquipmentStats.RANGE_DEFENCE, 405);
	}

	@Override
	protected void afterAttack() {
		if (phase == Phase.THREE)
			updateLastAttack(PHASE_THREE_ATTACK_TICKS);
	}

	public void endIntermission() {
		World.startEvent(e -> {
			npc.getPosition().getRegion().players.forEach(p -> p.graphics(3275));
			e.delay(1);
			npc.getPosition().getRegion().players.forEach(p -> p.animate(12149));
			e.delay(1);
			npc.getPosition().getRegion().players.forEach(p -> p.animate(-1));
			e.delay(1);
			List<Player> players = new ArrayList<>(npc.getPosition().getRegion().players);
			List<Position> landings = endIntermissionPosition();
			for (int i = 0; i < Math.min(players.size(), landings.size()); i++) {
				Player p = players.get(i);
				p.getHealthHud().open(true, npc.getId(), npc.getMaxHp());
				p.getMovement().teleport(landings.get(i));
				p.animate(12152);
			}
			e.delay(1);
			npc.setHidden(false);
			npc.animate(npc.getCombat().getInfo().spawn_animation);
			e.delay(2);
			inIntermission = false;
			attacksUntilSpecial = 1;
			canAttack = true;
			if(phase != Phase.THREE) {
				setInitialAttackStyle();
			}
			else {
				getGlyphs().forEach(glyph -> glyph.getGameObject().setId(56337));
			}
		});
	}

	private List<Position> endIntermissionPosition() {
		return Arrays.asList(
			new Position(npc.getPosition().getRegion().baseX + 29, npc.getPosition().getRegion().baseY + 39, 0),
			new Position(npc.getPosition().getRegion().baseX + 32, npc.getPosition().getRegion().baseY + 39, 0)
		);
	}

	boolean attackedWithMelee = false;

	private void preDamage(Hit hit) {
		if(inIntermission) {
			hit.block();
		}
		if(target != null && hit.attacker != null && hit.attacker.isPlayer() && hit.attackStyle != null) {
			attackedWithMelee = hit.attacker.player.getName().equalsIgnoreCase(target.getName()) && hit.attackStyle.isMelee();
		}
		// OSRS: 66.6% and 33.3% of max HP
		int boss66Percent = (npc.getMaxHp() * 2) / 3;
		int boss33Percent = npc.getMaxHp() / 3;
		if (npc.getHp() - hit.damage < boss66Percent && phase == Phase.ONE) {
			hit.damage = npc.getHp() - boss66Percent;
			phase = Phase.TWO;
			new Intermission().start(npc);
			npc.getPosition().getRegion().players.forEach(p -> p.getCombat().reset());
			inIntermission = true;
			canAttack = false;
		}
		else if (npc.getHp() - hit.damage < boss33Percent && phase == Phase.TWO) {
			hit.damage = npc.getHp() - boss33Percent;
			phase = Phase.THREE;
			applyPhaseThreeBonuses();
			new Intermission().start(npc);
			npc.getPosition().getRegion().players.forEach(p -> p.getCombat().reset());
			inIntermission = true;
			canAttack = false;
		}
	}

	private void setInitialAttackStyle() {
		int order = 0;
		if(Random.get(1) == 0) {
			for(int i = 0; i < 2; i++) {
				GameObject glyph = glyphs.get(i).getGameObject();
				glyph.setId(56336);
				// OSRS: red fire glyphs open with a ranged attack, purple shadow glyphs with magic
				attackStyle = AttackStyle.RANGED;
				specialCycle = 0;
			}
		} else {
			for(int i = 0; i < 2; i++) {
				GameObject glyph = glyphs.get(i).getGameObject();
				glyph.setId(56335);
				attackStyle = AttackStyle.MAGIC;
				specialCycle = 1;
				order = 1;
			}
		}
		for(int i = 2; i < 5; i++ ) {
			GameObject glyph = glyphs.get(i).getGameObject();
			glyph.setId(order == 0 ? 56335 : 56336);
			order = order == 0 ? 1 : 0;
		}
	}

	@Override
	public void follow() {
		if(attackedWithMelee && phase != Phase.THREE) {
			follow(2);
		}
	}





	@Override
	public boolean attack() {
		if(dead || !canAttack || inIntermission) {
			return false;
		}
		if(attacksUntilSpecial == 0) {
			Glyph availableGlyph = getAnyAvailableGlyph();
			Glyph availableFireGlyphs = getAnyAvailableFireGlyphs();
			Glyph availableShadowGlyphs = getAnyAvailableShadowGlyphs();
			if(specialCycle == 0) {
				if(availableFireGlyphs == null) {
					if(availableGlyph != null) {
						availableGlyph.getGameObject().setId(56336);
					}
				}
			} else {
				if(availableShadowGlyphs == null) {
					if(availableGlyph != null) {
						availableGlyph.getGameObject().setId(56335);
					}
				}
			}
			if(phase == Phase.ONE) {
				new GlyphSpecial(npc).sendRandomSpecial(specialCycle);
				canAttack = false;
				specialCycle = specialCycle == 0 ? 1 : 0;

			} else if(phase == Phase.TWO) {
				if(specialCycle == 0) {
					if (target.player != null)
						new MeteorStrike().send(npc, target.player);
					specialCycle = 1;
				} else if(specialCycle == 1) {
					new ShadowStomp().send(npc);
					specialCycle = 0;
				}
			}
			attacksUntilSpecial = 3;
			return true;
		}
		if(phase != Phase.THREE) {
			if (withinDistance(2) && attackedWithMelee) {
				new MeleeAttack().attack(npc);
				attacksUntilSpecial--;
				return true;
			}
		} else {
			if(withinDistance(2)) {
				new MeleeAttack().attack(npc);
				new VoidFlares().spawnOneVoidflare(npc);
				return true;
			} else {
				if (shadowCrashDelay.remaining() < 1 && target.player != null) {
					new ShadowCrash().send(npc, target.player);
					shadowCrashDelay.delay(60);
				}
				attackStyle.getAutoAttack().attack(npc);
				attackStyle = attackStyle == AttackStyle.RANGED ? AttackStyle.MAGIC : AttackStyle.RANGED;
				return true;
			}
		}
		attackStyle.getAutoAttack().attack(npc);
		attackStyle = getRandomAttackStyle();
		attacksUntilSpecial--;
		return true;
	}


	private AttackStyle getRandomAttackStyle() {
		return Random.get(1) == 0 ? AttackStyle.RANGED : AttackStyle.MAGIC;
	}

	private Glyph getAnyAvailableGlyph() {
		return glyphs.stream()
				.filter(glyph -> glyph.getGameObject().getId() == 56337)
				.findAny()
				.orElse(null);
	}

	private Glyph getAnyAvailableShadowGlyphs() {
		return glyphs.stream()
				.filter(glyph -> glyph.getGameObject().getId() == 56335)
				.findAny()
				.orElse(null);
	}

	private Glyph getAnyAvailableFireGlyphs() {
		return glyphs.stream()
				.filter(glyph -> glyph.getGameObject().getId() == 56336)
				.findAny()
				.orElse(null);
	}

	@Override
	public void process() {
		if (dead)
			return;
		if (npc.getPosition().getRegion().players.isEmpty()) {
			// everyone left (logout, death, teleport): the instance only removes npcs it tracks, so clean up here
			if (++emptyTicks >= 5 && !dead) {
				dead = true;
				npc.remove();
			}
			return;
		}
		emptyTicks = 0;
		if(phase == Phase.THREE) {
			if (inIntermission)
				return;
			if(voidFlareDelay.remaining() < 1) {
				new VoidFlares().spawnOneVoidflare(npc);
				new VoidFlares().spawnOneVoidflare(npc);
				voidFlareDelay.delay(Random.get(22, 30));
			}
			if(shadowWaveDelay.remaining() < 1 && withinDistance(2)) {
				new ShadowWaves().sendHazard(npc, phase);
				shadowWaveDelay.delay(Random.get(15, 25));
			}
			return;
		}
		for(Glyph glyph : glyphs) {
			glyph.process();
		}
		if(shadowImmunityTicks > 0) {
			shadowImmunityTicks--;
		}
		if(fireImmunityTicks > 0) {
			fireImmunityTicks--;
		}
		if(inIntermission)
			return;
		if(hazardDelay.remaining() < 1 && Random.get(15) == 0) {
			Hazard hazard = Random.get(hazards);
			hazard.sendHazard(npc, phase);
			hazardDelay.delay(10);
		}
	}

	@Override
	public void startDeath(Hit killHit) {
		if(dead)
			return;
		dead = true;
		World.startEvent(e -> {
			npc.animate(12161);
			e.delay(3);
			npc.getPosition().getRegion().players.forEach(p -> {
				if (p.yamaTimer != null)
					p.yamaBestTime = p.yamaTimer.stop(p, p.yamaBestTime);
				p.yamaKills.increment(p);
				if (p.getHealthHud().isOpened())
					p.getHealthHud().close();
				handleNewDrop(p, npc.getId(), npc.getPosition());
				rollPet(p);
				// the generic death path we replace also credits boss slayer tasks and daily codex tasks
				BossMaster.handleBossSlayerKill(p, npc);
				ZelusTask.onNpcKill(p, npc.getId());
				if(Random.get(100_000) == 0)
					Pet.YAMI_SHINY.unlock(p, npc.getId());
			});
			NPC throne = new NPC(123).spawn(new Position(npc.getPosition().getRegion().baseX + 28,
				npc.getPosition().getRegion().baseY + 41, 0));
			// track the new throne so the instance removes it when it is destroyed
			npc.getPosition().getRegion().players.stream()
				.filter(p -> p.currentMapHandler instanceof YamaMapHandler)
				.findFirst()
				.ifPresent(p -> p.currentMapHandler.getNpcs().add(throne));
			npc.remove();
		});
	}

	/**
	 * This class replaces NPCCombat.startDeath, which is where the json "pet" (Yami) is normally rolled, so roll it here
	 * per player with the same modifiers.
	 */
	private void rollPet(Player p) {
		float petDropAverage = Pet.YAMI.dropAverage;
		petDropAverage *= 1 - (p.calculateDropRate() / 100f);
		if (p.dropRateBoostTimer.remaining() > 0)
			petDropAverage *= 0.95f;
		var perks = p.getPlayerPerkHandler();
		if (perks.getActivePerks(p).contains(Perks.THE_PET_HUNTER)) {
			var hunter = (ThePetHunter) perks.getActivePerks(p).get(perks.getActivePerkIndex(p, Perks.THE_PET_HUNTER)).getPerk(p);
			if (hunter != null)
				petDropAverage *= (float) hunter.getPetChanceBoost();
		}
		petDropAverage *= io.ruin.model.content.fortune.StatueOfFortune.petChanceMultiplier();
		if (p.petDropBonus.isDelayed())
			petDropAverage *= 0.8f;
		petDropAverage *= getPetDonatorBoost(p);
		for (int i = 0; i < p.petRolls; i++) {
			if (Random.get((int) petDropAverage) == 0) {
				Pet.YAMI.unlock(p, npc.getId());
				return;
			}
		}
	}

	private List<Position> glyphPositions() {
		return List.of(
			new Position(npc.getPosition().getRegion().baseX + 25, npc.getPosition().getRegion().baseY + 36, 0),
			new Position(npc.getPosition().getRegion().baseX + 35, npc.getPosition().getRegion().baseY + 36, 0),
			new Position(npc.getPosition().getRegion().baseX + 37, npc.getPosition().getRegion().baseY + 29, 0),
			new Position(npc.getPosition().getRegion().baseX + 30, npc.getPosition().getRegion().baseY + 24, 0),
			new Position(npc.getPosition().getRegion().baseX + 23, npc.getPosition().getRegion().baseY + 29, 0)
		);
	}
}

package zavi.livingarmor.test;

import io.github.manasmods.manascore.network.api.util.Changeable;
import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.tensura.race.TensuraRace;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.registry.skill.ResistanceSkills;
import io.github.manasmods.tensura.storage.Alignment;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import zavi.livingarmor.Config;
import zavi.livingarmor.Hook;
import zavi.livingarmor.LivingArmor;
import zavi.livingarmor.Stage;
import zavi.livingarmor.T;
import zavi.livingarmor.race.Deeds;
import zavi.livingarmor.race.Races;
import zavi.livingarmor.vessel.Vessel;

import java.util.List;

import static zavi.livingarmor.test.Kit.*;

/**
 * The mod against the real Tensura: Reincarnated, which must be on the
 * test server (put it and what it needs in build/gametest/mods).
 */
public class ArmorTests implements FabricGameTest {
    /** The seven races are Tensura's to offer, in one line with two ends, and the first is on its race screen. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void racesAndTree(GameTestHelper ctx) {
        check(Hook.ready, "the mod hung itself on Tensura");
        for (Stage stage : Stage.ALL) {
            check(RaceAPI.getRaceRegistry().get(LivingArmor.id(stage.id)) == Races.of(stage), stage.id + " is in Tensura's race registry");
            TensuraRace race = (TensuraRace) Races.of(stage);
            check(race.getName() != null && race.getAlignment() == Alignment.CHAOS, stage.id + " may take either road to awakening");
        }
        var lists = io.github.manasmods.manascore.config.ConfigRegistry.getConfig(io.github.manasmods.tensura.config.ReincarnationConfig.class).Races;
        check(lists.startingRaces.contains("psycho_living_armor:living_armor") && lists.randomRaces.contains("psycho_living_armor:living_armor"),
                "the Living Armor is among the races a new player picks from: " + lists.startingRaces);
        check(lists.startingRaces.contains("tensura:slime"), "beside Tensura's own");
        check(lists.startingRaces.stream().noneMatch(r -> r.contains("enchanted_armor") || r.contains("sovereign")), "its later stages are not offered to start with");
        check(Config.get().addedToRaceList, "and that is remembered, so it is only added once");

        ServerPlayer p = armor(ctx, "Plate", 1, 4, 4, Stage.LIVING);
        check(T.stage(p) == Stage.LIVING, "a player made a Living Armor is known as one");
        check(p.getMaxHealth() == 20, "it has an ordinary player's health: " + p.getMaxHealth());
        check(near(p.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH), 20 + baseSpirit(p)), "and little spiritual health: " + p.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH));
        check(SkillAPI.getSkillsFrom(p).getSkill(ResistanceSkills.POISON_RESISTANCE.get()).isPresent(), "born resisting poison");
        check(SkillAPI.getSkillsFrom(p).getSkill(ResistanceSkills.SPIRITUAL_ATTACK_RESISTANCE.get()).isEmpty(), "but not attacks on the spirit");
        check(raceOf(p).is(io.github.manasmods.tensura.data.TensuraRaceTags.SPIRITUAL), "Tensura counts it a spiritual lifeform");
        check(io.github.manasmods.tensura.race.RaceUtils.isSpiritual(p), "by its own rule");

        var living = raceOf(p);
        check(living.getNextEvolutions(p).equals(List.of(Races.of(Stage.ENCHANTED))), "a Living Armor becomes an Enchanted Armor");
        check(Races.of(Stage.ENCHANTED).getNextEvolutions(living, p).equals(List.of(Races.of(Stage.DREAD))), "then a Dread Armor");
        check(Races.of(Stage.DREAD).getNextEvolutions(living, p).equals(List.of(Races.of(Stage.LORD))), "then an Arcane Armor Lord");
        check(Races.of(Stage.LORD).getNextEvolutions(living, p).equals(List.of(Races.of(Stage.SOVEREIGN))), "then a Sovereign Armor");
        check(Races.of(Stage.SOVEREIGN).getNextEvolutions(living, p).size() == 2, "which has two roads on");
        check(Races.of(Stage.ABYSSAL).getNextEvolutions(living, p).isEmpty() && Races.of(Stage.CELESTIAL).getNextEvolutions(living, p).isEmpty(), "and those are the ends");
        check(Races.of(Stage.SOVEREIGN).getDefaultEvolution(living, p) == null, "nothing but an awakening leads on from the Sovereign");

        // Enchanted: 20000 EP is 40 of the 100, the three deeds 20 each.
        energy(p, 100, 100);
        float at = living.getEvolutionProgress(p, Races.of(Stage.ENCHANTED));
        check(at < 1, "nowhere near an Enchanted Armor to begin with: " + at);
        energy(p, 6000, 14000);
        check(near(living.getEvolutionProgress(p, Races.of(Stage.ENCHANTED)), 40), "with the EP, 40 of 100: " + living.getEvolutionProgress(p, Races.of(Stage.ENCHANTED)));
        Deeds.add(p, Deeds.FOUGHT, Config.get().evolving.enchantedDamageDealt / 2);
        check(near(living.getEvolutionProgress(p, Races.of(Stage.ENCHANTED)), 50), "half the fighting, 50");
        Deeds.add(p, Deeds.FOUGHT, Config.get().evolving.enchantedDamageDealt);
        Deeds.add(p, Deeds.PROTECTED, Config.get().evolving.enchantedProtected);
        check(near(living.getEvolutionProgress(p, Races.of(Stage.ENCHANTED)), 80), "fought and protected, 80");
        Deeds.add(p, Deeds.COMMANDED, Config.get().evolving.enchantedCommanded);
        check(near(living.getEvolutionProgress(p, Races.of(Stage.ENCHANTED)), 100), "and commanded, 100");
        check(living.getEvolutionProgress(p, Races.of(Stage.DREAD)) < 100, "a Dread Armor asks far more");

        // What an awakening makes of it.
        TensuraRace sovereign = (TensuraRace) Races.of(Stage.SOVEREIGN);
        var e = T.existence(p);
        e.setHeroEgg(false);
        e.setDemonLordSeed(true);
        check(sovereign.getAwakeningEvolution(living, p) == Races.of(Stage.ABYSSAL), "a Sovereign with a demon lord's seed would awaken as the Abyssal");
        e.setDemonLordSeed(false);
        e.setHeroEgg(true);
        check(sovereign.getAwakeningEvolution(living, p) == Races.of(Stage.CELESTIAL), "one with a hero's egg as the Celestial");
        check(((TensuraRace) Races.of(Stage.DREAD)).getAwakeningEvolution(living, p) == Races.of(Stage.SOVEREIGN), "one that awakens early is carried to the Sovereign first");
        e.setHeroEgg(false);
        e.setTrueDemonLord(true);
        check(Races.of(Stage.SOVEREIGN).getNextEvolutions(living, p).equals(List.of(Races.of(Stage.ABYSSAL))), "a True Demon Lord is shown only the Abyssal road");
        check(living.getEvolutionProgress(p, Races.of(Stage.ABYSSAL)) >= 100, "which an awakened one may take");
        e.setTrueDemonLord(false);
        check(living.getEvolutionProgress(p, Races.of(Stage.ABYSSAL)) < 100, "and nobody else");
        ctx.succeed();
    }

    private static double baseSpirit(ServerPlayer p) {
        return p.getAttributeBaseValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH);
    }

    /** The worn armor is the body: its quality is added to, its weight slows a young spirit, and what is missing of it is a wound. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vessel(GameTestHelper ctx) {
        ServerPlayer p = armor(ctx, "Body", 2, 4, 4, Stage.LIVING);
        Vessel.clear(p);
        Vessel.State bare = Vessel.of(p);
        check(bare.exposed() && bare.pieces() == 0, "with nothing on, its core is exposed");
        check(near(Vessel.frailty(p, Stage.LIVING), 2.0), "and blows land twice as hard: " + Vessel.frailty(p, Stage.LIVING));
        check(near(Vessel.frailty(p, Stage.SOVEREIGN), 1.1), "far less so for a Sovereign");
        Changeable<Float> blow = Changeable.of(10f);
        Vessel.hurt(p, blow);
        check(near(blow.get(), 20), "a blow of 10 becomes 20: " + blow.get());

        // the seeping: 2% of its greatest spiritual health a second, never the last of it
        var e = T.existence(p);
        double most = p.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH);
        e.setSpiritualHealth(most);
        Vessel.apply(p, Stage.LIVING, true);
        check(near(e.getSpiritualHealth(), most * 0.98), "bare, its spiritual health seeps away: " + e.getSpiritualHealth() + " of " + most);
        e.setSpiritualHealth(1.2);
        Vessel.apply(p, Stage.LIVING, true);
        Vessel.apply(p, Stage.LIVING, true);
        check(near(e.getSpiritualHealth(), 1.0), "but never the last of it: " + e.getSpiritualHealth());
        e.setSpiritualHealth(most);
        Vessel.apply(p, Stage.DREAD, true);
        check(near(e.getSpiritualHealth(), most), "a Dread Armor's does not seep at all");
        check(p.getAttribute(Attributes.ARMOR).getModifier(LivingArmor.id("vessel_bare")) != null, "and other games are told its core is bare");
        energy(p, 600, 1200);
        T.existence(p).setMagicule(100);
        Vessel.apply(p, Stage.LIVING, true);
        check(near(T.magicule(p), 100), "a bare spirit gathers nothing: " + T.magicule(p));

        wear(p, IRON);
        double plain = p.getAttributeValue(Attributes.ARMOR);
        check(plain == 15, "iron is 15 armor points by the game's own rules: " + plain);
        Vessel.apply(p, Stage.LIVING, true);
        Vessel.State iron = Vessel.of(p);
        check(iron.pieces() == 4 && iron.armor() == 15 && iron.effective() == 1, "the vessel reads four whole iron pieces: " + iron);
        check(near(p.getAttributeValue(Attributes.ARMOR), 16.5), "the spirit adds a tenth of what they give: " + p.getAttributeValue(Attributes.ARMOR));
        check(near(p.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.1 * (1 - 0.01 / 0.1) * (1 - 0.18)) || p.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.09,
                "and 15 points of weight slow a first-stage spirit: " + p.getAttributeValue(Attributes.MOVEMENT_SPEED));
        check(near(Vessel.frailty(p, Stage.LIVING), 1.0), "whole, it takes blows as they come");
        check(p.getAttribute(Attributes.ARMOR).getModifier(LivingArmor.id("vessel_bare")) == null, "and is no longer marked bare");
        energy(p, 600, 1200);
        T.existence(p).setMagicule(100);
        Vessel.apply(p, Stage.LIVING, true);
        check(near(T.magicule(p), 100 + 1200 * Config.get().magiculeBackPercent / 100), "housed, it gathers a share of its greatest magicules back each second: " + T.magicule(p));
        T.existence(p).setMagicule(1199.9);
        Vessel.apply(p, Stage.LIVING, true);
        check(T.magicule(p) <= 1200, "never past its greatest");
        check(p.getAttribute(Attributes.ARMOR).getModifier(Vessel.mark(Stage.LIVING)) != null, "it carries its stage's mark for other games to read");

        double slow = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Vessel.apply(p, Stage.SOVEREIGN, true);
        check(p.getAttributeValue(Attributes.MOVEMENT_SPEED) > slow, "a Sovereign carries the same weight without slowing");
        check(near(p.getAttributeValue(Attributes.ARMOR), 15 + 15 * 0.30), "and adds three tenths: " + p.getAttributeValue(Attributes.ARMOR));
        check(p.getAttribute(Attributes.ARMOR).getModifier(Vessel.mark(Stage.LIVING)) == null && p.getAttribute(Attributes.ARMOR).getModifier(Vessel.mark(Stage.SOVEREIGN)) != null,
                "with only its own stage's mark");

        // diamond is better than iron, read from the items themselves
        wear(p, DIAMOND);
        Vessel.apply(p, Stage.LIVING, true);
        check(Vessel.of(p).armor() == 20 && Vessel.of(p).toughness() == 8, "diamond reads as 20 armor and 8 toughness: " + Vessel.of(p));
        check(near(p.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 8.8), "toughness is added to as well: " + p.getAttributeValue(Attributes.ARMOR_TOUGHNESS));

        // a piece lost
        put(p, EquipmentSlot.HEAD, ItemStack.EMPTY);
        put(p, EquipmentSlot.FEET, ItemStack.EMPTY);
        check(Vessel.of(p).missing() == 2 && near(Vessel.frailty(p, Stage.LIVING), 1.2), "two pieces missing, blows land a fifth harder: " + Vessel.frailty(p, Stage.LIVING));

        // a nearly broken piece counts half
        wear(p, IRON);
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        chest.setDamageValue(chest.getMaxDamage() - 5);
        check(near(Vessel.of(p).effective(), 0.875), "one of four pieces nearly broken: " + Vessel.of(p).effective());

        // something that is not armor in an armor slot is no body
        wear(p, new net.minecraft.world.item.Item[]{Items.CARVED_PUMPKIN, null, null, null});
        check(Vessel.of(p).pieces() == 1, "a pumpkin on the head does count as a head piece (the game says it is worn there): " + Vessel.of(p).pieces());

        // someone who stops being a Living Armor loses all of it
        wear(p, IRON);
        Vessel.apply(p, Stage.LIVING, true);
        Vessel.clear(p);
        check(p.getAttributeValue(Attributes.ARMOR) == 15, "cleared, the armor is the items' own again: " + p.getAttributeValue(Attributes.ARMOR));
        ctx.succeed();
    }

    /** A new Living Armor is given a first body, once. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void firstBody(GameTestHelper ctx) {
        ServerPlayer p = player(ctx, "Newborn", 3, 4, 4);
        become(p, Stage.LIVING);
        check(Vessel.of(p).exposed(), "the test starts it bare");
        Vessel.arrived(p, Stage.LIVING);
        check(Vessel.of(p).pieces() == 4 && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.CHAINMAIL_CHESTPLATE), "a newly made Living Armor is given chainmail to live in");
        wear(p, new net.minecraft.world.item.Item[]{null, null, null, null});
        Vessel.arrived(p, Stage.LIVING);
        check(Vessel.of(p).exposed(), "but only the once");
        Vessel.respawned(p, Stage.LIVING);
        check(Vessel.of(p).exposed(), "and not again straight after a death");
        check(T.memory(p).getLong("graceUntil") > p.level().getGameTime(), "though it is spared the seeping for a while");
        double most = p.getAttributeValue(TensuraAttributes.MAX_SPIRITUAL_HEALTH);
        T.existence(p).setSpiritualHealth(most);
        Vessel.apply(p, Stage.LIVING, true);
        check(near(T.existence(p).getSpiritualHealth(), most), "nothing seeps during that time");
        T.memory(p).putLong("starterAt", p.level().getGameTime() - 20 * 1200 - 1);
        p.getInventory().add(new ItemStack(Items.IRON_BOOTS));
        Vessel.respawned(p, Stage.LIVING);
        check(Vessel.of(p).exposed(), "one that carries armor it could put on is given none");
        p.getInventory().clearContent();
        Vessel.respawned(p, Stage.LIVING);
        check(Vessel.of(p).pieces() == 4, "much later, a first-stage spirit with no armor anywhere is given a body again");
        ctx.succeed();
    }
}

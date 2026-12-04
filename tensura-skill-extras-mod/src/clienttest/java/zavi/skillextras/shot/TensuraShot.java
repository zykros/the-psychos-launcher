package zavi.skillextras.shot;

import io.github.manasmods.manascore.race.api.RaceAPI;
import io.github.manasmods.manascore.skill.api.ManasSkillInstance;
import io.github.manasmods.manascore.skill.api.SkillAPI;
import io.github.manasmods.manascore.skill.api.Skills;
import io.github.manasmods.tensura.registry.attribute.TensuraAttributes;
import io.github.manasmods.tensura.registry.race.TensuraRaces;
import io.github.manasmods.tensura.storage.TensuraStorages;
import io.github.manasmods.tensura.util.EnergyHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import zavi.skillextras.AuraVisual;
import zavi.skillextras.tensura.SlimeOnly;
import zavi.skillextras.tensura.TensuraHook;

/**
 * SHOT=tensura, with the real Tensura in build/clientshot/mods: the player
 * is made a slime and Aura Pressure is used the way a key press uses it
 * (the same calls Tensura's key packets make on the server), so the whole
 * path runs in a real game: slot, hold, the server ticking the skill, aura
 * draining, release. What it saw is written to the log, one line a second.
 */
final class TensuraShot {
    private TensuraShot() {}

    static void becomeSlime(ServerPlayer player) {
        boolean set = RaceAPI.getRaceFrom(player).setRace(TensuraRaces.SLIME.get(), false);
        SlimeOnly.check(player);
        Skills skills = SkillAPI.getSkillsFrom(player);
        say("slime=" + set + " hasPressure=" + skills.getSkill(TensuraHook.AURA_PRESSURE.get()).isPresent()
                + " hasRegen=" + skills.getSkill(TensuraHook.ENERGY_REGENERATION.get()).isPresent()
                + " auraRegenMultiplier=" + player.getAttributeValue(TensuraAttributes.AURA_REGENERATION_MULTIPLIER));
        TensuraStorages.getAbilityFrom(player).setAbilitySlot(0, TensuraHook.AURA_PRESSURE.get(), 0);
        TensuraStorages.getAbilityFrom(player).markDirty();
        EnergyHelper.setMaxAura(player, 400); // about what a young slime has
        TensuraStorages.getExistenceFrom(player).setAura(400);
        EnergyHelper.setMaxMagicule(player, 400);
        TensuraStorages.getExistenceFrom(player).setMagicule(40);
    }

    static void press(ServerPlayer player) {
        boolean started = SkillAPI.getSkillsFrom(player).startHoldSkill(TensuraHook.AURA_PRESSURE.getId(), 0, 0);
        say("pressed: started=" + started);
    }

    static void release(ServerPlayer player) {
        Skills skills = SkillAPI.getSkillsFrom(player);
        ManasSkillInstance pressure = skills.getSkill(TensuraHook.AURA_PRESSURE.get()).orElseThrow();
        ((io.github.manasmods.manascore.skill.impl.SkillStorage) skills).handleSkillRelease(pressure, 0, 0, false);
        say("released: showing=" + AuraVisual.showing(player.getUUID()) + " onCoolDown=" + pressure.onCoolDown(0) + " coolDown=" + pressure.getCoolDown(0));
    }

    static void report(ServerPlayer player, LivingEntity watched, String when) {
        say(when + ": aura=" + Math.round(TensuraStorages.getExistenceFrom(player).getAura()) + "/" + Math.round(EnergyHelper.getMaxAura(player))
                + " magicule=" + Math.round(TensuraStorages.getExistenceFrom(player).getMagicule()) + "/" + Math.round(EnergyHelper.getMaxMagicule(player))
                + " radius=" + AuraVisual.radiusOf(player.getUUID()) + " showing=" + AuraVisual.showing(player.getUUID())
                + " held=" + SkillAPI.getSkillsFrom(player).getHeldSkills().size()
                + " cowSpeed=" + watched.getAttributeValue(Attributes.MOVEMENT_SPEED) + " ownSpeed=" + player.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    static void becomeArmor(ServerPlayer player) {
        boolean set = RaceAPI.getRaceFrom(player).setRace(zavi.skillextras.tensura.armor.ArmorRaces.base(), false);
        EnergyHelper.setMaxAura(player, 300);
        EnergyHelper.setMaxMagicule(player, 2000);   // 2300 EP: enough to learn Reinforce
        TensuraStorages.getExistenceFrom(player).setAura(300);
        TensuraStorages.getExistenceFrom(player).setMagicule(150);
        say("armor=" + set + " race=" + RaceAPI.getRaceFrom(player).getRace().map(r -> r.getRaceId().toString()).orElse("none")
                + " health=" + player.getMaxHealth() + " speed=" + player.getAttributeValue(Attributes.MOVEMENT_SPEED));
    }

    static void wear(ServerPlayer player, LivingEntity wearer) {
        Skills skills = SkillAPI.getSkillsFrom(player);
        var reinforce = skills.getSkill(zavi.skillextras.tensura.armor.ArmorSkills.BY_KEY.get("reinforce").get());
        say("before wearing: learntReinforce=" + reinforce.isPresent());
        reinforce.ifPresent(r -> {
            r.setToggled(true);
            skills.markDirty();
        });
        player.teleportTo(wearer.getX() + 1.5, wearer.getY(), wearer.getZ());   // the cow has wandered: an armour must be close
        boolean worn = zavi.skillextras.ArmorLink.equip(player, wearer, zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(player).orElseThrow().worn());
        say("worn=" + worn);
    }

    static void armorReport(ServerPlayer player, LivingEntity wearer, String when) {
        var race = RaceAPI.getRaceFrom(player).getRace();
        say(when + ": worn=" + zavi.skillextras.ArmorLink.worn(player.getUUID()) + " mode=" + player.gameMode.getGameModeForPlayer().getName()
                + " cameraIsWearer=" + (player.getCamera() == wearer) + " awayFromWearer=" + Math.round(player.distanceTo(wearer) * 10) / 10.0
                + " magicule=" + Math.round(TensuraStorages.getExistenceFrom(player).getMagicule())
                + " cowArmour=" + wearer.getAttributeValue(Attributes.ARMOR) + " cowToughness=" + wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS)
                + " cowHealth=" + wearer.getMaxHealth()
                + " wornSeconds=" + race.map(r -> r.getTag() == null ? 0 : r.getTag().getInt("wornSeconds")).orElse(-1)
                + " timesWorn=" + race.map(r -> r.getTag() == null ? 0 : r.getTag().getInt("timesWorn")).orElse(-1));
    }

    /** The player becomes a Living Armor that has been worn once, so it knows Blood Transfusion, and puts it in skill slot 1. */
    static void becomeArmorWithBlood(ServerPlayer player) {
        RaceAPI.getRaceFrom(player).setRace(zavi.skillextras.tensura.armor.ArmorRaces.base(), false);
        EnergyHelper.setMaxAura(player, 300);
        EnergyHelper.setMaxMagicule(player, 2000);
        TensuraStorages.getExistenceFrom(player).setAura(300);
        TensuraStorages.getExistenceFrom(player).setMagicule(2000);
        RaceAPI.getRaceFrom(player).getRace().get().getOrCreateTag().putInt("timesWorn", 1);
        zavi.skillextras.tensura.armor.ArmorSkills.check(player);
        var blood = zavi.skillextras.tensura.armor.ArmorSkills.ARTS.get("transfusion").get();
        TensuraStorages.getAbilityFrom(player).setAbilitySlot(0, blood, 0);
        TensuraStorages.getAbilityFrom(player).markDirty();
        say("armour: race=" + RaceAPI.getRaceFrom(player).getRace().map(r -> r.getRaceId().toString()).orElse("none")
                + " ownArmour=" + player.getAttributeValue(Attributes.ARMOR) + " ownHealth=" + player.getMaxHealth()
                + " knowsBlood=" + SkillAPI.getSkillsFrom(player).getSkill(blood).isPresent());
    }

    /** The husk is hurt, and puts the armour on. */
    static void wearHurt(ServerPlayer player, LivingEntity wearer) {
        player.teleportTo(wearer.getX() + 1.5, wearer.getY(), wearer.getZ());
        boolean worn = zavi.skillextras.ArmorLink.equip(player, wearer, zavi.skillextras.tensura.armor.ArmorEnergy.armorRace(player).orElseThrow().worn());
        wearer.setHealth(4f);
        say("worn=" + worn + " huskArmour=" + wearer.getAttributeValue(Attributes.ARMOR) + " huskMaxHealth=" + wearer.getMaxHealth());
    }

    /** Holds down, or lets go of, Tensura's own key for skill slot 1, as a finger on the keyboard does. */
    static void slotKey(boolean down) {
        io.github.manasmods.tensura.client.TensuraKeybinds.ACTIVATE_SLOT_1.setDown(down);
        say("slot 1 key " + (down ? "down" : "up"));
    }

    static void artReport(ServerPlayer player, LivingEntity wearer, String when) {
        var link = zavi.skillextras.ArmorLink.linkOfArmor(player.getUUID());
        boolean red = wearer.getAttribute(Attributes.ARMOR).getModifier(zavi.skillextras.ArmorLink.lit("red")) != null;
        say(when + ": worn=" + (link != null) + " mode=" + player.gameMode.getGameModeForPlayer().getName()
                + " armourHealth=" + Math.round(player.getHealth() * 10) / 10.0 + " huskHealth=" + Math.round(wearer.getHealth() * 10) / 10.0
                + " magicule=" + Math.round(TensuraStorages.getExistenceFrom(player).getMagicule()) + " litRed=" + red
                + " held=" + SkillAPI.getSkillsFrom(player).getHeldSkills().size());
    }

    /** For SHOT=duel: a Lesser Daemon with Possession in slot 1, and a Tensura direwolf of the same EP in front of it. */
    static LivingEntity becomeDaemon(ServerPlayer player) {
        boolean set = RaceAPI.getRaceFrom(player).setRace(TensuraRaces.LESSER_DAEMON.get(), false);
        var possession = io.github.manasmods.tensura.registry.skill.IntrinsicSkills.POSSESSION.get();
        Skills skills = SkillAPI.getSkillsFrom(player);
        if (skills.getSkill(possession).isEmpty()) {
            io.github.manasmods.tensura.ability.SkillHelper.learnSkill(player, new io.github.manasmods.tensura.ability.TensuraSkillInstance(possession));
        }
        TensuraStorages.getAbilityFrom(player).setAbilitySlot(0, possession, 0);
        TensuraStorages.getAbilityFrom(player).markDirty();
        EnergyHelper.setMaxAura(player, 1000);
        EnergyHelper.setMaxMagicule(player, 7000);
        TensuraStorages.getExistenceFrom(player).setAura(1000);
        TensuraStorages.getExistenceFrom(player).setMagicule(7000);
        LivingEntity wolf = (LivingEntity) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .get(net.minecraft.resources.ResourceLocation.parse("tensura:direwolf")).create(player.level());
        wolf.setPos(player.getX(), player.getY(), player.getZ() + 3);
        wolf.setYRot(180f);
        wolf.setYHeadRot(180f);
        ((net.minecraft.world.entity.Mob) wolf).setNoAi(true);
        player.level().addFreshEntity(wolf);
        EnergyHelper.setMaxAura(wolf, 1000);
        EnergyHelper.setMaxMagicule(wolf, 7000);
        TensuraStorages.getExistenceFrom(wolf).setAura(1000);
        TensuraStorages.getExistenceFrom(wolf).setMagicule(7000);
        say("daemon=" + set + " hasPossession=" + skills.getSkill(possession).isPresent());
        return wolf;
    }

    static void rested(ServerPlayer player) {
        SkillAPI.getSkillsFrom(player).getSkill(io.github.manasmods.tensura.registry.skill.IntrinsicSkills.POSSESSION.get()).ifPresent(i -> i.setCoolDowns(0));
    }

    static void duelReport(ServerPlayer player, LivingEntity wolf, String when) {
        var duel = zavi.skillextras.PossessionDuel.of(player);
        var energy = TensuraStorages.getExistenceFrom(player);
        say(when + ": spirit=" + energy.isSpiritualForm() + " duel=" + (duel == null ? "none" : "will " + Math.round(duel.will) + " foe " + Math.round(duel.foeWill)
                + " turns " + duel.turns) + " magicule=" + Math.round(energy.getMagicule()) + " spiritHealth=" + Math.round(energy.getSpiritualHealth())
                + " wolfAlive=" + wolf.isAlive() + " cooldown=" + SkillAPI.getSkillsFrom(player)
                .getSkill(io.github.manasmods.tensura.registry.skill.IntrinsicSkills.POSSESSION.get()).map(i -> i.getCoolDown(0)).orElse(-1)
                + " maxHealth=" + player.getMaxHealth() + " at=" + player.position() + " yaw=" + Math.round(player.getYRot()) + " pitch=" + Math.round(player.getXRot())
                + " wolfAt=" + wolf.position() + " sees=" + player.hasLineOfSight(wolf) + " noPhysics=" + wolf.noPhysics
                + " aimed=" + io.github.manasmods.tensura.util.ObjectSelectionHelper.getTargetingEntity(player, 5.0, false));
    }

    private static void say(String line) {
        zavi.skillextras.SkillExtras.LOG.info("[shot] {}", line);
    }
}

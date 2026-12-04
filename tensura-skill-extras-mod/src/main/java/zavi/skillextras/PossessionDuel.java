package zavi.skillextras;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A battle of wills, in turns, between a player trying to possess a mob
 * and the mob. Plain Minecraft: who may start one, and what winning and
 * losing mean in Tensura, is in tensura/Possession.
 *
 * Each side has a Will, out of 100. The player chooses one of four moves
 * (or Guard is chosen for them when the time runs out), then the mob
 * strikes back:
 *
 *   Soul Strike  wears the mob's Will down.
 *   Drain        a smaller blow that gives half of it back to the player.
 *   Guard        halves the mob's next blow.
 *   Possess      the attempt. Its chance grows as the mob's Will falls and
 *                shrinks the more EP the mob has against the player's. At
 *                no Will left it always works.
 *
 * "ratio" is the mob's EP over the player's: 1 is an even fight. A mob
 * that was already hurt starts with that much less Will, which is how
 * beating it down first helps.
 *
 * While it lasts the mob's mind is off and nothing can hurt either of the
 * two. It ends when the mob is possessed, the player's Will is gone, the
 * player gives up (closing the screen), or either of them is gone.
 */
public final class PossessionDuel {
    public enum Move { STRIKE, DRAIN, GUARD, POSSESS, FLEE }

    public enum End { NONE, WON, LOST, FLED, BROKEN }

    /** What the two ends that matter mean outside this class. */
    public interface Outcome {
        void won(ServerPlayer player, LivingEntity mob);

        void lost(ServerPlayer player, LivingEntity mob, boolean fled);
    }

    public static final double FULL = 100;
    public static final double REACH = 16;

    public static final class Duel {
        public final ServerPlayer player;
        public final LivingEntity mob;
        public final double ratio;
        public double will = FULL, foeWill;
        public boolean guarding;
        public int turns, deadline;
        public Component first = Component.empty(), second = Component.empty();
        public End end = End.NONE;
        final RandomSource random;
        final Outcome outcome;
        final boolean mindWasOff;
        final int turnTicks;

        Duel(ServerPlayer player, LivingEntity mob, double ratio, RandomSource random, Outcome outcome, int turnTicks) {
            this.player = player;
            this.mob = mob;
            this.ratio = Mth.clamp(ratio, 0.05, 20);
            this.random = random;
            this.outcome = outcome;
            this.turnTicks = turnTicks;
            this.mindWasOff = mob instanceof Mob m && m.isNoAi();
            this.foeWill = Mth.clamp(FULL * mob.getHealth() / Math.max(1f, mob.getMaxHealth()), 10, FULL);
        }

        /** The chance, 0 to 1, that a Possess works right now. */
        public double chance() {
            if (foeWill <= 0) {
                return 1;
            }
            return Mth.clamp((1 - 0.85 * foeWill / FULL) / Math.max(0.6, ratio), 0.03, 0.95);
        }

        private double swing(double base) {
            return base * (0.85 + 0.3 * random.nextDouble());
        }

        double strike() {
            return swing(22 / Math.sqrt(ratio));
        }

        double drain() {
            return swing(12 / Math.sqrt(ratio));
        }

        double blow() {
            return swing(16 * Math.sqrt(ratio));
        }
    }

    private static final Map<UUID, Duel> byPlayer = new HashMap<>();
    private static final Map<UUID, Duel> byMob = new HashMap<>();
    /** Set while this class itself is ending a duel, so that what the ending does (a possession kills the mob) is let through. */
    private static boolean settling;

    private PossessionDuel() {}

    static void register() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> settling || !in(entity));
        ServerPlayNetworking.registerGlobalReceiver(DuelNet.Act.TYPE, (act, context) -> {
            Move[] moves = Move.values();
            if (act.move() >= 0 && act.move() < moves.length) {
                act(context.player(), moves[act.move()]);
            }
        });
    }

    public static boolean in(LivingEntity entity) {
        return byPlayer.containsKey(entity.getUUID()) || byMob.containsKey(entity.getUUID());
    }

    public static Duel of(ServerPlayer player) {
        return byPlayer.get(player.getUUID());
    }

    /** Begins a duel, or gives null if either of the two is already in one. */
    public static Duel start(ServerPlayer player, LivingEntity mob, double ratio, RandomSource random, Outcome outcome) {
        if (in(player) || in(mob) || !mob.isAlive()) {
            return null;
        }
        int turnTicks = (int) (Config.get().possessionTurnSeconds * 20);
        Duel duel = new Duel(player, mob, ratio, random, outcome, turnTicks);
        byPlayer.put(player.getUUID(), duel);
        byMob.put(mob.getUUID(), duel);
        if (mob instanceof Mob m) {
            m.setNoAi(true);
        }
        mob.setDeltaMovement(Vec3.ZERO);
        duel.deadline = now(duel) + turnTicks;
        duel.first = Component.translatable("tensura_skill_extras.duel.begins", mob.getDisplayName());
        duel.second = Component.translatable(duel.foeWill < FULL - 0.5 ? "tensura_skill_extras.duel.weakened" : "tensura_skill_extras.duel.choose");
        send(duel);
        return duel;
    }

    private static int now(Duel duel) {
        return duel.player.getServer() == null ? 0 : duel.player.getServer().getTickCount();
    }

    /** The player's move, and then the mob's answer. Gives false when the player is in no duel. */
    public static boolean act(ServerPlayer player, Move move) {
        Duel duel = byPlayer.get(player.getUUID());
        if (duel == null || duel.end != End.NONE) {
            return false;
        }
        if (move == Move.FLEE) {
            duel.first = Component.translatable("tensura_skill_extras.duel.fled");
            duel.second = Component.empty();
            finish(duel, End.FLED);
            return true;
        }
        duel.turns++;
        duel.guarding = false;
        Component name = duel.mob.getDisplayName();
        switch (move) {
            case STRIKE -> {
                double hit = Math.min(duel.foeWill, duel.strike());
                duel.foeWill -= hit;
                duel.first = Component.translatable("tensura_skill_extras.duel.strike", name, whole(hit));
                Sounds.play(duel.mob, Sounds.DUEL.get("duel_strike"));
            }
            case DRAIN -> {
                double hit = Math.min(duel.foeWill, duel.drain());
                duel.foeWill -= hit;
                duel.will = Math.min(FULL, duel.will + hit / 2);
                duel.first = Component.translatable("tensura_skill_extras.duel.drain", name, whole(hit), whole(hit / 2));
                Sounds.play(duel.mob, Sounds.DUEL.get("duel_drain"));
            }
            case GUARD -> {
                duel.guarding = true;
                duel.first = Component.translatable("tensura_skill_extras.duel.guard");
                Sounds.play(duel.mob, Sounds.DUEL.get("duel_guard"));
            }
            default -> {
                if (duel.random.nextDouble() < duel.chance()) {
                    duel.first = Component.translatable("tensura_skill_extras.duel.possessed", name);
                    duel.second = Component.empty();
                    finish(duel, End.WON);
                    return true;
                }
                duel.first = Component.translatable("tensura_skill_extras.duel.resisted", name);
                Sounds.play(duel.mob, Sounds.DUEL.get("duel_fail"));
            }
        }
        if (duel.foeWill <= 0) {
            duel.foeWill = 0;
            duel.second = Component.translatable("tensura_skill_extras.duel.broken", name);
        } else {
            double blow = duel.blow() * (duel.guarding ? 0.5 : 1);
            duel.will -= blow;
            duel.second = Component.translatable(duel.guarding ? "tensura_skill_extras.duel.blow_guarded" : "tensura_skill_extras.duel.blow", name, whole(blow));
            if (duel.will <= 0) {
                duel.will = 0;
                finish(duel, End.LOST);
                return true;
            }
        }
        duel.deadline = now(duel) + duel.turnTicks;
        send(duel);
        return true;
    }

    private static String whole(double amount) {
        return String.valueOf(Math.max(1, Math.round(amount)));
    }

    private static void finish(Duel duel, End end) {
        duel.end = end;
        byPlayer.remove(duel.player.getUUID());
        byMob.remove(duel.mob.getUUID());
        if (duel.mob instanceof Mob m && !duel.mindWasOff) {
            m.setNoAi(false);
        }
        send(duel);
        settling = true;
        try {
            if (end == End.WON) {
                duel.outcome.won(duel.player, duel.mob);
            } else if (end == End.LOST || end == End.FLED) {
                Vec3 away = duel.player.position().subtract(duel.mob.position());
                double far = Math.max(0.3, away.horizontalDistance());
                duel.player.setDeltaMovement(away.x / far * 1.2, 0.5, away.z / far * 1.2);
                duel.player.hurtMarked = true;
                duel.outcome.lost(duel.player, duel.mob, end == End.FLED);
            }
        } finally {
            settling = false;
        }
    }

    public static void tick(MinecraftServer server) {
        if (byPlayer.isEmpty()) {
            return;
        }
        for (Duel duel : new ArrayList<>(byPlayer.values())) {
            ServerPlayer player = duel.player;
            LivingEntity mob = duel.mob;
            if (player.isRemoved() || player.hasDisconnected() || !player.isAlive() || !mob.isAlive() || mob.isRemoved()
                    || player.level() != mob.level() || player.distanceToSqr(mob) > REACH * REACH) {
                duel.first = Component.translatable("tensura_skill_extras.duel.over");
                duel.second = Component.empty();
                finish(duel, End.BROKEN);
            } else if (server.getTickCount() >= duel.deadline) {
                act(player, Move.GUARD);
            } else if (server.getTickCount() % 20 == 0) {
                send(duel);
            }
        }
    }

    static void clear() {
        for (Duel duel : new ArrayList<>(byPlayer.values())) {
            finish(duel, End.BROKEN);
        }
    }

    private static void send(Duel duel) {
        if (!ServerPlayNetworking.canSend(duel.player, DuelNet.State.TYPE)) {
            return;
        }
        int left = Math.max(0, (duel.deadline - now(duel) + 19) / 20);
        ServerPlayNetworking.send(duel.player, new DuelNet.State(duel.mob.getId(), duel.mob.getDisplayName(), (float) duel.will, (float) duel.foeWill,
                (int) Math.round(duel.chance() * 100), left, duel.turns, duel.first, duel.second, duel.end.ordinal()));
    }
}

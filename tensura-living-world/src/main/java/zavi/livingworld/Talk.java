package zavi.livingworld;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

/**
 * What people say when spoken to. It depends on who they are, how their
 * nation stands with the speaker, what they can see of the speaker (a
 * monster is a monster), and what is really going on in the world: the
 * nearest war camp, how two nations are getting on. Nobody says anything
 * about a player that they could not know.
 */
final class Talk {
    private Talk() {}

    private static String pick(FolkEntity who, String... lines) {
        return lines[who.getRandom().nextInt(lines.length)];
    }

    static String direction(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        String ns = dz < -Math.abs(dx) / 2 ? "north" : dz > Math.abs(dx) / 2 ? "south" : "", ew = dx > Math.abs(dz) / 2 ? "east" : dx < -Math.abs(dz) / 2 ? "west" : "";
        int far = (int) Math.sqrt((double) dx * dx + (double) dz * dz);
        return (ns.isEmpty() || ew.isEmpty() ? ns + ew : ns + "-" + ew) + ", " + (far < 150 ? "close by" : far < 500 ? "a fair walk" : "a long way");
    }

    static String line(FolkEntity who, ServerPlayerEntity player, WorldState state, int rep) {
        Faction f = who.faction();
        boolean monster = Tensura.monster(player), men = f == Faction.BRIGHTMOOR || f == Faction.VALEMONT || f == Faction.SOLENNE;
        if (rep <= LivingWorld.settings().outlawBelow) {
            return pick(who, "You have nerve, showing your face here.", "Guards! It is that one again!", "I know what you did. Everyone does.");
        }
        if (rep < -14) {
            return pick(who, "I have nothing to say to you.", "We have heard about you. Keep walking.", "Do your business and leave.");
        }
        if (who.journey() != 0) {   // met on the road
            Travel.Party party = Travel.party(state, who.journey());
            String bound = party == null ? "" : Travel.bound(state, party);
            if (!bound.isEmpty()) {
                return switch (party.kind) {
                    case CARAVAN -> pick(who, "We are bound for " + bound + ". I sell on the road too, if you have coin.", "Goods for " + bound + ". Seen any raiders on the way?");
                    case PATROL -> pick(who, "Road patrol. Home is " + bound + ".", "Keep to the road and you will be safe enough. We are riding back to " + bound + ".");
                    case PILGRIMS -> pick(who, "We walk to " + bound + ", to pray. Walk with us a while.", "The light guides our feet to " + bound + ".");
                    case ARMY -> pick(who, "We march on " + bound + (party.foe == null ? "." : ", against the " + party.foe.title + ".") + " Stand aside.",
                            "The " + f.title + " is at war. March with us or keep out of the way.", "No talk on the march. Ask the captain.");
                    case REFUGEES -> pick(who, "We are going to " + bound + ", if they will have us.", "They took everything. Have you any food to spare?");
                    default -> pick(who, "There is work at " + bound + ", they say. We mean to get there first.", "On our way to " + bound + ". The road is the dull part.");
                };
            }
        }
        if (who.underArms()) {   // one of an army, or of a garrison at the gate
            return pick(who, "Not now! Can you not see the enemy?", "Fight beside us or get behind the wall!", "For the " + f.title + "!");
        }
        if (who.journey() == 0) {
            Roads.Place home = War.placeOf(state, who.getBlockPos());
            if (home != null) {
                War.Siege siege = War.siege(state, home);
                if (siege != null) {
                    return who.job().fights() ? "The " + siege.attacker.title + " is at the south gate, " + siege.host + " of them. We are " + home.garrison + ". Will you stand with us?"
                            : pick(who, "The enemy is at the south gate! What will become of us?", "They say the " + siege.attacker.title + " takes no prisoners...", "Stay inside the walls!");
                }
                if (home.holder != null) {
                    return f == home.holder ? pick(who, "This place belongs to the " + f.title + " now. Behave, and you will have no trouble.", "Taken by force of arms, and held by it.")
                            : pick(who, "We live under the banner of the " + home.holder.title + " now. Keep your voice down.", "Our lord fled when the gate fell. One day he will come back.",
                            "The new guards take what they like. Who is there to complain to?");
                }
            }
        }
        for (War.Conflict war : state.wars) {   // a nation at war talks of little else
            if ((war.a == f || war.b == f) && who.getRandom().nextInt(3) == 0) {
                Faction enemy = war.a == f ? war.b : war.a;
                return who.job().fights() ? "We are at war with the " + enemy.title + ", " + (state.day - war.since) + " days now. If you can fight, there will be work for you at the gates."
                        : pick(who, "War with the " + enemy.title + "... my brother marched with the army.", "Prices have doubled since the war with the " + enemy.title + " began.",
                        "They say the " + enemy.title + " will be at our gate before the month is out.");
            }
        }
        // One time in three, news that is really true: where the nearest war camp is, or how the nations are getting on.
        int roll = who.getRandom().nextInt(6);
        if (roll == 0) {
            BlockPos camp = state.nearestActiveCamp(who.getBlockPos(), 1500);
            if (camp != null) {
                return "There is an orc war camp to the " + direction(who.getBlockPos(), camp) + ". " + (who.job().fights() ? "Its chief is the one to kill: the rest scatter without him."
                        : "The guild has a notice up about it. I just want it gone.");
            }
        } else if (roll == 2 && who.journey() == 0) {
            Roads.Place here = Roads.nearest(state, who.getBlockPos(), 120);
            String road = here == null ? null : Roads.word(state, here, who.getRandom());
            if (road != null) {
                return road;
            }
        } else if (roll == 1) {
            Faction other = Faction.NATIONS[who.getRandom().nextInt(Faction.NATIONS.length)];
            if (other != f) {
                int rel = state.relation(f, other);
                return rel >= 25 ? "We do good trade with the " + other.title + " these days." : rel <= -36 ? "The " + other.title + "? We sleep with one eye open."
                        : "The " + other.title + " keep to themselves, and so do we.";
            }
        }
        if (who.job() == FolkEntity.Job.LEADER) {
            if (rep < 40) {
                return switch (f) {
                    case FEDERATION -> "Stormwood is open to any who come in peace. That is all you need to know of me, for now.";
                    case IRONHOLD -> "You stand before the king of Ironhold. State your business with my ministers, not with me.";
                    case VALEMONT -> monster ? "A monster, in my hall. Somebody will answer for letting it in." : "Valemont has no need of vagabonds. Prove you are worth my time, or be gone.";
                    case SOLENNE -> monster ? "Even such as you were made for a purpose. Pray that it was a good one." : "The light keeps those who keep it. Go to the altar, child, not to me.";
                    case EVERGROVE -> "I have watched a thousand of your kind come and go. Why should I remember you?";
                    case FANGMARCH -> "Hah! You walk into the tiger's den and look me in the eye. Good. Now show me you can fight.";
                    default -> "The guild pays for work done, not for talk. Read the board.";
                };
            }
            return switch (f) {
                case FEDERATION -> "You have done right by this forest. Walk our streets as one of us.";
                case IRONHOLD -> "Ironhold remembers its friends. My smiths will see you well armed.";
                case VALEMONT -> "You have been useful to the crown. Valemont rewards what is useful.";
                case SOLENNE -> "The light has marked your deeds. Go with its blessing.";
                case EVERGROVE -> "So. You, at least, I shall remember. The grove is open to you.";
                case FANGMARCH -> "You are strong, and you are no liar. In Fangmarch that makes you kin!";
                default -> "Good work out there. There are not many I would say that to.";
            };
        }
        if (monster && men && rep < 15) {
            return pick(who, "A monster, walking in like anybody... I am watching you.", "You can talk? Hm. Do not make me regret this.", "No trouble, monster. The guard is nervous enough.");
        }
        if (monster && f == Faction.FANGMARCH && rep < 40) {
            return pick(who, "A monster? Good. They fight better than men.", "Strong is strong, whatever it looks like.", "The king likes your kind. Do not disappoint him.");
        }
        if (f == Faction.EVERGROVE && rep < 40) {
            return pick(who, "Your magicules are... loud. Do try to keep them in.", "A century ago this was all forest. It still is. We like it so.",
                    "The court sorcerers sell what they make. Not cheaply.");
        }
        if (f == Faction.SOLENNE && rep < 40 && !monster) {
            return pick(who, "The light keep you, traveller.", "Pilgrims lodge by the west cloister.", "The healers turn no one away. Almost no one.");
        }
        if (f == Faction.VALEMONT && rep < 40 && !monster) {
            return pick(who, "The king is raising another levy. Again.", "Gold opens every door in Valemont.", "They say the monsters' forest is rich. The king says so often.");
        }
        if (monster && f == Faction.FEDERATION) {
            return pick(who, "Welcome, friend. All kinds live here.", "New to the forest? Nobody here will ask what you were before.", "You will fit in. Everyone does, sooner or later.");
        }
        if (rep >= 40) {
            return pick(who, "Good to see you again!", "If you need anything, ask. You have earned it.", "They speak well of you here.");
        }
        return switch (who.job()) {
            case GUARD -> pick(who, "Keep your blade sheathed inside the walls.", "Quiet watch. I prefer it that way.", "Strangers are welcome. Trouble is not.");
            case ADVENTURER -> pick(who, "The board had better work yesterday. Somebody took the good one.", "Rank is not points. They want to know what you have killed.",
                    "If you are after the camp notice, be quick. So are we.");
            case FARMER -> pick(who, "Rain would be welcome.", "The fields do not tend themselves.", "Wheat, carrots, potatoes. I buy them all.");
            default -> switch (who.temper()) {
                case "gruff" -> pick(who, "What.", "I am busy.");
                case "timid" -> pick(who, "Oh! You startled me.", "Is it safe on the roads?");
                case "kind" -> pick(who, "Have you eaten? You look worn.", "Mind how you go out there.");
                default -> pick(who, "Fine day.", "You are not from here, are you?", "Passing through?");
            };
        };
    }
}

# Psycho Tokens

A small Fabric mod for Minecraft 1.21.1, made for The Psychos server.

- **Psycho Tokens** are a rare drop: a hostile mob killed by a player has a small chance (2% by default) of dropping one. Bosses (wither, ender dragon, warden, elder guardian) always drop several.
- **Using a token** (right-click with it in your hand) opens the **Psycho Shop**, a chest-style window. Click an item to buy it with tokens. Opening the shop does not use the token up.
- It runs entirely on the server. Players do not need the mod installed: the token is an ordinary item with a name, a glow and a hidden mark, and the shop is a standard chest window.
- Players who do have the mod (The Psychos launcher's sync gives it to everyone) see the token with its own picture, the Psychos face: ![the token](release/token-preview.png). Without the mod it looks like a glowing gold nugget and works the same.

The ready-made file is in [`release/`](release/). Put it in the pack's `mods` folder and restart the server. It needs Fabric API, which the pack already has.

## Settings

`config/psychotokens.json` in the server folder is created the first time the server starts with the mod. Edit it and run `/psychotokens reload` (or restart the server).

| Setting | Meaning |
| --- | --- |
| `dropChance` | Chance from 0 to 1 that a monster killed by a player drops a token. `0.02` is 2%. |
| `bossTokens` | Tokens a boss drops, every time. |
| `announceDrops` | Tell the player in chat when a token drops for them. |
| `shopTitle` | The title of the shop window. |
| `shop` | What is for sale, in order: `item` (an item id from the game or any mod, such as `minecraft:diamond`), `count` (how many you get) and `price` (in tokens). Up to 45 offers; an item the server does not have is skipped. |

## Commands

| Command | Who | What |
| --- | --- | --- |
| `/psychotokens balance` | everyone | How many tokens you are carrying |
| `/psychotokens shop` | anyone holding a token (operators always) | Opens the shop |
| `/psychotokens give <player> <amount>` | operators | Gives tokens |
| `/psychotokens reload` | operators | Re-reads the settings file |

## Good to know

- Tokens are carried, not banked: they sit in your inventory and drop on death like any other item.
- A token is a gold nugget underneath, so nine of them in a crafting grid make a gold ingot. Don't.
- The picture is attached to the gold nugget's model, so a resource pack that replaces that model would put the nugget look back on the token.
- Anyone who can use `/give` with item data could make tokens; that is operators only.

## Building and testing

`gradle build` makes the jar in `build/libs`. `gradle runGametest` starts a headless test server and runs the tests in `src/gametest`: a simulated player earning tokens from kills, buying from the shop, and trying every kind of click to take items without paying or to push items into the shop.

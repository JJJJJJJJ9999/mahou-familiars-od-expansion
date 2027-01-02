# Mahou Tsukai: Familiars

An addon for **Mahou Tsukai** (stepsword), with two separate projects:

| Folder | Loader | Minecraft | Java |
|---|---|---|---|
| `forge-1.20.1/` | Forge 47.x (ForgeGradle 6) | 1.20.1 | 17 |
| `neoforge-1.21.1/` | NeoForge 21.1.x (ModDevGradle 2) | 1.21.1 | 21 |

Both projects have the same gameplay. They differ only in loader-specific code: networking, events, saved data, GUI rendering and the toml/recipe formats.

## Building

```
cd forge-1.20.1      # or neoforge-1.21.1
./gradlew build      # gradlew.bat build on Windows
```
The jar is written to `build/libs/`. Put it in `mods/` along with Mahou Tsukai for the same loader and Minecraft version.

The addon does **not** need Mahou Tsukai to compile, because it reads mahou by reflection. To test with `./gradlew runClient`, drop the Mahou Tsukai jar into `run/mods/`, or uncomment the `curse.maven` line in `build.gradle`.

## Gameplay

### Familiarise scroll
* The scroll is a Mahou Tsukai spell scroll, and the Knowledge Compendium has a **Familiarise** page listing its recipe:
  1. Place a **Spell Cloth** and draw a blood circle on it.
  2. Add **2 Powdered Gold + 1 Powdered Eye** to the circle.
  3. Right-click the circle with an **empty hand** to roll it up into a **Scroll of Familiarise**.
  The circle must be drawn with your own blood. A message tells you when it's ready, or if it's missing the cloth. Neither Mahou Tsukai version you're using already uses this catalyst combination.
* The scroll uses Mahou Tsukai's scroll texture and appears in Mahou Tsukai's creative tab. It has no crafting-table recipe.
* Hold the scroll and **right-click a creature**:
  * If you are not aiming at a creature, nothing happens and the scroll is **not** used up.
  * If your familiar inventory is full, the creature is **not** familiarised and the scroll is **not** used up. A message tells you why.
  * Otherwise the scroll is consumed and the creature is tagged as familiarised for you. Bound creatures don't despawn.
* When a familiarised creature **dies from any cause** (you, another player, lava, anything else), a parchment of it goes into **your** familiar inventory. This works even if you are offline at the time.
* Any mob can be familiarised, bosses included (Wither, Ender Dragon, modded bosses). Only players and non-mob entities (armour stands, items and similar) can't be.
* A creature that is bound but still alive reserves a slot. It shows as `...` in the inventory (with its spawn egg), so you can't overfill the inventory by binding many creatures before they die.
* **Changed your mind?** Hover a `...` slot to see **which creature it is** (its name and kind). **Click it, then click it again** to cancel that binding: the slot frees up, the creature is no longer marked as yours, and nothing happens when it dies. The scroll isn't refunded.

### Spawn Scroll (Spawn Boundary)
A boundary spell, like Tangible Boundary, that spawns creatures around it. It has its own page in the Knowledge Compendium.
* **Make it:** draw a blood circle and add **1 Powdered Emerald + 1 Powdered Ender + 1 Powdered Gold**. No Mahou Tsukai spell (or the Familiarise scroll) uses this combination. Then right-click the circle with an empty hand:
  * **without a Spell Cloth**, the circle comes alive where it lies;
  * **drawn on a Spell Cloth**, it rolls up into a **Spawn Scroll**. Right-click the top of any block with the scroll to lay the active circle there (the scroll is used up).
* **Mystic Codes:** the Spawn Scroll can be slotted into a **Mystic Code** or **Mystic Code - First Sorcery** like the Familiarise scroll. Select it, then use and release the Mystic Code while looking at a block up to 8 blocks away to draw the circle on top of it. First Sorcery keeps the scroll (1 durability per circle); a plain Mystic Code uses it up.
* **Control it:** right-click the active circle with an empty hand, or **crouch + right-click** it with anything in hand, to open its sliders. Only its caster can change them.
  * **Spawns per second:** 0 to 3, in steps of 0.05 (default 1).
  * **Area:** from 8x8 up to 96x96 blocks (default 40x40), centred on the circle.
  * **Height:** 1 to 16 blocks tall (default 3: the circle's level, one below and one above), centred on the circle's level.
* **Walls and fences keep spawns out:** creatures only appear where they could walk, swim or drop to from the circle. Anything behind a wall, a fence, a fence gate, glass panes or a closed door stays empty, so you can fence off part of the area. This is re-checked every 5 seconds, so opening a gate opens that part up again. A fence can't be stepped over even though it's only one block tall; a plain one-block-high wall can be. Put it on the floor of the room, cave or field you want filled.
* **What spawns:** each spawn picks a random spot in that area and lists every kind of creature that spot's biome (or structure) can naturally have, creatures from other mods included, then spawns one of them, **each kind equally likely**. What's on the list depends on the light there right now (sunlight follows the time of day; torches and lava count too):
  * **dark** (light 7 or less: night, caves, unlit rooms): monsters and bats (no monsters on Peaceful);
  * **light** (8 or more): animals;
  * **water**: fish, squid, axolotls and other water creatures, whatever the light.
* Creatures only need room and the right kind of spot (ground creatures on solid ground, water creatures in water). Their pickier natural rules, like animals only on grass, are skipped, so they turn up on stone, snow, ice and in caves too.
* **Each creature it spawns costs its caster 2 mahou.** The circle rests while its caster is offline or has less than 2 mahou (free in creative).
* It only spawns where the server is simulating (near a player), and rests while **40 creatures** are already around it (config `spawnCircleMobCap`).
* Break it like any block to remove it.

### Familiar inventory (default key **G**)
* Starts at **6 slots**. You get **+1 slot for every 3000 maximum mahou**, up to **15**. Slots you haven't unlocked yet are shown greyed out.
* **Left-click a parchment** to open that familiar's control panel. A green dot means the familiar is on the field.
* The **Movement** and **Attack Logic** buttons open sub-buttons that apply to **every familiar currently on the field**:
  * Movement: `Call Back`, `Follow`, `Stay`, `Back`
  * Attack Logic: `Neutral`, `Defensive`, `Aggressive`, `Back`

### Control panel (one familiar)
* **Summon / Dismiss**: brings the familiar out of its parchment at full health, or sends it back.
* **Movement**
  * `Call Back`: teleports the familiar to a safe spot next to you right away. This also works across dimensions and from unloaded chunks.
  * `Follow`: the familiar walks to you along normal pathfinding, which avoids lava, fire and drops. If it falls more than 32 blocks behind, it teleports to a safe spot beside you.
  * `Stay`: the familiar stays where it is. It still hits anything that comes within reach, and ranged mobs still shoot.
  * `Back`
* **Attack Logic**
  * `Neutral` (**the default for new familiars**): attacks only what you signal. Look at an entity and press the **signal key (default V)**.
  * Attack orders from the signal key are obeyed by **every** familiar on the field, whatever its attack logic (config `ordersOverrideAttackLogic`). Set that to false if you only want Neutral familiars to listen. Orders work on any creature up to 64 blocks away, including multi-part mobs such as the Ender Dragon. The order is handed to your familiars immediately. The message says how many are attacking, and lists any that can't: too far away, set to Stay with the target out of reach, or not Neutral.
  * `Defensive`: attacks only entities that have attacked you (it remembers them for 60 seconds).
  * `Aggressive`: attacks every **hostile** mob within 16 blocks, and anything that attacks you.
  * `Back`
* **Familiar Magic**
  * `Experience`: you take remote control of the familiar. **You can still signal (V)** your other familiars while you're in it: aim from the familiar's eyes and they attack what you point at. The camera moves into it, WASD/space/shift move it, the mouse aims and left-click attacks. Your body stays where it is. Press the **exit key (default B)** to return. **Flying familiars** (ghasts, blazes, phantoms, bees, parrots, allays, vexes, bats, and modded flyers that use standard flying movement) can be flown freely: W/A/S/D to move, **Space to rise, Shift to descend** (config `experienceFlySpeed`).
  * `Back`
* **Release**: frees the slot and lets the creature go. It steps out **in front of you** as an ordinary wild creature again (no longer yours, without its familiar levels). A fallen familiar just has its parchment removed. You have to click it twice to confirm.
* **Back to Familiars**: returns to the familiar inventory.

### Mystic Code support
* The Familiarise scroll can be slotted into a Mahou Tsukai **Mystic Code** like any other scroll (sneak + right-click the Mystic Code to open its slots).
* Select the slot, then use and release the Mystic Code while looking at a creature (up to 24 blocks away) to familiarise it.
* **Mystic Code - First Sorcery** never uses up the scroll. Each successful bind costs 1 durability instead.
* A plain **Mystic Code** uses up one scroll per successful bind.
* Nothing is spent when the bind fails, such as when nothing is targeted, the creature is already bound or your familiar inventory is full.

### Summoning cleanses
A familiar comes out of the familiar inventory clean, whether summoned or revived: harmful effects such as poison, wither and slowness are removed, freezing is thawed and fire is put out. Helpful effects are kept.

### Summons leave with their summoner
When a familiar is dismissed or called back from another dimension, whatever it summoned goes with it: an evoker's vexes and fangs, a modded summoner's minions, and its arrows and fireballs still in flight. It recognises summons that name the familiar as their owner (the standard Minecraft way, which most mods use). It never removes another familiar, a player or dropped items.

### Familiar levels (1 to 15)
* Every familiar starts at **level 1** and earns XP from its kills. A kill is worth half the victim's max health (a zombie gives 10 XP). Kills by its projectiles, explosions, fangs, sonic booms or dragon's breath count too, and so do kills while you control it in Experience.
* Each level needs a bit more XP (20 XP for level 2, then +10 more per level), so level 15 takes about 120 zombie-sized kills. Change this with the `familiarXpMultiplier` config.
* **Every level** gives:
  * **More max HP**, reaching **+40 at level 15**. Levelling up also heals the familiar by the amount gained.
  * **+5% damage on all of its attacks**, so +70% at level 15. That includes melee hits, arrows, fireballs, shulker bullets, evoker fangs, sonic booms, wither skulls, dragon's breath and creeper explosions.
  * **+2% speed**, so +28% at level 15. That covers walking and flying speed, plus how fast you fly when riding or experiencing it.
* The level and XP show in the familiar inventory tooltip and the control panel, and you get a message and sound when a familiar levels up. Killing yourself or your own familiars gives no XP.

### How familiars fight
* **Modded familiars keep their own attacks** (config `moddedFamiliarsUseOwnAI`, on by default). A wizard from another mod still casts its spells, a modded archer still shoots, and abilities the mod gave the mob still trigger. The familiar system only decides *whom* it fights: your attack orders, its attack logic, protecting you, and standing down with V. It still follows, stays, levels up and never hurts you or your other familiars. Turn the option off to give modded familiars the built-in melee / ranged attacks instead (useful if one particular mob misbehaves). Vanilla mobs and bosses always use the built-in attacks below.
* **Brain-based mobs** (Warden, piglins, hoglins, goats, frogs, axolotls, villagers, ...) have their vanilla brain behaviours removed while summoned, so they follow Follow/Stay and attack orders like every other familiar.
* **Special attacks** (config `specialAttacks`):
  * **Warden**: melees anything in reach. At 3 to 15 blocks it charges and fires its **sonic boom**, which ignores armour, has a 3 second cooldown and uses the vanilla animation and sounds. Its Darkness pulse no longer affects its owner, and it never digs back into the ground.
  * **Creeper**: swells and **explodes** next to its target. By default it survives its own blast with a 4 second cooldown (config `creeperSurvivesExplosion`); if you turn that off, it dies and becomes a ghost. Whether the blast breaks blocks follows the `mobGriefing` game rule.
  * **Ghast**: **large fireballs** from up to 40 blocks away. It keeps its distance and flies after its target.
  * **Blaze**: bursts of **three small fireballs**.
  * **Shulker**: **homing bullets** that cause levitation.
  * **Evoker**: **fang lines** along the ground. It never summons vexes.
  * **Vex**: flies straight **through walls** when following you or chasing a target, and when you fly it in Experience, just like a wild vex.
  * **Skeletons, strays, witches, snow golems, drowned, pillagers, llamas** and other standard ranged mobs keep their normal ranged attack. Every familiar can also melee when close.
  * **Pillagers and crossbow piglins** load and fire their crossbows. A pillager or piglin with no crossbow in hand fights in melee instead.
* **Wither and Ender Dragon familiars** have their vanilla AI switched off while summoned and are driven by a dedicated boss controller instead:
  * They follow you through the air, Stay where you leave them, hover near whatever they're fighting, and obey attack orders, attack logic and the V stand-down like any other familiar.
  * **Wither**: all three heads track the familiar's target (no more random victims) and it fires wither skulls at that target only.
  * **Ender Dragon**: fights like the real boss. It **circles** its target about 20 blocks out, breathing **dragon fireballs** at it, then every few seconds it roars and **dives straight in** to tackle and **bite**, swoops on past and climbs back into its circle to do it again. Its fireballs fly through the dragon itself, you and your familiars, and where they land they hurt everything close by (12 damage) as well as leaving the lingering dragon's breath cloud. Its wings and head only hit what it's fighting, never you, your familiars or its rider, and it doesn't smash through blocks. Outside its dives it stays at least 6 blocks above the ground. A summoned dragon that dies skips the death animation and its XP reward, so it can't be farmed.
  * Both can be ridden and flown in Experience. Right-click any part of the Ender Dragon (head, body, wings, tail) to climb on.
  * The Ender Dragon is fully animated (wings, flight, body parts) while it follows you, fights, comes back when called and is ridden. Its own boss-fight flight is switched off while it's your familiar.
* **Friendly fire is blocked**: nothing a familiar does (melee, explosions, fireballs, fangs, sonic booms) can damage its owner or the owner's other familiars, including the exploding creeper itself.
* Familiars switch to melee against targets their normal attack can't hurt: endermen dodge projectiles, fire-immune mobs ignore blaze fireballs, witch potions heal undead and raiders, snowballs only hurt blazes, and evoker fangs never hit other illagers.
* The attack signal (V) looks past your own familiars, so a big familiar such as an iron golem standing in front of you doesn't block the order.
* When you **Experience** a familiar, left-click uses the same attacks, with the same ranges and cooldowns.

### Your own boundaries spare your familiars
* Your familiars ignore **your own** Mahou Tsukai boundaries. Drain Life doesn't hurt them, Displacement doesn't move them, Gravity doesn't pull them, Alarm doesn't go off for them, and they walk straight through your Tangible boundary's walls.
* **Other players' boundaries still affect them normally.**
* This works by adding your familiars to Mahou Tsukai's own "immune to this caster" check (the one that already spares you and your tamed pets). As a side effect, your other Mahou Tsukai spells that use that check also spare your familiars.
* **Contracts count too:** the familiars of a player contracted with the boundary's caster are treated the same way. Displacement, Drain Life and the caster's other boundaries leave them alone, and they walk through the caster's Tangible Boundary.
* It's done with two small Mixins (`mahou_familiars.mixins.json`). If a future Mahou Tsukai update renames those parts, the Mixins switch themselves off instead of crashing.

### Sun protection
* Summoned zombies, zombie villagers, drowned, skeletons and strays that aren't already wearing a helmet get an **unbreakable leather cap**, so they don't burn in daylight. The cap never drops (config `sunCaps`).
* **Phantom familiars** take no damage from the sun either. They still burn in lava and fire.

### Riding flying familiars
* **Right-click one of your own flying familiars with an empty hand** to ride it. This works for ghasts, blazes, phantoms, bees, parrots, allays, vexes, bats and modded flyers.
* **W/A/S/D** fly in the direction you're looking, **Space** goes up, **Left Alt** goes down (rebindable), and **Shift** dismounts as usual.
* While you're riding, the familiar's own AI is paused. It goes back to its Follow/Stay and attack logic as soon as you get off.
* **It still fights when you signal it.** Point at an enemy and press the signal key (V): while you keep steering, your mount attacks that enemy whenever it's within reach of one of its attacks (fireballs, stings, sonic booms and so on).

### Riding four-legged familiars
* **Right-click one of your own four-legged familiars with an empty hand** to ride it, for free: no saddle, no taming, no mahou. This works for ravagers, horses, donkeys, mules, llamas, camels, cows, mooshrooms, pigs, sheep, goats, spiders, wolves, cats, ocelots, foxes, polar bears, pandas, hoglins, zoglins, striders and sniffers. Creatures from other mods count if they're animals or monsters built like a four-legged animal (at least 0.9 blocks wide and no taller than 1.6 times their width).
* **W/A/S/D** walk in the direction you're looking, **Space** jumps, and **Shift** dismounts. Spiders climb straight up walls when you walk into them. It walks at its own speed (a bit livelier than on its own), faster with familiar levels, and slower in water. It takes no fall damage while you ride it.
* A saddled horse you're steering yourself rides the normal Minecraft way instead.
* **Ravagers fixed:** a ridden ravager used to stand frozen, because Minecraft hands a ravager's steering to whoever sits on it. It now rides like the others. Ground mounts also stay firmly on the ground every tick now, so they step up blocks and jump reliably.
* Its own AI is paused while you ride, and comes back when you get off.
* **It still fights when you signal it (V):** ride it up to the enemy and it attacks whenever the enemy is within reach of one of its attacks (a bite, a ravager's charge, a llama's spit...).

### Calling familiars off
* Press the **signal key (V) while looking at empty air**: every familiar drops what it was attacking and any active order is cleared.
* They won't go back to those targets on their own (for up to 5 minutes), unless the target attacks you again or you order an attack on it.

### Health, death, ghosts and revival
* Dismissing a familiar **keeps its current HP**. It comes back with that HP the next time you summon it.
* If a summoned familiar **dies**, its parchment is marked *Fallen* (red tint). Summoning it again brings out its **ghost**: a pale, translucent, floating copy that can't move, fight, be hurt or be targeted.
* **Shift + right-click the ghost** (owner only) to revive it for **50 mahou**. The familiar returns to life on the spot at full HP.
* In the familiar inventory:
  * **Summon All** summons every resting familiar. Fallen ones appear as ghosts.
  * **Desummon All** sends every familiar on the field back to its parchment.
  * **Revive All (N Mahou)** revives every fallen familiar, whether its ghost is on the field or it is resting in its parchment. The button shows the total cost, and hovering over it shows your current mahou. If you can't afford them all, it revives as many as you can pay for.
* Revive costs are taken through Mahou Tsukai's own mana code, so attuned gems count and your mahou bar updates. Reviving is free in creative mode.

### Passive healing
* Summoned familiars regain **1 HP every 2 seconds** once they've been **out of combat for 5 seconds** (no target and no recent damage). By default this only happens **in the Overworld**. The amount, interval and Overworld-only rule are all configurable.

### Familiar glow
Your own summoned familiars have a gold outline that shows through walls, so you can tell them apart from normal mobs. Only you see it.

### Od flow
Od is this addon's name for mana. All of Mahou Tsukai's own text says "Od" instead of "mana" too.

**Turning it on.** Press **H** to switch Od flow on or off. While it's on, Od runs through your body and strengthens it. It costs nothing to keep running.

**The Od Flow section.** Press **U**, or click the **Od** button beside your inventory, to open it. An **Inventory** button takes you back.
* The section shows a body diagram with a slider for each part: Head, Torso, Arms and Legs.
* Each slider moves on its own; the others stay where they are. A **Total** line shows the sum. You can leave some Od unused (under 100%), but a split **over 100% turns the total red and isn't saved**. Lower another part until it's 100% or less and it saves again.
* Preset buttons: **Balanced** (25% in each part), or **Head**, **Torso**, **Arms** or **Legs**, which put 70% in that part and 10% in each of the others.
* Hover over a part to see what it gives you now, and what it would give with 100% there.

**How strong it is.**
* **Arms, Legs and Torso** have exact values at **50,000 max mahou** for **25%** and for **100%** in the part (table below). Shares in between fall on a straight line, and below 25% fade towards vanilla.
* **Head:** the table shows what 25% gives at 50,000 max mahou. Every further 25% adds the same again, up to 90% for resistances.
* Everything grows steadily with max mahou from nothing at 0 up to the table values at 50,000, and stops there. Mining speed only starts rising above 1,000 max mahou.
* When Od changes your max health (turning Od flow on or off, or moving Od into or out of the Torso), you keep the same **percentage** of health. For example, 30/60 becomes 10/20 and the other way round.
* **Step height** is the exception. With 25% or more in Legs it reaches 1 block at 1,500 max mahou and 2 blocks at 2,000, and never goes higher.
* The values are fixed in the code and can't be changed in the config.
* Bonuses are written into your **base** attributes, so potions and gear still stack on top.
* **Armour toughness is never changed by Od.** Only real armour adds it.
* The buffs apply only while Od flow is on **and** your appearance isn't **No Leakage**.

| Part | 25% in the part (50,000 max mahou) | 100% in the part (50,000 max mahou) |
|---|---|---|
| **Arms** | Attack damage 40, mining speed ×25, knockback 15, attack speed 4/s (vanilla; see note), half-sphere crater 3 wide | Attack damage 50, mining speed ×40, knockback 30, attack speed 5/s, half-sphere crater 5 wide |
| **Legs** | Walk 5 blocks/s, jump 2 blocks, safe fall 25 blocks, fall damage ×0.7, swim ~4 blocks/s, step 2 blocks | Walk 6 blocks/s, jump 4 blocks, safe fall 45 blocks, fall damage ×0.5, swim ~8 blocks/s, step 2 blocks |
| **Torso** | Max health 40 (×2), Od armour 74.11 | Max health 60 (×3), Od armour 74.64 |
| **Head** | Poison/wither damage −80%, freezing −90%, 50% chance to resist ailments, −60% hunger, +1 HP/s (7+ food), +10,000 Od/s | Poison/wither −90%, freezing −90%, 90% ailment resistance, −90% hunger, +4 HP/s, +40,000 Od/s |

Note: the 25% attack speed (2/s) is lower than vanilla's 4/s. Od never makes you weaker, so it stays at vanilla.

**Mahou regeneration keeps growing past 50,000.** Every other stat stops at 50,000 max mahou, but Od mahou regen scales on with your max mahou: 10,000/s (25% Head) at 50,000, 20,000/s at 100,000, 30,000/s at 150,000 and so on (40,000 / 80,000 / 120,000 with 100% Head).

**Fire and lava protection.** While Od flow is on in **Contained** or **Od Leak** (not No Leakage), your Od shields you from fire and lava, whatever your allocation. It starts at **1,000 max mahou** with no protection and rises evenly to **complete immunity at 10,000** (about 50% at 5,500). Fully immune, you take no damage from fire, lava, burning or magma blocks, and you stop burning. Od Leak doesn't boost this one.

While you're in **Od Leak**, all of these are multiplied by **1.6**, except mahou regeneration, which stops completely (from every source, not just the Head). The stat list in the Od Flow menu shows the boosted values while you leak.

**Running on water.** With **Od Leak** on and at least **15,000 max mahou**, still water holds you up like solid ground: walk, sprint and jump across lakes and oceans. Hold **Shift** to sink in and swim. Flowing water (rivers' moving parts, waterfalls) doesn't hold you, and if you're already under water you need to climb out onto the surface first.

**Fist craters.** Breaking a block while not sneaking, with an empty hand **or with a tool or block in your hand**, punches a **half-sphere** dent into the surface, rounding away from you in the direction you're looking.
* Its size follows your Arms share and max mahou: 5 blocks across (2 deep past the block you hit) at 100% Arms with 50,000 max mahou, and 3 across at 25%.
* You can switch fist craters off with **Fist craters: On / Off** in the Od Flow menu (saved per player). Off stops both kinds: breaking blocks and fully charged hits on creatures.
* The crater is carved over a few moments rather than all at once, to keep the game smooth.
* It only takes blocks you could break within about **1 second** at your current mining speed, with whatever you're holding (so a pickaxe lets it take more stone). Obsidian only goes once you're fast enough.
* It skips unbreakable blocks, liquids and anything with contents (chests, furnaces...).
* It respects claims and spawn protection.
* **Every block the crater removes is given back** as its own item, so it can be placed again: stone stays stone, grass blocks stay grass blocks. The items appear together in full stacks where you punched (a door or tall plant counts once).
* A fully charged hit on a **creature**, with or without anything in hand, makes the same half-sphere crater, starting where the creature is (its blocks drop too).
* Sneak to mine normally.

**Od armour.** The Torso's armour comes from an Od armour set. It can't be seen in or taken out of any inventory, can't break, and can't be removed.

**No armour cap.** Vanilla caps armour at 30 points, and its damage maths stops improving past 20. Both limits are lifted for players.
* Up to 20 armour points, damage reduction works exactly like vanilla.
* Above 20 it keeps rising, with smaller gains as it climbs: 40 armour blocks about 89%, 74 about 94%. It never reaches 100%. Toughness (from real armour only) still helps against big hits, as in vanilla.
* Normal armour stacks on top of Od armour.

**Landing craters.** While Od flow is on, landing after a fall of 5 blocks or more leaves a bowl-shaped crater under you.
* The further you fell, the bigger it is: about 3 blocks across after a 10-block fall, 19 after a 40-block fall, and 33 at most after 64 blocks or more.
* It follows the same rules as fist craters: carved over a moment, skips containers, liquids and unbreakable blocks, respects claims, and **gives back every block it removes** as items, in stacks at the centre.
* You can switch landing craters off with **Fall craters: On / Off** in the Od Flow menu (saved per player), separately from fist craters. You still land as hard as before; only the crater is skipped.

**Punch shockwaves.** From **5,000 max mahou**, a fully charged bare-fist hit on a creature (with Od flow on) sends out a shockwave.
* It knocks everything around the target back, and deals 15% of your punch damage to everything except the target, which takes the normal hit.
* Your familiars, your pets and players you can't hurt (no PvP) are spared.
* It grows from 2 blocks at 5,000 max mahou to 10 blocks at 50,000.

### Aura colour
Click **Aura colour** in the Od Flow section to choose the colour of your Od. Click or drag on the **colour wheel** (hue around the edge, stronger colour towards the rim), set **Brightness** (all the way down to pitch black) and **Transparency** (0 to 90% see-through) with the sliders, or pick one of 16 swatches (the last one is black). The preview shows your colour at your transparency over a checkerboard. Transparency applies to your Od armour shell, your Od Leak cone and your film, for everyone who sees them. Everyone sees it on your Od armour shell and your Od Leak film. The swirl texture is neutral grey, so the shell and the leak cone show exactly the colour you pick. Dark colours work too, down to pitch black: the shell and cone get a dark, see-through layer under their glow, since glowing light alone can never look darker than what's behind it.

### Od appearance (hold J)
Hold **J**, point at an option, and let go of J (or click the option).
* **No Leakage:** no Od shows outside your body. Other players' Od Leak can't detect you. Your Od flow buffs are switched off while you hide like this.
* **Contained:** Od flows over your body. An Od armour shell in your aura colour covers every part holding at least 10% of your Od. Picking this switches Od flow on.
* **Od Leak:** your Od keeps spreading outwards, about 20 blocks a second, up to 30 blocks per 1,000 max mahou (300 blocks at 10,000). Picking this switches Od flow on.
  * **Pouring your Od out multiplies every Od flow stat by 1.6** while you leak: attack damage, mining speed, knockback, attack speed, jump height, safe fall, walking and swimming speed, step height, max health, armour, crater size and the Head's health regen and resistances (resistances still top out at 90%). Fall damage taken is divided by 1.6 again. In exchange, **all mahou regeneration stops** while you leak: Mahou Tsukai's own regeneration, the Head's Od regen, and any regen from items, effects or other mods. Your mahou pool can only go down until the leak ends (spending still works).
  * Everyone can see it as a faint, see-through film in your aura colour. It spreads out from your feet across floors, up walls and over ceilings, covering the surfaces around you as it grows, with a brighter leading edge. It only coats surfaces you can actually see: it doesn't show through floors or walls, so caves under your feet stay hidden.
  * A towering **cone** of your aura also spirals around you. Its round base sits at your feet (5 blocks across at 50,000 max mahou) and its tip points 45 blocks up into the sky, smaller with less max mahou. A half sphere of the same width dips into the ground below the base, so the aura still wraps around your feet when you jump. It rises over about a second and a half when the leak starts.
  * Every creature inside it gets a small circle on your screen, seen through walls. The circle is always the same size, and 70% see-through so you can still see the creature behind it. **Invisible creatures are marked too**: invisibility potions, the invisible flag, and invisibility effects from Mahou Tsukai or other mods. If an invisibility hides a creature from your game entirely, the server tells your game where it is twice a second (it only looks for invisible creatures, so it stays cheap). It's colour-coded:
    * **purple:** a modded creature
    * **green:** peaceful
    * **white:** neutral
    * **red:** attacks you on sight
    * **blue:** a player
  * **Sensing range** grows with the leak, up to **20 blocks at 100 max mahou**, rising evenly to **75 blocks at 50,000 max mahou** (about 1.1 blocks per 1,000). The film itself still spreads further.
  * Only creatures your game has loaded are shown; ones too far away to be loaded get no circle.
  * A line at the top of the screen shows the current range and how many creatures you sense.
  * **Od Flow menu options** (your own game only, saved between sessions):
    * **Sense limit:** type how many creatures Od Leak marks at most, nearest first. Leave it empty or click **All** to mark every creature in range.
    * **Range:** how far Od Leak senses creatures, in blocks. Leave it empty to sense as far as your max mahou allows (hover the box to see that distance); a number lowers it, but can't raise it past your limit. Lowering it also means fewer creatures to check, so it's lighter on your game.
    * **Film: Shown / Hidden:** hides every Od Leak film (yours and other players') for you. The circles, cone and buffs stay.

### Od Talisman
Craft one (shapeless) from **paper + gold nugget + amethyst shard**.
* **Right-click:** save your current Od split into it.
* **Left-click:** load the saved split.
* **Sneak + right-click:** rename it for free.

The tooltip shows the saved percentages, and a talisman holding a saved split shimmers.

### Performance
* Every new screen uses flat colour fills only, with no menu blur on 1.21.1, which also applies to the familiar screens. The Od armour is one extra model pass, like wearing a piece of armour.
* **The Od Leak film is built in the background.** The game copies the block data of a 16×16×16 section (cheap), and a separate background thread works out the film from that copy. Finished sections are uploaded to the graphics card a few per frame and then drawn with one call each, skipping any section that's off screen. The film is only built within about 56 blocks of your camera, and at most two players' films show at once.
* **Od Leak watches your frame rate.** It learns your normal FPS while no Od Leak is on screen. While one is, if FPS drops clearly below normal it automatically scales itself down until FPS recovers, then slowly raises detail again. Scaling down means:
  * fewer film updates per tick
  * a shorter film range (down to about 24 blocks)
  * one player's film instead of two
  * sensing creatures less often (every 2 ticks normally, up to every 12)
  * a simpler aura cone
* **Detection circles.** Every circle is the same small texture, all drawn in one go: one draw call in total, and one point worked out per creature. There's no glowing outline (which drew every creature a second time and ran a full-screen effect).
* **The Od Leak cone is culled and cheaper to build.** A cone that's off screen (its whole 45-block height is checked) isn't drawn at all. Building it used about 8 trig calculations per piece, thousands per leaking player every frame; the circle is now worked out once and turned, so it's about 4 per cone.
* **Particles show through the aura.** The cone is drawn as a see-through glow that doesn't hide what's behind it, so particles, flames, spell effects and the like inside or behind it are still visible.
* **Detection runs on your own game, in the background.** Your game already knows every creature it has loaded, so the server no longer searches the leak's area (up to 600 blocks across) and sends the results. Every few ticks your game quickly notes nearby creatures, and a background thread sorts them nearest first and applies your sense limit.

### Mahou Tsukai performance patches
These make Mahou Tsukai's own effects lighter without changing how they look. If a Mahou Tsukai update changes the code they patch, they switch themselves off and it renders as normal.
* **Mystic Eyes of Leyline Perception:** Mahou Tsukai checked about 40,000 columns for leylines every frame and drew every beam piece and rune ring as its own draw call, often thousands per frame. The leyline map is now only worked out again when you move to another block, and everything is drawn together, one draw per texture. The 100-block view range is unchanged.
* **Rho Aias:** its petals and rings are drawn together instead of one draw each. The shield's projectile sweep (every entity within 30 blocks) now runs only on the server, every other tick, instead of every tick on the server and on every client.
* **Blood circles are culled:** Mahou Tsukai switched off Minecraft's culling for its circles, so every circle in range was drawn every frame, even behind you or behind the camera. Circles outside your view are skipped now.
* **Blood circles are drawn together:** each circle is about a dozen small pieces in 9 textures, and Minecraft drew every piece separately, so each circle cost about a dozen draw calls per frame. All the circles on screen are now collected and drawn at once, one draw per texture, however many circles there are. With a shader pack (Iris/Oculus), circles are drawn the normal way so they still work with the shaders.
* **Nearest circles only:** by default only the **3 nearest** blood circles in view are drawn. Change the number in the **Circles** box in the Od Flow menu (your own game only, saved in `config/mahou_familiars-client.properties`); leave it empty to draw them all. Circles that aren't drawn still work as normal.
* **Tangible Boundary walls:** each wall is thousands of hidden blocks, and every one was being drawn every frame even though it only shows a glow for a second after something bumps into it. Now only the sides that were just bumped are drawn. Each of those blocks (and every other Mahou Tsukai block that has nothing to do each tick) also got an empty update every tick, on your game and on the server, thousands per wall. They no longer get one. This is what made FPS go up when you turned Tangible Boundaries off.
* **Render styles:** Mahou Tsukai created a fresh, uniquely named render style for every circle piece and rune ring each frame. On 1.21.1 each one was also kept in a cache that never shrinks, so it slowly grew while those effects were on screen. One style per texture is reused now.

### Server performance
* **Od Leak costs the server very little** now (see above): your own game finds the creatures. The server only looks for invisible creatures in your sensing range, twice a second.
* **Tangible Boundary walls** check a quarter of their blocks each tick, instead of every block of the wall every tick. Each part is still checked 5 times a second, and the border guard stops anything crossing a gap in between.
* **Craters** (fists, landing, Gandr) remove at most 300 blocks per tick. That keeps the block updates sent to nearby players small, so big craters don't cause lag spikes; a large crater takes a second or two to finish.
* **Head Od regen** updates your mahou bar every 5 seconds instead of every second. Mahou Tsukai's update packet carries your whole mahou state each time.
* **Rho Aias** projectile sweeps: see Mahou Tsukai performance patches.

### Staff of Explosive Od Condensation
* **1.20.1 blast effect:** on Forge 1.20.1 the explosion is now drawn like Mahou Tsukai 1.21.1 draws it: a white-hot core and a fiery shell that swell out and fade, nine smaller fireballs bursting around it a moment later, and three rings of smoke rolling outwards. Mahou Tsukai 1.20.1 only filled the area with vanilla explosion particles.
* **Everyone nearby sees the explosion effect.** Mahou Tsukai meant to send its big blast visual to every player within 128 blocks, but it sent it to the caster instead, once per nearby player. Other players only ever saw a plain vanilla explosion, and the caster's game drew the effect several times over. Now the caster gets it once and every other player within 128 blocks gets it too (AOE and big explosion modes).
* In AOE mode, its explosive projectile normally only blows up when it hits something. Now it also detonates by itself:
  * after travelling **50 blocks**;
  * as soon as it flies past the server's simulation distance (it used to freeze in mid-air there, still visible but never moving);
  * if it stops moving for half a second for any other reason.

### Mahou Tsukai balance caps
* **Gandr craters** (config `gandrCraters`): Gandr blasts a half-sphere crater where it hits, pointing along the shot. It's a single block at low max mahou and grows with your max mahou up to **10 blocks across at 10,000 max mahou**. Gandr's crater blocks drop nothing. It never breaks chests or anything else that holds items, mahoujin and blood circles (anything with a block entity), obsidian, crying obsidian, bedrock and other unbreakable blocks, or Tangible Boundary walls. Claimed land is respected: blocks you couldn't break yourself there are left alone.
* **Gandr** deals at most **100 damage**. With Mahou Tsukai's default settings (0.01 damage per max mahou) it stops growing at 10,000 max mahou.
  * **Damage floor for tough enemies:** against anything with more than 100 health (it would survive the cap), if its armour or resistances cut Gandr's hit below 10 damage, Gandr deals its real damage instead, up to 10. A Gandr that's weaker than 10 deals its full damage; anything stronger deals at least 10.
* **Caliburn** stops at **100 attack damage**.
  * A Caliburn that's already stronger is brought down to 100 as soon as it's in your inventory.
  * Clarent and Morgan grow the same way but aren't affected.

### Caliburn (and Od-powered hits) always cut
* Some creatures (usually modded ones with their own damage rules, caps or hit cooldowns) shrug off most of **Caliburn**'s melee hits: no knockback, and damage only now and then. Caliburn's hits on creatures are now **forced**:
  * the creature's hit cooldown is cleared before each swing, so a hit straight after another isn't swallowed;
  * the swing goes through as a normal hit (crits, enchantments, sweeps, knockback);
  * if the creature still lost no health, the hit's damage is taken straight off its health (absorption hearts first), it's knocked back and flinches, and it dies normally, with its loot, if that's enough.
* **The same goes for your own hits while your Od flow is on**: punches with an empty hand, and swings with a tool, a block or anything else in hand all get the forced hit, using your current attack damage (Od Arms included). With Od flow off, only Caliburn does.
* Damage is scaled by how charged your swing was, as normal. **A shield that blocks the hit still blocks it.** Players are left to the normal rules (armour, shields, PvP), and so are your own familiars and armour stands.

### Drain Life: no boundary limit
* Mahou Tsukai only lets one caster run a limited number of **Drain Life** boundaries at once (its active-circle limit, 9 by default). That limit is lifted: place as many as you like. Other circles keep their limits.

### Tangible Boundary: a true wall
Mahou Tsukai's **Tangible Boundary** now holds like a real barrier.
* **Unbreakable border:** survival players, explosions and mobs (vanilla or modded) can't break its border blocks. If something deletes one directly, as some modded mobs do, it's put back within a tick.
* **Mobs kept out:** a mob walking or flying into the border from outside is frozen in place (its speed wiped and its pathfinding stopped) and pushed back away from the border.
* **Mobs kept in:** anything trapped inside is frozen and pushed back inwards whenever it reaches the border, so it can't push or clip its way out.
* **No teleporting across:** endermen, ender pearls and chorus fruit can't teleport across the border, in or out. Commands like /tp still work.
* **No getting through by any route:** every tick, anything that crossed the border anyway (mobs that ignore collisions and move by setting their own position, like Don't Go Out's Dweller, or mobs that noclip or teleport) is put straight back where it was. A hostile or modded creature that suddenly appears inside an established boundary is thrown back out through the nearest wall. Animals, villagers, golems and pets of the caster or contracted players can still be born or built inside.
* **Fully removed when broken:** breaking the boundary's circle takes down all of its border blocks. Leftover border blocks from boundaries broken before this update are cleaned up automatically when you go near them.
* **Who passes through:** the boundary's caster, their familiars, every player contracted with the caster (Mahou Tsukai only counted contracts one way round, so some contracted players used to get blocked) and those players' familiars. Spectators aren't affected either.
* **Resize it:** **crouch + right-click** the boundary's blood circle (anything can be in your hand) to open a size slider, from 5x5x5 up to 65x65x65 blocks (it's a cube around the circle). The wall comes down and goes back up at the new size on the boundary's next cycle. Only its caster (or an operator in creative) can resize it; new boundaries still start at Mahou Tsukai's configured size.
* **Bodies stay put:** the stand-in body left behind during **Familiar Magic: Experience** counts as its owner. If you're the caster or contracted with them, your body stays exactly where you left it, in this boundary and in Mahou Tsukai's other boundaries (Displacement, Drain Life and so on).

### Keybinds
All of them can be changed under *Options → Controls → Key Binds → Mahou Tsukai: Familiars*.

| Action | Default |
|---|---|
| Open familiar inventory | G |
| Signal attack (for Neutral familiars) | V |
| Exit Experience | B |
| Descend while riding a flying familiar | Left Alt |
| Toggle Od flow | H |
| Open the Od Flow section | U |
| Od appearance wheel (hold) | J |

### Other behaviour
* Familiars never target their owner or the owner's other familiars. Hostile mobs lose their normal targeting when summoned, so a summoned zombie won't hunt players.
* By default, summoned familiars drop **no loot or XP** when they die, so you can't farm them by resummoning. If a summoned familiar dies, its parchment stays in your inventory and you can summon it again.
* If you change dimension, familiars set to Follow come with you. Familiars set to Follow that were left behind in unloaded chunks catch up automatically.

### Max mahou growth rate
* **`/maxmahourate <amount>`** (operators): spending that much mahou gives you **1 max mahou**, for everyone on the server. For example, `/maxmahourate 50` means every 50 mahou spent is +1 max mahou; spending 500 at once gives +10. Leftovers carry over to your next cast.
* While it's set it replaces Mahou Tsukai's own growth rules (its counter and its slower growth at high max mahou). Mahou Tsukai's max mahou cap still applies.
* `/maxmahourate` on its own shows the current rate. `/maxmahourate default` goes back to Mahou Tsukai's rules.
* It's saved in the server config as `maxMahouRate` (0 = Mahou Tsukai's rules).
* **`/odflowenabled true|false`** (operators): `false` turns Od flow off for the whole server. Everyone online is switched off at once, and players who join later stay off. Nobody can switch it on again with **H**, the Od Flow menu or the Od Leak / Contained modes (the game says so if they try). The Od Flow menu (**U**) and its button in the inventory are hidden. Familiars, Gandr craters and everything else outside Od flow keep working. `true` lets players use Od flow again (nobody is switched back on automatically). `/odflowenabled` on its own shows the current setting.
* It's saved in the server config as `odFlowEnabled` (true = players can use Od flow).
* **`/odregenscale true|false`** (operators): passive mahou regen that scales with max mahou. It's **200 mahou a second at 1,000 max mahou** and **4,000 a second at 10,000**, rising in a straight line beyond that. It only works while Od flow is off for the whole server (`/odflowenabled false`), and stops as soon as players can use Od flow again. It adds to Mahou Tsukai's own regen. `/odregenscale` on its own shows the setting.
* It's saved in the server config as `odRegenScale` (false = off).

## Config (`serverconfig/mahou_familiars-server.toml`)
`baseSlots` (6), `maxSlots` (15), `mahouPerSlot` (3000), `followTeleportDistance` (32), `summonsDropLoot` (false), `reviveMahouCost` (50), `passiveHealAmount` (1.0), `passiveHealIntervalTicks` (40), `passiveHealOverworldOnly` (true), `specialAttacks` (true), `creeperSurvivesExplosion` (true), `ordersOverrideAttackLogic` (true), `experienceFlySpeed` (0.45), `sunCaps` (true), `familiarXpMultiplier` (1.0), `maxMahouRate` (0), `odFlowEnabled` (true), `odRegenScale` (false).

## Notes and limitations
* The **Od** button only appears on the survival inventory. In creative, press **U** instead.
* Text that Mahou Tsukai draws in code rather than through its language file can still say "mana".
* **Mahou Tsukai hooks:** Mahou Tsukai doesn't publish an API, so the addon finds its code by name at runtime (`compat/MahouCompat.java`, `compat/ScrollRitual.java`, `client/CompendiumPatch.java`). These were checked against Mahou Tsukai **1.20.1 v1.34.74** and **1.21.1 v1.36.31**. If a future Mahou Tsukai update renames something, nothing crashes: the affected feature turns off and a warning is written to the log.
* **Slot growth uses *maximum* mahou**, which is the amount that increases as you level up.
* Mobs not listed above whose attacks aren't standard melee or ranged (guardian lasers, breezes, phantom swoops, the ravager's roar) fight with plain melee.
* **Experience has no distance limit.** Your real player travels with the familiar **in Spectator mode** so the world keeps loading around it, while a copy of your body (with your skin) stays where you were standing. Spectator mode makes you truly invisible: other players aren't even sent your character, so no armour, held item or health-bar mod (such as Neat) can show you. You can't be hurt or targeted and don't pick up items or XP. Your previous game mode is restored when you return. A small crosshair is drawn so you can still aim. Hostile mobs near your body will go for it, and if anything hits the body you **snap back into it and take the damage**. Leaving Experience, the familiar dying, or being dismissed also returns you to the body. So does logging out or a server crash mid-Experience (you'll be put back on your next login). Familiars on Follow stay with your body while you're away. The area around the body is kept loaded, so they keep guarding it and the body stays vulnerable however far you go. Possessing a creeper, spider or enderman gives you their vanilla view shader.

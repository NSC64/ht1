# Builds a roofed sparring arena around you and gears you up.
# Run once:  /function ht1:arena
gamerule keepInventory true
gamerule mobGriefing false
gamerule doFireTick false
difficulty hard

# clear the area, floor, walls, roof
fill ~-12 ~-1 ~-12 ~12 ~-1 ~12 minecraft:stone_bricks
fill ~-12 ~ ~-12 ~12 ~6 ~12 minecraft:air
fill ~-13 ~-1 ~-13 ~13 ~-1 ~13 minecraft:stone_bricks
fill ~-13 ~ ~-13 ~-13 ~5 ~13 minecraft:stone_bricks
fill ~13 ~ ~-13 ~13 ~5 ~13 minecraft:stone_bricks
fill ~-13 ~ ~-13 ~13 ~5 ~-13 minecraft:stone_bricks
fill ~-13 ~ ~13 ~13 ~5 ~13 minecraft:stone_bricks
fill ~-13 ~6 ~-13 ~13 ~6 ~13 minecraft:stone_bricks
# lights in the corners (indoor arena: bots never burn)
fill ~-11 ~5 ~-11 ~-10 ~5 ~-10 minecraft:glowstone
fill ~10 ~5 ~-11 ~11 ~5 ~-10 minecraft:glowstone
fill ~-11 ~5 ~10 ~-10 ~5 ~11 minecraft:glowstone
fill ~10 ~5 ~10 ~11 ~5 ~11 minecraft:glowstone

# fair test gear
item replace entity @s weapon.mainhand with minecraft:netherite_sword
item replace entity @s weapon.offhand with minecraft:shield
item replace entity @s armor.head with minecraft:netherite_helmet
item replace entity @s armor.chest with minecraft:netherite_chestplate
item replace entity @s armor.legs with minecraft:netherite_leggings
item replace entity @s armor.feet with minecraft:netherite_boots
give @s minecraft:golden_apple 16
give @s minecraft:ender_pearl 8
say [HT1] Arena ready. /function ht1:bot to spawn a sparring bot (enable "Target mobs" in the O menu).

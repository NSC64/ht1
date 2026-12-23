# Spawns one armed sparring bot next to you.
# Run as often as you like:  /function ht1:bot
summon minecraft:zombie ~ ~ ~
attribute @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:max_health base set 40
attribute @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:movement_speed base set 0.32
attribute @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:follow_range base set 48
# hits like a player with a netherite sword (default zombie damage + sword)
attribute @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:attack_damage base set 3
item replace entity @e[type=minecraft:zombie,sort=nearest,limit=1] weapon.mainhand with minecraft:netherite_sword
item replace entity @e[type=minecraft:zombie,sort=nearest,limit=1] armor.head with minecraft:netherite_helmet
item replace entity @e[type=minecraft:zombie,sort=nearest,limit=1] armor.chest with minecraft:netherite_chestplate
item replace entity @e[type=minecraft:zombie,sort=nearest,limit=1] armor.legs with minecraft:netherite_leggings
item replace entity @e[type=minecraft:zombie,sort=nearest,limit=1] armor.feet with minecraft:netherite_boots
# zombies are undead: instant DAMAGE heals them (instant health would kill)
effect give @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:instant_damage 1 5 true
effect give @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:fire_resistance 999999 0 true

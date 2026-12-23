# Spawns a stationary training dummy (for timing/aim tests):  /function ht1:dummy
summon minecraft:zombie ~ ~ ~ {NoAI:1b, Silent:1b}
attribute @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:max_health base set 1000
attribute @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:follow_range base set 0
item replace entity @e[type=minecraft:zombie,sort=nearest,limit=1] armor.chest with minecraft:netherite_chestplate
effect give @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:instant_health 1 10 true
effect give @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:fire_resistance 999999 0 true
effect give @e[type=minecraft:zombie,sort=nearest,limit=1] minecraft:resistance 999999 1 true

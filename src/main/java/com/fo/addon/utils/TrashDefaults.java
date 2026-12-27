package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

public final class TrashDefaults {
   public static final List<String> DEFAULT_WHITELIST_IDS = List.of(
      "minecraft:sand",
      "minecraft:end_crystal",
      "minecraft:ender_chest",
      "minecraft:totem_of_undying",
      "minecraft:firework_rocket",
      "minecraft:experience_bottle",
      "minecraft:splash_potion",
      "minecraft:glowstone",
      "minecraft:obsidian",
      "minecraft:crafting_table",
      "minecraft:quartz",
      "minecraft:respawn_anchor",
      "minecraft:netherite_sword",
      "minecraft:netherite_pickaxe",
      "minecraft:netherite_shovel",
      "minecraft:netherite_axe",
      "minecraft:netherite_hoe",
      "minecraft:netherite_helmet",
      "minecraft:netherite_chestplate",
      "minecraft:netherite_leggings",
      "minecraft:netherite_boots",
      "minecraft:diamond_sword",
      "minecraft:diamond_pickaxe",
      "minecraft:diamond_shovel",
      "minecraft:diamond_axe",
      "minecraft:diamond_hoe",
      "minecraft:diamond_helmet",
      "minecraft:diamond_chestplate",
      "minecraft:diamond_leggings",
      "minecraft:diamond_boots",
      "minecraft:piston",
      "minecraft:sticky_piston",
      "minecraft:golden_apple",
      "minecraft:enchanted_golden_apple",
      "minecraft:elytra",
      "minecraft:redstone_block",
      "minecraft:ender_pearl",
      "minecraft:diamond_block",
      "minecraft:diamond",
      "minecraft:netherite_ingot",
      "minecraft:ancient_debris",
      "minecraft:trident",
      "minecraft:golden_carrot",
      "minecraft:mace",
      "minecraft:cobweb",
      "minecraft:shulker_box",
      "minecraft:white_shulker_box",
      "minecraft:orange_shulker_box",
      "minecraft:magenta_shulker_box",
      "minecraft:light_blue_shulker_box",
      "minecraft:yellow_shulker_box",
      "minecraft:lime_shulker_box",
      "minecraft:pink_shulker_box",
      "minecraft:gray_shulker_box",
      "minecraft:light_gray_shulker_box",
      "minecraft:cyan_shulker_box",
      "minecraft:purple_shulker_box",
      "minecraft:blue_shulker_box",
      "minecraft:brown_shulker_box",
      "minecraft:green_shulker_box",
      "minecraft:red_shulker_box",
      "minecraft:black_shulker_box"
   );

   private TrashDefaults() {
   }

   public static List<Item> toItems() {
      return toItems(new Item[0]);
   }

   public static List<Item> toItems(Item... extras) {
      LinkedHashSet<Item> out = new LinkedHashSet<>(DEFAULT_WHITELIST_IDS.size() + (extras == null ? 0 : extras.length));

      for (String id : DEFAULT_WHITELIST_IDS) {
         Item item = BuiltInRegistries.ITEM.getValue(Identifier.tryParse(id));
         if (item != null) {
            out.add(item);
         }
      }

      if (extras != null) {
         for (Item extra : extras) {
            if (extra != null) {
               out.add(extra);
            }
         }
      }

      return new ArrayList<>(out);
   }
}

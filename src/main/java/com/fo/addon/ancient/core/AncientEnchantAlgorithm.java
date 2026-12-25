package com.fo.addon.ancient.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AncientEnchantAlgorithm {
   private static final Map<String, Integer> ITEM_ENCHANTABILITY = Map.of(
      "minecraft:diamond_hoe", 14, "minecraft:diamond_leggings", 10, "minecraft:iron_leggings", 9
   );

   private AncientEnchantAlgorithm() {
   }

   public static int enchantability(String itemId) {
      return ITEM_ENCHANTABILITY.getOrDefault(itemId, 0);
   }

   public static List<AncientEnchantAlgorithm.EnchantInstance> getAvailable(int cost, String itemId, List<String> source, AncientEnchantData data) {
      List<AncientEnchantAlgorithm.EnchantInstance> results = new ArrayList<>();
      boolean isBook = "minecraft:book".equals(itemId);

      for (String enchId : source) {
         AncientEnchantData.Enchantment ench = data.enchant(enchId);
         if (ench != null && (isBook || data.isItemSupported(itemId, ench.supportedItems()))) {
            for (int level = ench.maxLevel(); level >= ench.minLevel(); level--) {
               int minCost = ench.minCostBase() + ench.minCostPerLevel() * (level - 1);
               int maxCost = ench.maxCostBase() + ench.maxCostPerLevel() * (level - 1);
               if (cost >= minCost && cost <= maxCost) {
                  results.add(new AncientEnchantAlgorithm.EnchantInstance(enchId, level, ench.weight()));
                  break;
               }
            }
         }
      }

      return results;
   }

   public static List<AncientEnchantAlgorithm.EnchantInstance> select(
      AncientRandom rng, String itemId, int enchantmentCost, List<String> source, AncientEnchantData data
   ) {
      List<AncientEnchantAlgorithm.EnchantInstance> results = new ArrayList<>();
      int enchantable = enchantability(itemId);
      if (enchantable == 0) {
         return results;
      }

      int cost = enchantmentCost + 1 + rng.nextInt(enchantable / 4 + 1) + rng.nextInt(enchantable / 4 + 1);
      float span = (rng.nextFloat() + rng.nextFloat() - 1.0F) * 0.15F;
      cost = Math.max(1, Math.round(cost * (1.0F + span)));
      List<AncientEnchantAlgorithm.EnchantInstance> available = getAvailable(cost, itemId, source, data);
      if (available.isEmpty()) {
         return results;
      }

      AncientEnchantAlgorithm.EnchantInstance first = weightedRandom(rng, available);
      if (first != null) {
         results.add(first);
      }

      for (; rng.nextInt(50) <= cost; cost /= 2) {
         if (!results.isEmpty()) {
            filterCompatible(available, results.get(results.size() - 1).enchantment(), data);
         }

         if (available.isEmpty()) {
            break;
         }

         AncientEnchantAlgorithm.EnchantInstance next = weightedRandom(rng, available);
         if (next != null) {
            results.add(next);
         }
      }

      return results;
   }

   private static AncientEnchantAlgorithm.EnchantInstance weightedRandom(AncientRandom rng, List<AncientEnchantAlgorithm.EnchantInstance> items) {
      int totalWeight = 0;

      for (AncientEnchantAlgorithm.EnchantInstance e : items) {
         totalWeight += e.weight();
      }

      if (totalWeight <= 0) {
         return null;
      }

      int selection = rng.nextInt(totalWeight);

      for (AncientEnchantAlgorithm.EnchantInstance e : items) {
         selection -= e.weight();
         if (selection < 0) {
            return e;
         }
      }

      return null;
   }

   private static void filterCompatible(List<AncientEnchantAlgorithm.EnchantInstance> items, String target, AncientEnchantData data) {
      items.removeIf(e -> !data.areCompatible(e.enchantment(), target));
   }

   public record EnchantInstance(String enchantment, int level, int weight) {
   }
}

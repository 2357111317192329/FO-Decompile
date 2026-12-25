package com.fo.addon.ancient.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AncientLootEvaluator {
   private AncientLootEvaluator() {
   }

   public static List<AncientLootEvaluator.ItemStack> roll(AncientLootTable table, long seed, AncientEnchantData data) {
      return roll(table, seed, data, AncientEnchantData.SourceMode.MC_NATIVE);
   }

   public static List<AncientLootEvaluator.ItemStack> roll(AncientLootTable table, long seed, AncientEnchantData data, AncientEnchantData.SourceMode mode) {
      AncientRandom rng = new AncientRandom(seed);
      List<AncientLootEvaluator.ItemStack> out = new ArrayList<>();

      for (AncientLootTable.Pool pool : table.pools) {
         int rollCount = resolveRolls(pool.rolls(), rng);

         for (int i = 0; i < rollCount && pool.totalWeight() > 0; i++) {
            int idx = rng.nextInt(pool.totalWeight());
            int cumulative = 0;

            for (AncientLootTable.Entry entry : pool.entries()) {
               cumulative += entry.weight();
               if (idx < cumulative) {
                  if (!"minecraft:empty".equals(entry.type())) {
                     AncientLootEvaluator.MutableStack stack = new AncientLootEvaluator.MutableStack(entry.name());
                     applyFunctions(stack, entry.functions(), rng, data, mode);
                     out.add(stack.freeze());
                  }
                  break;
               }
            }
         }
      }

      return out;
   }

   private static int resolveRolls(Object rolls, AncientRandom rng) {
      if (rolls instanceof Number n) {
         return n.intValue();
      } else {
         if (rolls instanceof Map<?, ?> m) {
            String type = strOf(m.get("type"), "");
            if ("minecraft:uniform".equals(type)) {
               return mthNextInt(rng, intOf(m.get("min"), 0), intOf(m.get("max"), 0));
            }

            if ("minecraft:constant".equals(type)) {
               return intOf(m.get("value"), 1);
            }
         }

         return 1;
      }
   }

   private static void applyFunctions(
      AncientLootEvaluator.MutableStack stack,
      List<Map<String, Object>> functions,
      AncientRandom rng,
      AncientEnchantData data,
      AncientEnchantData.SourceMode mode
   ) {
      for (Map<String, Object> func : functions) {
         String type = strOf(func.get("function"), "");
         switch (type) {
            case "minecraft:set_count":
               int newCount = numberProviderInt(func.get("count"), rng);
               boolean add = Boolean.TRUE.equals(func.get("add"));
               stack.count = add ? stack.count + newCount : newCount;
               break;
            case "minecraft:set_damage":
               numberProviderFloat(func.get("damage"), rng);
               break;
            case "minecraft:enchant_with_levels":
               applyEnchantWithLevels(stack, func, rng, data, mode);
               break;
            case "minecraft:enchant_randomly":
               applyEnchantRandomly(stack, func, rng, data, mode);
            case "minecraft:set_potion":
         }
      }
   }

   private static int numberProviderInt(Object provider, AncientRandom rng) {
      if (provider instanceof Number n) {
         return n.intValue();
      } else {
         if (provider instanceof Map<?, ?> m) {
            String type = strOf(m.get("type"), "");
            if ("minecraft:uniform".equals(type)) {
               return mthNextInt(rng, numberProviderInt(m.get("min"), rng), numberProviderInt(m.get("max"), rng));
            }

            if ("minecraft:constant".equals(type)) {
               return intOf(m.get("value"), 0);
            }
         }

         return 1;
      }
   }

   private static double numberProviderFloat(Object provider, AncientRandom rng) {
      if (provider instanceof Number n) {
         return n.doubleValue();
      } else {
         if (provider instanceof Map<?, ?> m) {
            String type = strOf(m.get("type"), "");
            if ("minecraft:uniform".equals(type)) {
               double min = numberProviderFloat(m.get("min"), rng);
               double max = numberProviderFloat(m.get("max"), rng);
               return min + rng.nextFloat() * (max - min);
            }

            if ("minecraft:constant".equals(type)) {
               return dblOf(m.get("value"), 0.0);
            }
         }

         return 1.0;
      }
   }

   private static void applyEnchantWithLevels(
      AncientLootEvaluator.MutableStack stack, Map<String, Object> func, AncientRandom rng, AncientEnchantData data, AncientEnchantData.SourceMode mode
   ) {
      int cost = numberProviderInt(func.get("levels"), rng);
      List<String> source = data.resolveLevelsSource(func.get("options"), mode);
      apply(stack, AncientEnchantAlgorithm.select(rng, stack.id, cost, source, data));
   }

   private static void applyEnchantRandomly(
      AncientLootEvaluator.MutableStack stack, Map<String, Object> func, AncientRandom rng, AncientEnchantData data, AncientEnchantData.SourceMode mode
   ) {
      Object sourceOption = func.get("options");
      if (sourceOption == null) {
         sourceOption = func.get("enchantments");
      }

      List<String> source = data.resolveRandomSource(sourceOption, mode);
      boolean isBook = "minecraft:book".equals(stack.id);
      List<String> valid = new ArrayList<>();

      for (String enchId : source) {
         AncientEnchantData.Enchantment ench = data.enchant(enchId);
         if (ench != null && (isBook || data.isItemSupported(stack.id, ench.supportedItems()))) {
            valid.add(enchId);
         }
      }

      if (!valid.isEmpty()) {
         AncientEnchantData.Enchantment ench = data.enchant(valid.get(rng.nextInt(valid.size())));
         if (ench != null) {
            apply(stack, List.of(new AncientEnchantAlgorithm.EnchantInstance(ench.id(), mthNextInt(rng, ench.minLevel(), ench.maxLevel()), ench.weight())));
         }
      }
   }

   private static void apply(AncientLootEvaluator.MutableStack stack, List<AncientEnchantAlgorithm.EnchantInstance> enchants) {
      if (!enchants.isEmpty()) {
         if ("minecraft:book".equals(stack.id)) {
            stack.id = "minecraft:enchanted_book";
         }

         stack.enchantments.addAll(enchants);
      }
   }

   public static boolean hasEnchantedGoldenApple(List<AncientLootEvaluator.ItemStack> items) {
      for (AncientLootEvaluator.ItemStack s : items) {
         if ("minecraft:enchanted_golden_apple".equals(s.id())) {
            return true;
         }
      }

      return false;
   }

   public static boolean hasSwiftSneak(List<AncientLootEvaluator.ItemStack> items, int level) {
      for (AncientLootEvaluator.ItemStack s : items) {
         if ("minecraft:enchanted_book".equals(s.id())) {
            for (AncientEnchantAlgorithm.EnchantInstance e : s.enchantments()) {
               if ("minecraft:swift_sneak".equals(e.enchantment()) && e.level() == level) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   public static boolean matches(List<AncientLootEvaluator.ItemStack> items, LootTarget target) {
      boolean gold = hasEnchantedGoldenApple(items);
      boolean swift = hasSwiftSneak(items, 3);

      return switch (target) {
         case ENCHANTED_GOLDEN_APPLE -> gold;
         case SWIFT_SNEAK_3 -> swift;
         case BOTH -> gold && swift;
      };
   }

   public static String label(List<AncientLootEvaluator.ItemStack> items) {
      boolean gold = hasEnchantedGoldenApple(items);
      boolean swift = hasSwiftSneak(items, 3);
      if (gold && swift) {
         return "两者";
      } else if (gold) {
         return "附魔金";
      } else {
         return swift ? "迅捷3" : null;
      }
   }

   static int mthNextInt(AncientRandom rng, int minInclusive, int maxInclusive) {
      return minInclusive >= maxInclusive ? minInclusive : rng.nextInt(maxInclusive - minInclusive + 1) + minInclusive;
   }

   private static String strOf(Object o, String def) {
      return o instanceof String s ? s : def;
   }

   private static int intOf(Object o, int def) {
      return o instanceof Number n ? n.intValue() : def;
   }

   private static double dblOf(Object o, double def) {
      return o instanceof Number n ? n.doubleValue() : def;
   }

   public static final class ItemStack {
      private final String id;
      private int count;
      private final List<AncientEnchantAlgorithm.EnchantInstance> enchantments = new ArrayList<>();

      ItemStack(String id, int count) {
         this.id = id;
         this.count = count;
      }

      public String id() {
         return this.id;
      }

      public int count() {
         return this.count;
      }

      public List<AncientEnchantAlgorithm.EnchantInstance> enchantments() {
         return List.copyOf(this.enchantments);
      }

      private void setCount(int value) {
         this.count = value;
      }
   }

   private static final class MutableStack {
      String id;
      int count;
      final List<AncientEnchantAlgorithm.EnchantInstance> enchantments = new ArrayList<>();

      MutableStack(String id) {
         this.id = id;
         this.count = 1;
      }

      AncientLootEvaluator.ItemStack freeze() {
         AncientLootEvaluator.ItemStack out = new AncientLootEvaluator.ItemStack(this.id, this.count);
         out.enchantments.addAll(this.enchantments);
         return out;
      }
   }
}

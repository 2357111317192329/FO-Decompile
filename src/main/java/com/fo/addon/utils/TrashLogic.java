package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class TrashLogic {
   private TrashLogic() {
   }

   public static boolean shouldDrop(TrashLogic.Mode mode, boolean listConfigured, boolean itemInList) {
      if (!listConfigured) {
         return false;
      } else {
         return mode == TrashLogic.Mode.BLACKLIST ? itemInList : !itemInList;
      }
   }

   public static List<TrashLogic.BookRule> rulesFromLevelMap(Map<String, Integer> levelMap) {
      List<TrashLogic.BookRule> rules = new ArrayList<>();
      if (levelMap != null && !levelMap.isEmpty()) {
         for (Entry<String, Integer> e : levelMap.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && e.getValue() > 0) {
               rules.add(new TrashLogic.BookRule(Set.of(e.getKey()), e.getValue()));
            }
         }

         return rules;
      } else {
         return rules;
      }
   }

   public static boolean bookMatches(List<TrashLogic.BookRule> rules, Map<String, Integer> bookEnchants) {
      if (rules != null && !rules.isEmpty() && bookEnchants != null && !bookEnchants.isEmpty()) {
         for (TrashLogic.BookRule rule : rules) {
            if (rule != null && rule.enchantIds() != null && !rule.enchantIds().isEmpty()) {
               for (Entry<String, Integer> e : bookEnchants.entrySet()) {
                  if (rule.enchantIds().contains(e.getKey()) && e.getValue() == rule.level()) {
                     return true;
                  }
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public record BookRule(Set<String> enchantIds, int level) {
   }

   public enum Mode {
      BLACKLIST("黑名单"),
      WHITELIST("白名单");

      private final String display;

      Mode(String display) {
         this.display = display;
      }

      @Override
      public String toString() {
         return this.display;
      }
   }
}

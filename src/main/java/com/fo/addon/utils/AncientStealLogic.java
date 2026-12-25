package com.fo.addon.utils;

import java.util.Map;

public final class AncientStealLogic {
   public static final String SWIFT_SNEAK_ID = "minecraft:swift_sneak";

   private AncientStealLogic() {
   }

   public static int swiftSneakLevel(Map<String, Integer> enchantLevels) {
      if (enchantLevels != null && !enchantLevels.isEmpty()) {
         Integer level = enchantLevels.get("minecraft:swift_sneak");
         return level == null ? 0 : Math.max(0, level);
      } else {
         return 0;
      }
   }

   public static boolean shouldSteal(boolean inStealItems, int swiftSneak, int minLevel) {
      return inStealItems ? true : minLevel > 0 && swiftSneak >= minLevel;
   }

   public static boolean shouldScanContainer(boolean targetKnown, boolean isChestBlock) {
      return targetKnown && isChestBlock;
   }

   public static int delayTicks(int base, int randomBound, int randomValue) {
      int d = Math.max(0, base);
      return randomBound <= 0 ? d : d + Math.max(0, Math.min(randomValue, randomBound - 1));
   }
}

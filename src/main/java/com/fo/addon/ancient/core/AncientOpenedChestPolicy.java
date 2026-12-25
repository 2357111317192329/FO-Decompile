package com.fo.addon.ancient.core;

public final class AncientOpenedChestPolicy {
   private AncientOpenedChestPolicy() {
   }

   public static AncientOpenedChestPolicy.Decision decide(boolean serverSyncsLootTable, boolean lootTablePresent) {
      if (lootTablePresent) {
         return AncientOpenedChestPolicy.Decision.UNOPENED;
      } else {
         return serverSyncsLootTable ? AncientOpenedChestPolicy.Decision.OPENED : AncientOpenedChestPolicy.Decision.UNKNOWN;
      }
   }

   public enum Decision {
      UNOPENED,
      OPENED,
      UNKNOWN;
   }
}

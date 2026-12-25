package com.fo.addon.utils;

public class PickupNextLogic {
   public static PickupNextLogic.PickupNext decide(PickupNextLogic.PickupKind done, boolean hasFullShulker, boolean pendingTable) {
      return switch (done) {
         case SHULKER_BOX -> hasFullShulker
            ? PickupNextLogic.PickupNext.PLACE_ENDER_CHEST
            : (pendingTable ? PickupNextLogic.PickupNext.MINE_CRAFTING_TABLE : PickupNextLogic.PickupNext.MINING);
         case CRAFTING_TABLE -> PickupNextLogic.PickupNext.MINING;
         case ENDER_CHEST -> pendingTable ? PickupNextLogic.PickupNext.MINE_CRAFTING_TABLE : PickupNextLogic.PickupNext.MINING;
      };
   }

   public enum PickupKind {
      SHULKER_BOX,
      CRAFTING_TABLE,
      ENDER_CHEST;
   }

   public enum PickupNext {
      MINING,
      MINE_CRAFTING_TABLE,
      PLACE_ENDER_CHEST;
   }
}

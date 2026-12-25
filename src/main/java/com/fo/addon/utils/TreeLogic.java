package com.fo.addon.utils;

public final class TreeLogic {
   private TreeLogic() {
   }

   public static TreeLogic.Action decide(boolean upIsSapling, boolean upIsAirOrReplaceable, boolean useBoneMeal, boolean hasBoneMeal, boolean hasSapling) {
      if (useBoneMeal && !hasBoneMeal) {
         return TreeLogic.Action.NONE;
      } else if (upIsSapling) {
         return useBoneMeal && hasBoneMeal ? TreeLogic.Action.BONEMEAL : TreeLogic.Action.NONE;
      } else {
         return upIsAirOrReplaceable && hasSapling ? TreeLogic.Action.PLANT : TreeLogic.Action.NONE;
      }
   }

   public enum Action {
      BONEMEAL,
      PLANT,
      NONE;
   }
}

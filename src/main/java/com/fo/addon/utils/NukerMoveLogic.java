package com.fo.addon.utils;

public final class NukerMoveLogic {
   private NukerMoveLogic() {
   }

   public static NukerMoveLogic.Action decide(boolean hasSandDrops, boolean hasAnySandNear, boolean pathing) {
      if (pathing) {
         return NukerMoveLogic.Action.WAIT;
      } else if (hasSandDrops) {
         return NukerMoveLogic.Action.PICKUP;
      } else {
         return hasAnySandNear ? NukerMoveLogic.Action.MOVE_TO_SAND : NukerMoveLogic.Action.WAIT;
      }
   }

   public enum Action {
      PICKUP,
      MOVE_TO_SAND,
      WAIT;
   }
}

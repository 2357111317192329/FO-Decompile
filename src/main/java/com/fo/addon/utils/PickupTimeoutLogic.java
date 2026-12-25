package com.fo.addon.utils;

public final class PickupTimeoutLogic {
   public static final int MAX_TIMEOUT_TICKS = 200;

   private PickupTimeoutLogic() {
   }

   public static PickupTimeoutLogic.Action decide(boolean isShulkerPickup, int remainingTicks) {
      if (remainingTicks > 0) {
         return PickupTimeoutLogic.Action.WAIT;
      } else {
         return isShulkerPickup ? PickupTimeoutLogic.Action.DISCONNECT : PickupTimeoutLogic.Action.RETRY;
      }
   }

   public enum Action {
      WAIT,
      RETRY,
      DISCONNECT;
   }
}

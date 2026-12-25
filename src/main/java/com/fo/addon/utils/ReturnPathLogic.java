package com.fo.addon.utils;

public final class ReturnPathLogic {
   public static final int REPATH_INTERVAL = 20;
   public static final int TIMEOUT_TICKS = 600;
   public static final double DEFAULT_RETURN_DISTANCE = 2.5;

   private ReturnPathLogic() {
   }

   public static boolean shouldRepath(int stateTick, int lastGotoTick, boolean isPathing) {
      return stateTick - lastGotoTick >= 20 || !isPathing;
   }

   public static boolean timedOut(int stateTick) {
      return stateTick > 600;
   }

   public static boolean shouldReturnBeforeTakeoff(boolean switchOn, boolean onGround, boolean hasWaypoints, double distanceToLanding, double threshold) {
      if (!switchOn) {
         return false;
      } else if (!onGround) {
         return false;
      } else {
         return !hasWaypoints ? false : distanceToLanding > threshold;
      }
   }
}

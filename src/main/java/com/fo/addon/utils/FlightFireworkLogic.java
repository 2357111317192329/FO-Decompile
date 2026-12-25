package com.fo.addon.utils;

public final class FlightFireworkLogic {
   private FlightFireworkLogic() {
   }

   public static boolean shouldUseFirework(boolean climbing, boolean emergencyClimb, int stateTick, int lastFireworkTick, int intervalTicks) {
      return emergencyClimb
         ? stateTick - lastFireworkTick >= Math.max(1, intervalTicks)
         : climbing && stateTick - lastFireworkTick >= Math.max(1, intervalTicks);
   }
}

package com.fo.addon.utils;

public final class ShipFilterLogic {
   private ShipFilterLogic() {
   }

   public static boolean shouldIncludeShip(boolean ignoreVisited, boolean blacklisted, boolean sessionSkipped) {
      return !sessionSkipped && (ignoreVisited || !blacklisted);
   }
}

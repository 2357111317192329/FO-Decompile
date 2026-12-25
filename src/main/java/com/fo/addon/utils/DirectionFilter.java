package com.fo.addon.utils;

public final class DirectionFilter {
   private DirectionFilter() {
   }

   public static boolean shouldKeep(int px, int pz, int tx, int tz, boolean north, boolean south, boolean east, boolean west) {
      double dx = tx - px;
      double dz = tz - pz;
      if (Math.abs(dx) >= Math.abs(dz)) {
         return dx >= 0.0 ? east : west;
      } else {
         return dz >= 0.0 ? south : north;
      }
   }
}

package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;

public final class StashChestSpotLogic {
   public static final int MAX_RADIUS = 3;

   private StashChestSpotLogic() {
   }

   public static List<int[]> candidates(int chestX, int chestY, int chestZ) {
      List<int[]> out = new ArrayList<>();

      for (int r = 1; r <= 3; r++) {
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) == r) {
                  out.add(new int[]{chestX + dx, chestY, chestZ + dz});
                  out.add(new int[]{chestX + dx, chestY + 1, chestZ + dz});
               }
            }
         }
      }

      return out;
   }

   public static double score(boolean hasLos, double distSq, int dy) {
      double s = hasLos ? 0.0 : 1000000.0;
      s += distSq;
      if (dy != 0) {
         s += 4.0;
      }

      return s;
   }
}

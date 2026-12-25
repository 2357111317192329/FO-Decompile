package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.List;

public final class StandSpotLogic {
   private StandSpotLogic() {
   }

   public static List<int[]> candidates(int boxX, int boxY, int boxZ, int radius) {
      List<int[]> out = new ArrayList<>();
      int r = Math.max(1, radius);

      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            if (dx != 0 || dz != 0) {
               for (int dy = -1; dy <= 1; dy++) {
                  out.add(new int[]{boxX + dx, boxY + dy, boxZ + dz});
               }
            }
         }
      }

      return out;
   }

   public static List<int[]> withoutBelow(int boxY, List<int[]> candidates) {
      List<int[]> out = new ArrayList<>();

      for (int[] c : candidates) {
         if (c[1] >= boxY) {
            out.add(c);
         }
      }

      return out;
   }

   public static List<int[]> adjacentCandidates(int boxX, int boxY, int boxZ) {
      List<int[]> out = new ArrayList<>();

      for (int dx = -1; dx <= 1; dx++) {
         for (int dz = -1; dz <= 1; dz++) {
            if (dx != 0 || dz != 0) {
               out.add(new int[]{boxX + dx, boxY, boxZ + dz});
               out.add(new int[]{boxX + dx, boxY + 1, boxZ + dz});
            }
         }
      }

      return out;
   }
}

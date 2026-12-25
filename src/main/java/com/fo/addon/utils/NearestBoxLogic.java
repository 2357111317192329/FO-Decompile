package com.fo.addon.utils;

import java.util.List;
import java.util.Set;

public final class NearestBoxLogic {
   private NearestBoxLogic() {
   }

   public static int select(int px, int py, int pz, List<int[]> boxes, Set<Integer> excluded) {
      int best = -1;
      long bestDist = Long.MAX_VALUE;

      for (int i = 0; i < boxes.size(); i++) {
         if (!excluded.contains(i)) {
            int[] b = boxes.get(i);
            long dx = b[0] - px;
            long dy = b[1] - py;
            long dz = b[2] - pz;
            long d = dx * dx + dy * dy + dz * dz;
            if (d < bestDist) {
               bestDist = d;
               best = i;
            }
         }
      }

      return best;
   }
}

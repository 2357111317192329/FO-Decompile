package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class NukerSphericalLogic {
   private NukerSphericalLogic() {
   }

   public static List<int[]> offsets(int range) {
      List<int[]> list = new ArrayList<>();

      for (int x = -range; x <= range; x++) {
         for (int y = -range; y <= range; y++) {
            for (int z = -range; z <= range; z++) {
               list.add(new int[]{x, y, z});
            }
         }
      }

      list.sort(Comparator.comparingDouble(v -> v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
      return list;
   }
}

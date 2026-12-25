package com.fo.addon.utils;

public final class SearchExpansionLogic {
   public static final int MAX_EXPANDED_RANGE = 50000;

   private SearchExpansionLogic() {
   }

   public static int ringCount(int rangeBlocks, int spacingBlocks) {
      return Math.max(1, rangeBlocks / spacingBlocks + 1);
   }

   public static int maxRing(int spacingBlocks, int baseRing) {
      return Math.max(baseRing, 50000 / spacingBlocks + 1);
   }

   public static boolean isRingBoundary(int drx, int drz, int ring) {
      if (ring <= 0) {
         return false;
      }

      int ax = Math.abs(drx);
      int az = Math.abs(drz);
      return ax == ring || az == ring;
   }
}

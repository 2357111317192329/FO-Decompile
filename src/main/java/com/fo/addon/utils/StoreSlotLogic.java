package com.fo.addon.utils;

public final class StoreSlotLogic {
   private StoreSlotLogic() {
   }

   public static int findSandTargetSlot(int[] counts, boolean[] isSand, int maxStack, int incoming) {
      int firstEmpty = -1;

      for (int i = 0; i < counts.length; i++) {
         if (counts[i] == 0) {
            if (firstEmpty == -1) {
               firstEmpty = i;
            }
         } else if (isSand[i] && counts[i] + incoming <= maxStack) {
            return i;
         }
      }

      return firstEmpty;
   }
}

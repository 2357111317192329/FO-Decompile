package com.fo.addon.utils;

public final class SwapBackTracker {
   public static final int NO_SLOT = -1;
   private int previousSlot = -1;
   private boolean swapped;

   public void recordBeforeSwap(int currentSlot) {
      if (!this.swapped) {
         this.previousSlot = currentSlot;
         this.swapped = true;
      }
   }

   public boolean hasPendingRestore() {
      return this.swapped;
   }

   public int previousSlot() {
      return this.previousSlot;
   }

   public int completeSession(boolean swapBackEnabled) {
      if (!this.swapped) {
         return -1;
      }

      int target = swapBackEnabled && this.previousSlot != -1 ? this.previousSlot : -1;
      this.reset();
      return target;
   }

   public void reset() {
      this.previousSlot = -1;
      this.swapped = false;
   }
}

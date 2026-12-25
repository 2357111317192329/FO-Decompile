package com.fo.addon.utils;

public final class StashPearlLogic {
   private StashPearlLogic() {
   }

   public static boolean needsRestock(int current, int threshold) {
      return current < threshold;
   }

   public static int missingToTarget(int current, int threshold, int target) {
      return !needsRestock(current, threshold) ? 0 : Math.max(0, target - current);
   }

   public static int takeNow(int missing, int chestStackCount) {
      return missing > 0 && chestStackCount > 0 ? Math.min(missing, chestStackCount) : 0;
   }

   public static boolean isShulkerBoxId(String itemId) {
      return itemId != null && itemId.contains("shulker_box");
   }

   public static String formatPos(int x, int y, int z) {
      return x + " " + y + " " + z;
   }

   public static boolean nearPearlPoint(double dx, double dy, double dz, double maxHorizontal, double maxDy) {
      return Math.hypot(dx, dz) <= maxHorizontal && Math.abs(dy) <= maxDy;
   }

   public static int[] parsePos(String text) {
      if (text == null) {
         return null;
      }

      String[] parts = text.trim().split("\\s+");
      if (parts.length != 3) {
         return null;
      }

      try {
         return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
      } catch (NumberFormatException e) {
         return null;
      }
   }
}

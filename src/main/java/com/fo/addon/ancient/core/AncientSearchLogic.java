package com.fo.addon.ancient.core;

public final class AncientSearchLogic {
   private AncientSearchLogic() {
   }

   public static long parseSeedInput(String input) {
      try {
         return Long.parseLong(input);
      } catch (NumberFormatException e) {
         return input.hashCode();
      }
   }

   public static int regionRadius(int chunkRadius) {
      return chunkRadius / 24 + 1;
   }

   public static int blockToChunk(int blockCoord) {
      return blockCoord >> 4;
   }

   public static double chunkDistance(int chunkAX, int chunkAZ, int chunkBX, int chunkBZ) {
      return Math.hypot(chunkAX - chunkBX, chunkAZ - chunkBZ);
   }
}

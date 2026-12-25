package com.fo.addon.ancient.core;

public class CubiomesJNI {
   private static final com.custom.addon.util.CubiomesJNI impl = new com.custom.addon.util.CubiomesJNI();

   public static boolean isLibraryLoaded() {
      return com.custom.addon.util.CubiomesJNI.isLibraryLoaded();
   }

   public long initGenerator(int versionId, long seed) {
      return impl.initGenerator(versionId, seed);
   }

   public int[] findCityChunks(long generator, int regionX, int regionZ) {
      return impl.findCityChunks(generator, regionX, regionZ);
   }

   public boolean isViableAncientCity(long generator, int blockX, int blockZ) {
      return impl.isViableAncientCity(generator, blockX, blockZ);
   }

   public void freeGenerator(long generator) {
      impl.freeGenerator(generator);
   }
}

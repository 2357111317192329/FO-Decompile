package com.fo.addon.utils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class AncientCityLocatorLogic {
   public static final long ANCIENT_CITY_SALT = 20083232L;
   public static final int REGION_SIZE = 24;
   public static final int CHUNK_RANGE = 16;

   private AncientCityLocatorLogic() {
   }

   public static int[] locateInRegion(long worldSeed, int regX, int regZ) {
      AncientCityLocatorLogic.Lcg rng = new AncientCityLocatorLogic.Lcg(0L);
      long val = regX * 341873128712L + regZ * 132897987541L + worldSeed + 20083232L;
      rng.setSeed(val);
      int cx = rng.nextInt(16);
      int cz = rng.nextInt(16);
      return new int[]{(regX * 24 + cx) * 16, (regZ * 24 + cz) * 16};
   }

   public static int[] variant(long worldSeed, int blockX, int blockZ) {
      AncientCityLocatorLogic.Lcg rng = new AncientCityLocatorLogic.Lcg(0L);
      rng.setLargeFeatureSeed(worldSeed, blockX >> 4, blockZ >> 4);
      return new int[]{rng.nextInt(4), 1 + rng.nextInt(3)};
   }

   public static List<AncientCityLocatorLogic.City> findNearby(long worldSeed, int centerX, int centerZ, int radiusChunks) {
      int regionBlocks = 384;
      int centerRegX = Math.floorDiv(centerX, regionBlocks);
      int centerRegZ = Math.floorDiv(centerZ, regionBlocks);
      int regionRange = Math.max(1, radiusChunks / 24 + 1);
      long radiusBlocks = radiusChunks * 16L;
      long radiusSq = radiusBlocks * radiusBlocks;
      List<AncientCityLocatorLogic.City> out = new ArrayList<>();

      for (int drx = -regionRange; drx <= regionRange; drx++) {
         for (int drz = -regionRange; drz <= regionRange; drz++) {
            int[] pos = locateInRegion(worldSeed, centerRegX + drx, centerRegZ + drz);
            int bx = pos[0];
            int bz = pos[1];
            long dx = bx - centerX;
            long dz = bz - centerZ;
            long dSq = dx * dx + dz * dz;
            if (dSq <= radiusSq) {
               int[] v = variant(worldSeed, bx, bz);
               out.add(new AncientCityLocatorLogic.City(bx, bz, v[0], v[1], bx >> 4, bz >> 4));
            }
         }
      }

      out.sort(Comparator.comparingLong(c -> c.distanceSq(centerX, centerZ)));
      return out;
   }

   public record City(int blockX, int blockZ, int rotation, int startPiece, int chunkX, int chunkZ) {
      public long distanceSq(int px, int pz) {
         long dx = this.blockX - px;
         long dz = this.blockZ - pz;
         return dx * dx + dz * dz;
      }
   }

   public static final class Lcg {
      private static final long MULT = 25214903917L;
      private static final long ADD = 11L;
      private static final long MASK = 281474976710655L;
      private long state;

      public Lcg(long seed) {
         this.setSeed(seed);
      }

      public void setSeed(long seed) {
         this.state = (seed ^ 25214903917L) & 281474976710655L;
      }

      public int next(int bits) {
         this.state = this.state * 25214903917L + 11L & 281474976710655L;
         return (int)(this.state >>> 48 - bits);
      }

      public int nextInt(int bound) {
         if (bound <= 0) {
            throw new IllegalArgumentException("bound 必须为正");
         }

         int r = this.next(31);
         int m = bound - 1;
         if ((bound & m) == 0) {
            return (int)((long)bound * r >> 31);
         }

         int u = r;

         while (true) {
            int val = u % bound;
            if (u - val + m < Integer.MAX_VALUE) {
               return val;
            }

            u = this.next(31);
         }
      }

      public long nextLong() {
         return ((long)this.next(32) << 32) + this.next(32);
      }

      public void setLargeFeatureSeed(long worldSeed, int chunkX, int chunkZ) {
         this.setSeed(worldSeed);
         long xs = this.nextLong();
         long zs = this.nextLong();
         this.setSeed(xs * chunkX ^ zs * chunkZ ^ worldSeed);
      }
   }
}

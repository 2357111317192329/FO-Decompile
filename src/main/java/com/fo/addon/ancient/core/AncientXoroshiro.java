package com.fo.addon.ancient.core;

public final class AncientXoroshiro {
   private AncientXoroshiro() {
   }

   public static long mixStafford13(long z) {
      z = (z ^ z >>> 30) * -4658895280553007687L;
      z = (z ^ z >>> 27) * -7723592293110705685L;
      return z ^ z >>> 31;
   }

   public static long[] upgradeSeedTo128bit(long legacySeed) {
      long low = legacySeed ^ 7640891576956012809L;
      long high = low + -7046029254386353131L;
      return new long[]{mixStafford13(low), mixStafford13(high)};
   }

   public static final class Rng {
      private long seedLo;
      private long seedHi;

      public Rng(long lo, long hi) {
         this.seedLo = lo;
         this.seedHi = hi;
         if (lo == 0L && hi == 0L) {
            this.seedLo = -7046029254386353131L;
            this.seedHi = 7640891576956012809L;
         }
      }

      public long nextLong() {
         long s0 = this.seedLo;
         long s1 = this.seedHi;
         long result = Long.rotateLeft(s0 + s1, 17) + s0;
         s1 ^= s0;
         this.seedLo = Long.rotateLeft(s0, 49) ^ s1 ^ s1 << 21;
         this.seedHi = Long.rotateLeft(s1, 28);
         return result;
      }
   }

   public static final class Source {
      private AncientXoroshiro.Rng rng;

      public Source(long seed) {
         long[] lh = AncientXoroshiro.upgradeSeedTo128bit(seed);
         this.rng = new AncientXoroshiro.Rng(lh[0], lh[1]);
      }

      public Source(long lo, long hi) {
         this.rng = new AncientXoroshiro.Rng(lo, hi);
      }

      public void setSeed(long seed) {
         long[] lh = AncientXoroshiro.upgradeSeedTo128bit(seed);
         this.rng = new AncientXoroshiro.Rng(lh[0], lh[1]);
      }

      public long nextLong() {
         return this.rng.nextLong();
      }
   }

   public static final class WorldgenRandom {
      private AncientXoroshiro.Source random = new AncientXoroshiro.Source(0L);

      public void setSeed(long seed) {
         this.random.setSeed(seed);
      }

      private int nextBits(int bits) {
         long raw = this.random.nextLong();
         long val = raw >>> 64 - bits;
         return (int)val;
      }

      public long nextLong() {
         int high = this.nextBits(32);
         int low = this.nextBits(32);
         return ((long)high << 32) + low;
      }

      public long setDecorationSeed(long seed, int chunkX, int chunkZ) {
         this.setSeed(seed);
         long xScale = this.nextLong() | 1L;
         long zScale = this.nextLong() | 1L;
         long result = chunkX * xScale + chunkZ * zScale ^ seed;
         this.setSeed(result);
         return result;
      }

      public void setFeatureSeed(long decorationSeed, int index, int step) {
         long result = decorationSeed + index + 10000L * step;
         this.setSeed(result);
      }
   }
}

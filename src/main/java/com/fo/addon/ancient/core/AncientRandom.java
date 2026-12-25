package com.fo.addon.ancient.core;

public final class AncientRandom {
   private static final long MULT = 25214903917L;
   private static final long ADD = 11L;
   private static final long MASK = 281474976710655L;
   private long state;

   public AncientRandom(long seed) {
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

   public float nextFloat() {
      return this.next(24) / 1.6777216E7F;
   }

   public boolean nextBoolean() {
      return this.next(1) != 0;
   }

   public void setLargeFeatureSeed(long worldSeed, int chunkX, int chunkZ) {
      this.setSeed(worldSeed);
      long xs = this.nextLong();
      long zs = this.nextLong();
      this.setSeed(xs * chunkX ^ zs * chunkZ ^ worldSeed);
   }
}

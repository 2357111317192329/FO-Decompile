package com.fo.addon.utils;

public final class StashStats {
   private static final StashStats INSTANCE = new StashStats();
   private int trips;
   private int shulkers;

   private StashStats() {
   }

   public static StashStats get() {
      return INSTANCE;
   }

   public void addTrip() {
      this.trips++;
   }

   public void addShulkers(int count) {
      if (count > 0) {
         this.shulkers += count;
      }
   }

   public int trips() {
      return this.trips;
   }

   public int shulkers() {
      return this.shulkers;
   }

   public void reset() {
      this.trips = 0;
      this.shulkers = 0;
   }

   public String displayText() {
      return this.trips + " 趟 · " + this.shulkers + " 个潜影盒";
   }
}

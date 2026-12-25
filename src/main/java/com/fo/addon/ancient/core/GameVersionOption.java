package com.fo.addon.ancient.core;

public enum GameVersionOption {
   UP_TO_1_20_6("≤ 1.20.6", "fo/ancient/v1206/"),
   V1_21_TO_1_21_5("1.21 ~ 1.21.5", "fo/ancient/v1215/"),
   BELOW_26_1("1.21.6 ~ 1.21.11", "fo/ancient/"),
   FROM_26_1("≥ 26.1", "fo/ancient/v26/");

   private final String label;
   private final String lootTablePrefix;

   GameVersionOption(String label, String lootTablePrefix) {
      this.label = label;
      this.lootTablePrefix = lootTablePrefix;
   }

   public String lootTablePrefix() {
      return this.lootTablePrefix;
   }

   @Override
   public String toString() {
      return this.label;
   }
}

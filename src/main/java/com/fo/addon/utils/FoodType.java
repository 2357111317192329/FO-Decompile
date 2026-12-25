package com.fo.addon.utils;

public enum FoodType {
   BREAD("minecraft:bread", "面包"),
   GOLDEN_APPLE("minecraft:golden_apple", "金苹果"),
   COOKED_BEEF("minecraft:cooked_beef", "牛排"),
   GOLDEN_CARROT("minecraft:golden_carrot", "金胡萝卜");

   public final String itemId;
   public final String label;

   FoodType(String itemId, String label) {
      this.itemId = itemId;
      this.label = label;
   }

   @Override
   public String toString() {
      return this.label;
   }
}

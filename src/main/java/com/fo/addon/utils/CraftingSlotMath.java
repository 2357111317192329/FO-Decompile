package com.fo.addon.utils;

public final class CraftingSlotMath {
   private CraftingSlotMath() {
   }

   public static int inventoryIndexToCraftingScreenSlot(int inventoryIndex) {
      return inventoryIndex < 9 ? inventoryIndex + 37 : inventoryIndex + 1;
   }
}

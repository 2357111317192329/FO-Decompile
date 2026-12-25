package com.fo.addon.utils;

public final class StartupCheckLogic {
   private StartupCheckLogic() {
   }

   public static String missingItem(boolean hasFortunePickaxe, boolean hasEmptyShulker, boolean hasEnderChest, boolean diamondMode, boolean hasCraftingTable) {
      if (!hasFortunePickaxe) {
         return "时运镐";
      } else if (!hasEmptyShulker && !hasEnderChest) {
         return "空潜影盒或末影箱";
      } else if (!hasEnderChest) {
         return "末影箱";
      } else {
         return diamondMode && !hasCraftingTable ? "工作台" : null;
      }
   }
}

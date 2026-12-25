package com.fo.addon.pathing;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

public interface IPathManager {
   boolean isPathing();

   void stop();

   void moveTo(BlockPos var1, boolean var2);

   default void moveToNear(BlockPos pos, int range) {
      this.moveTo(pos, false);
   }

   default void setAllowBreak(boolean allow) {
   }

   default void moveToPrecise(BlockPos pos) {
      this.moveTo(pos, false);
   }

   void mine(Block... var1);

   void pickupItems(Predicate<ItemStack> var1);

   void protectShulkerBoxes(boolean var1);

   boolean isMining();

   void applyMiningAvoidance(boolean var1, boolean var2);

   void resetMiningAvoidance();

   void setAutoTool(boolean var1);

   void setMineScanDroppedItems(boolean var1);

   void setMiningYRange(int var1, int var2);
}

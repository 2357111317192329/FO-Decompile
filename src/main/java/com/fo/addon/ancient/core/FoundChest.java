package com.fo.addon.ancient.core;

import net.minecraft.core.BlockPos;

public final class FoundChest {
   public final BlockPos pos;
   public final double distance;
   public final String label;

   public FoundChest(BlockPos pos, double distance, String label) {
      this.pos = pos;
      this.distance = distance;
      this.label = label;
   }
}

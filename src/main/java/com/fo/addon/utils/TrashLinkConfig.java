package com.fo.addon.utils;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;

public record TrashLinkConfig(
   TrashLogic.Mode mode,
   List<Item> whitelist,
   List<Item> blacklist,
   Object2IntMap<String> enchantBookLevels,
   int delay,
   boolean dropAll,
   boolean excludeHotbar,
   boolean toggleOffOnClear
) {
   public TrashLinkConfig {
      mode = mode == null ? TrashLogic.Mode.WHITELIST : mode;
      whitelist = whitelist == null ? new ArrayList<>() : new ArrayList<>(whitelist);
      blacklist = blacklist == null ? new ArrayList<>() : new ArrayList<>(blacklist);
      enchantBookLevels = enchantBookLevels == null ? new Object2IntOpenHashMap<>() : new Object2IntOpenHashMap<>(enchantBookLevels);
      if (delay < 0) {
         delay = 0;
      }
   }
}

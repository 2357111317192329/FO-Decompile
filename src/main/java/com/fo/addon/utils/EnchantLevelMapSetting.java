package com.fo.addon.utils;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import java.util.function.Consumer;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.Setting.SettingBuilder;
import net.minecraft.nbt.CompoundTag;

public class EnchantLevelMapSetting extends Setting<Object2IntMap<String>> {
   public EnchantLevelMapSetting(
      String name,
      String description,
      Object2IntMap<String> defaultValue,
      Consumer<Object2IntMap<String>> onChanged,
      Consumer<Setting<Object2IntMap<String>>> onModuleActivated,
      IVisible visible
   ) {
      super(name, description, defaultValue, onChanged, onModuleActivated, visible);
   }

   @Override
   public void resetImpl() {
      this.value = new Object2IntOpenHashMap(this.defaultValue);
   }

   protected Object2IntMap<String> parseImpl(String str) {
      Object2IntMap<String> out = new Object2IntOpenHashMap();
      if (str == null) {
         return out;
      }

      for (String part : str.split(",")) {
         String[] split = part.trim().split("\\s+");
         if (split.length == 2) {
            EnchantList.Entry entry = EnchantList.findById(split[0]);
            if (entry != null) {
               int level;
               try {
                  level = Integer.parseInt(split[1]);
               } catch (NumberFormatException e) {
                  continue;
               }

               if (level > 0) {
                  out.put(entry.id(), Math.min(level, entry.maxLevel()));
               }
            }
         }
      }

      return out;
   }

   protected boolean isValueValid(Object2IntMap<String> value) {
      return true;
   }

   @Override
   public CompoundTag save(CompoundTag tag) {
      CompoundTag valueTag = new CompoundTag();
      ObjectIterator var3 = this.get().object2IntEntrySet().iterator();

      while (var3.hasNext()) {
         Entry<String> e = (Entry<String>)var3.next();
         if (e.getIntValue() > 0) {
            valueTag.putInt((String)e.getKey(), e.getIntValue());
         }
      }

      tag.put("value", valueTag);
      return tag;
   }

   public Object2IntMap<String> load(CompoundTag tag) {
      this.get().clear();
      CompoundTag valueTag = tag.getCompoundOrEmpty("value");

      for (String key : valueTag.keySet()) {
         if (EnchantList.findById(key) != null) {
            int level = valueTag.getIntOr(key, 0);
            if (level > 0) {
               this.get().put(key, level);
            }
         }
      }

      return this.get();
   }

   public int enabledCount() {
      int n = 0;
      ObjectIterator var2 = this.get().object2IntEntrySet().iterator();

      while (var2.hasNext()) {
         Entry<String> e = (Entry<String>)var2.next();
         if (e.getIntValue() > 0) {
            n++;
         }
      }

      return n;
   }

   public static class Builder extends SettingBuilder<EnchantLevelMapSetting.Builder, Object2IntMap<String>, EnchantLevelMapSetting> {
      public Builder() {
         super(new Object2IntOpenHashMap(0));
      }

      public EnchantLevelMapSetting build() {
         return new EnchantLevelMapSetting(this.name, this.description, this.defaultValue, this.onChanged, this.onModuleActivated, this.visible);
      }
   }
}

package com.fo.addon.utils;

import java.util.function.Consumer;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.Setting.SettingBuilder;
import net.minecraft.nbt.CompoundTag;

public class StashStatsSetting extends Setting<Boolean> {
   public StashStatsSetting(
      String name, String description, Boolean defaultValue, Consumer<Boolean> onChanged, Consumer<Setting<Boolean>> onModuleActivated, IVisible visible
   ) {
      super(name, description, defaultValue, onChanged, onModuleActivated, visible);
   }

   @Override
   public void resetImpl() {
      this.value = this.defaultValue;
   }

   protected Boolean parseImpl(String str) {
      return this.defaultValue;
   }

   protected boolean isValueValid(Boolean value) {
      return true;
   }

   @Override
   public CompoundTag save(CompoundTag tag) {
      return tag;
   }

   public Boolean load(CompoundTag tag) {
      return this.get();
   }

   public static class Builder extends SettingBuilder<StashStatsSetting.Builder, Boolean, StashStatsSetting> {
      public Builder() {
         super(false);
      }

      public StashStatsSetting build() {
         return new StashStatsSetting(this.name, this.description, this.defaultValue, this.onChanged, this.onModuleActivated, this.visible);
      }
   }
}

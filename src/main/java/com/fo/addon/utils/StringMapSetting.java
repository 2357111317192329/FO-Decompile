package com.fo.addon.utils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WMinus;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPlus;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.Setting.SettingBuilder;
import net.minecraft.nbt.CompoundTag;

public class StringMapSetting extends Setting<Map<String, String>> {
   public StringMapSetting(
      String name,
      String description,
      Map<String, String> defaultValue,
      Consumer<Map<String, String>> onChanged,
      Consumer<Setting<Map<String, String>>> onModuleActivated,
      IVisible visible
   ) {
      super(name, description, defaultValue, onChanged, onModuleActivated, visible);
   }

   protected Map<String, String> parseImpl(String str) {
      String[] values = str.split(",");
      Map<String, String> map = new LinkedHashMap<>(values.length / 2);

      try {
         String left = null;

         for (int i = 0; i < values.length; i++) {
            if (i % 2 == 0) {
               left = values[i].trim();
            } else if (left != null && !left.isEmpty()) {
               map.put(left, values[i].trim());
            }
         }
      } catch (Exception var6) {
      }

      return map;
   }

   protected boolean isValueValid(Map<String, String> value) {
      return true;
   }

   @Override
   protected void resetImpl() {
      this.value = new LinkedHashMap<>(this.defaultValue);
   }

   @Override
   public CompoundTag save(CompoundTag tag) {
      CompoundTag mapTag = new CompoundTag();

      for (Entry<String, String> e : this.get().entrySet()) {
         mapTag.putString(e.getKey(), e.getValue());
      }

      tag.put("map", mapTag);
      return tag;
   }

   public Map<String, String> load(CompoundTag tag) {
      this.get().clear();
      CompoundTag mapTag = tag.getCompoundOrEmpty("map");

      for (String key : mapTag.keySet()) {
         this.get().put(key, mapTag.getStringOr(key, ""));
      }

      return this.get();
   }

   public static void fillTable(GuiTheme theme, WTable table, StringMapSetting setting) {
      table.clear();
      Map<String, String> map = setting.get();

      for (String key : map.keySet()) {
         AtomicReference<String> keyRef = new AtomicReference<>(key);
         WTextBox keyBox = table.add(theme.textBox(keyRef.get())).minWidth(150.0).expandX().widget();
         keyBox.actionOnUnfocused = () -> {
            String text = keyBox.get().trim();
            if (!text.isEmpty() && !map.containsKey(text)) {
               String value = map.remove(keyRef.get());
               keyRef.set(text);
               map.put(text, value);
            } else {
               keyBox.set(keyRef.get());
            }
         };
         WTextBox valueBox = table.add(theme.textBox(map.get(keyRef.get()), (text, c) -> true)).minWidth(120.0).expandX().widget();
         valueBox.actionOnUnfocused = () -> map.replace(keyRef.get(), valueBox.get());
         WMinus delete = table.add(theme.minus()).widget();
         delete.action = () -> {
            map.remove(keyRef.get());
            fillTable(theme, table, setting);
         };
         table.row();
      }

      if (!map.isEmpty()) {
         table.add(theme.horizontalSeparator()).expandX();
         table.row();
      }

      WButton reset = table.add(theme.button("重置")).widget();
      reset.action = () -> {
         setting.reset();
         fillTable(theme, table, setting);
      };
      WPlus add = table.add(theme.plus()).widget();
      add.action = () -> {
         map.put("新珍珠点" + map.size(), "0 0 0");
         fillTable(theme, table, setting);
      };
      table.row();
   }

   public static class Builder extends SettingBuilder<StringMapSetting.Builder, Map<String, String>, StringMapSetting> {
      public Builder() {
         super(new LinkedHashMap<>(0));
      }

      public StringMapSetting.Builder defaultValue(Map<String, String> map) {
         this.defaultValue = map;
         return this;
      }

      public StringMapSetting build() {
         return new StringMapSetting(this.name, this.description, this.defaultValue, this.onChanged, this.onModuleActivated, this.visible);
      }
   }
}

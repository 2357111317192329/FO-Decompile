package com.fo.addon.gui;

import com.fo.addon.utils.EnchantList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WIntEdit;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.settings.Setting;
import org.apache.commons.lang3.StringUtils;

public class EnchantLevelMapSettingScreen extends WindowScreen {
   private final Setting<Object2IntMap<String>> setting;
   private WTable table;
   private String filterText = "";

   public EnchantLevelMapSettingScreen(GuiTheme theme, Setting<Object2IntMap<String>> setting) {
      super(theme, "附魔书列表");
      this.setting = setting;
   }

   @Override
   public void initWidgets() {
      WTextBox filter = this.add(this.theme.textBox("")).minWidth(400.0).expandX().widget();
      filter.setFocused(true);
      filter.action = () -> {
         this.filterText = filter.get().trim();
         this.table.clear();
         this.initTable();
      };
      this.table = this.add(this.theme.table()).expandX().widget();
      this.initTable();
   }

   private void initTable() {
      for (EnchantList.Entry entry : EnchantList.VANILLA) {
         if (StringUtils.containsIgnoreCase(entry.name(), this.filterText) || StringUtils.containsIgnoreCase(entry.id(), this.filterText)) {
            this.table.add(this.theme.label(entry.name())).expandCellX().widget().tooltip = entry.id();
            int current = this.setting.get().getInt(entry.id());
            WIntEdit level = this.theme.intEdit(current, 0, entry.maxLevel(), true);
            level.action = () -> {
               int v = level.get();
               if (v > 0) {
                  this.setting.get().put(entry.id(), v);
               } else {
                  this.setting.get().removeInt(entry.id());
               }

               this.setting.onChanged();
            };
            this.table.add(level).minWidth(60.0);
            this.table.row();
         }
      }
   }
}

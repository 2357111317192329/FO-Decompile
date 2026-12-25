package com.fo.addon;

import com.fo.addon.ancient.core.AncientStealStats;
import com.fo.addon.ancient.core.StealStatsFile;
import com.fo.addon.ancient.modules.FOAncientCitySearch;
import com.fo.addon.gui.EnchantLevelMapSettingScreen;
import com.fo.addon.modules.AutoLog;
import com.fo.addon.modules.AutoMineSand;
import com.fo.addon.modules.AutoMining;
import com.fo.addon.modules.AutoTrash;
import com.fo.addon.modules.AutoTree;
import com.fo.addon.modules.ElytraCollector;
import com.fo.addon.modules.FOKillAura;
import com.fo.addon.modules.StashMover;
import com.fo.addon.utils.EnchantLevelMapSetting;
import com.fo.addon.utils.FoSectionSetting;
import com.fo.addon.utils.StashStats;
import com.fo.addon.utils.StashStatsSetting;
import com.fo.addon.utils.StealStatsSetting;
import com.fo.addon.utils.StringMapSetting;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.gui.utils.CharFilter;
import meteordevelopment.meteorclient.gui.utils.SettingsWidgetFactory;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

public class AddonTemplate extends MeteorAddon {
   public static final Logger LOG = LogUtils.getLogger();
   public static final Category CATEGORY = new Category("FO");

   @Override
   public void onInitialize() {
      LOG.info("Initializing FO Addon");
      SettingsWidgetFactory.registerCustomFactory(EnchantLevelMapSetting.class, theme -> (table, setting) -> {
         Setting<Object2IntMap<String>> cast = (Setting<Object2IntMap<String>>)setting;
         WButton button = table.add(theme.button("选择")).expandCellX().widget();
         button.action = () -> Minecraft.getInstance().setScreen(new EnchantLevelMapSettingScreen(theme, cast));
      });
      SettingsWidgetFactory.registerCustomFactory(StealStatsSetting.class, theme -> (table, setting) -> {
         AncientStealStats stats = AncientStealStats.get();
         CharFilter readOnly = (text, c) -> false;
         String tooltip = table.getRow(table.rowI()).get(0).widget().tooltip;
         table.removeRow(table.rowI());
         table.row();
         WTable grid = table.add(theme.table()).expandCellX().marginTop(6.0).widget();
         WLabel header = grid.add(theme.label(stats.displayHeader())).expandCellX().widget();
         header.tooltip = tooltip;
         grid.row();

         for (AncientStealStats.StatRow row : stats.displayRows()) {
            grid.add(theme.label(row.name()));
            grid.add(theme.textBox(row.value(), readOnly)).expandCellX().widget();
            grid.row();
         }
      });
      SettingsWidgetFactory.registerCustomFactory(
         StringMapSetting.class, theme -> (table, setting) -> StringMapSetting.fillTable(theme, table, (StringMapSetting)setting)
      );
      SettingsWidgetFactory.registerCustomFactory(
         FoSectionSetting.class, theme -> (table, setting) -> table.add(theme.horizontalSeparator()).expandX().centerY()
      );
      SettingsWidgetFactory.registerCustomFactory(StashStatsSetting.class, theme -> (table, setting) -> {
         StashStats stats = StashStats.get();
         String tooltip = table.getRow(table.rowI()).get(0).widget().tooltip;
         table.removeRow(table.rowI());
         table.row();
         CharFilter readOnly = (text, c) -> false;
         WLabel header = table.add(theme.label("本次搬运")).widget();
         header.tooltip = tooltip;
         WButton reset = table.add(theme.button("重置")).widget();
         table.row();
         table.add(theme.label("趟数"));
         WTextBox tripsBox = table.add(theme.textBox(String.valueOf(stats.trips()), readOnly)).widget();
         table.row();
         table.add(theme.label("潜影盒"));
         WTextBox shulkerBox = table.add(theme.textBox(String.valueOf(stats.shulkers()), readOnly)).widget();
         reset.action = () -> {
            stats.reset();
            tripsBox.set("0");
            shulkerBox.set("0");
         };
      });
      AncientStealStats.get().replaceWith(StealStatsFile.load());
      Modules.get().add(new ElytraCollector());
      Modules.get().add(new AutoTree());
      Modules.get().add(new AutoTrash());
      Modules.get().add(new AutoLog());
      Modules.get().add(new AutoMineSand());
      Modules.get().add(new AutoMining());
      Modules.get().add(new FOKillAura());
      Modules.get().add(new FOAncientCitySearch());
      Modules.get().add(new StashMover());
   }

   @Override
   public void onRegisterCategories() {
      Modules.registerCategory(CATEGORY);
   }

   @Override
   public String getPackage() {
      return "com.fo.addon";
   }

   @Override
   public GithubRepo getRepo() {
      return new GithubRepo("jialebot6666", "FO");
   }
}

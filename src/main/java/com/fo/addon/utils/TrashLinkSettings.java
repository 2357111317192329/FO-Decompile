package com.fo.addon.utils;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.ItemListSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import net.minecraft.world.item.Item;

public final class TrashLinkSettings {
   private final Setting<TrashLogic.Mode> mode;
   private final Setting<List<Item>> whitelist;
   private final Setting<List<Item>> blacklist;
   private final Setting<Object2IntMap<String>> enchantBookLevels;
   private final Setting<Integer> delay;
   private final Setting<Boolean> dropAll;
   private final Setting<Boolean> excludeHotbar;
   private final Setting<Boolean> toggleOffOnClear;

   public TrashLinkSettings(SettingGroup group, List<Item> defaultWhitelist, IVisible visible) {
      this.mode = group.add(
         new EnumSetting.Builder<TrashLogic.Mode>()
            .name("自动扔垃圾模式")
            .description("联动 AutoTrash 时使用的名单模式：\n黑名单=只丢黑名单中的物品；\n白名单=只保留白名单中的物品，其余全丢.")
            .defaultValue(TrashLogic.Mode.WHITELIST)
            .visible(visible)
            .build()
      );
      this.whitelist = group.add(
         new ItemListSetting.Builder()
            .name("自动扔垃圾白名单")
            .description("白名单模式使用的保留物品列表；\n列表为空时不会自动重置为默认值.")
            .defaultValue(new ArrayList<>(defaultWhitelist))
            .visible(visible)
            .build()
      );
      this.blacklist = group.add(
         new ItemListSetting.Builder()
            .name("自动扔垃圾黑名单")
            .description("黑名单模式使用的丢弃物品列表；\n列表为空时不会自动重置为默认值.")
            .defaultValue(new ArrayList<>())
            .visible(visible)
            .build()
      );
      this.enchantBookLevels = group.add(
         new EnchantLevelMapSetting.Builder()
            .name("自动扔垃圾附魔书列表")
            .description(
               "点开为全部原版附魔的列表：给附魔填 1~最高等级表示\n「恰好该等级命中」，如「迅捷潜行 3」只命中 3 级、\n1~2 级不命中；填 1 同理只命中 1 级（0=不启用）。\n命中的附魔书视同在名单里（白名单=保留，\n黑名单=丢弃）；全部为 0 时附魔书完全跟随物品名单。\n整本全留/全丢：把「附魔书」物品加入/排除出物品列表即可。"
            )
            .visible(visible)
            .build()
      );
      this.delay = group.add(
         new IntSetting.Builder()
            .name("自动扔垃圾丢弃间隔")
            .description("扫描间隔（tick）：每隔 N tick 扫一遍背包，\n把所有命中的堆一次性全扔（misaka 式批量）。\n0 = 每 tick 扫.")
            .defaultValue(20)
            .min(0)
            .sliderMin(0)
            .sliderMax(60)
            .visible(visible)
            .build()
      );
      this.dropAll = group.add(
         new BoolSetting.Builder()
            .name("自动扔垃圾丢弃整组")
            .description("丢弃整组物品；关闭时每次只丢一个.")
            .defaultValue(true)
            .visible(visible)
            .build()
      );
      this.excludeHotbar = group.add(
         new BoolSetting.Builder()
            .name("自动扔垃圾排除快捷栏")
            .description("不处理快捷栏中的物品（推荐开启，保护常用物品）.")
            .defaultValue(false)
            .visible(visible)
            .build()
      );
      this.toggleOffOnClear = group.add(
         new BoolSetting.Builder()
            .name("自动扔垃圾清空后自动关闭")
            .description("背包中无可丢弃物品后自动关闭模块.")
            .defaultValue(false)
            .visible(visible)
            .build()
      );
   }

   public TrashLinkConfig toConfig() {
      return new TrashLinkConfig(
         this.mode.get(),
         new ArrayList<>(this.whitelist.get()),
         new ArrayList<>(this.blacklist.get()),
         new Object2IntOpenHashMap<>(this.enchantBookLevels.get()),
         this.delay.get(),
         this.dropAll.get(),
         this.excludeHotbar.get(),
         this.toggleOffOnClear.get()
      );
   }
}

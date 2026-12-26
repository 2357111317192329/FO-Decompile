package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.EnchantLevelMapSetting;
import com.fo.addon.utils.TrashDefaults;
import com.fo.addon.utils.TrashLogic;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.meteorclient.utils.render.MeteorToast;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.Holder;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

public class AutoTrash extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final Setting<TrashLogic.Mode> mode = this.sgGeneral
      .add(
         ((Builder)((Builder)((Builder)new Builder().name("名单模式")).description("名单模式：黑名单=只丢列表中的物品；白名单=只保留列表中的物品，其余全丢."))
               .defaultValue(TrashLogic.Mode.WHITELIST))
            .build()
      );
   private final Setting<List<Item>> items = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.ItemListSetting.Builder().name("物品列表").description("物品列表.").defaultValue(TrashDefaults.toItems()).build()
      );
   private final Setting<Object2IntMap<String>> enchantBookLevels = this.sgGeneral
      .add(
         new EnchantLevelMapSetting.Builder()
            .name("附魔书列表")
            .description(
               "点开为全部原版附魔的列表：给附魔填 1~最高等级表示「恰好该等级命中」，如「迅捷潜行 3」只命中 3 级、1~2 级不命中；填 1 同理只命中 1 级（0=不启用）。命中的附魔书视同在名单里（白名单=保留，黑名单=丢弃）；全部为 0 时附魔书完全跟随物品名单。整本全留/全丢：把「附魔书」物品加入/排除出物品列表即可。"
            )
            .build()
      );
   private final Setting<Integer> delay = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("丢弃间隔")
            .description("扫描间隔（tick）：每隔 N tick 扫一遍背包，把所有命中的堆一次性全扔（misaka 式批量）。0 = 每 tick 扫.")
            .defaultValue(20)
            .min(0)
            .sliderMin(0)
            .sliderMax(60)
            .build()
      );
   private final Setting<Boolean> dropAll = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("丢弃整组").description("丢弃整组物品；关闭时每次只丢一个.").defaultValue(true).build());
   private final Setting<Boolean> excludeHotbar = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("排除快捷栏").description("不处理快捷栏中的物品（推荐开启，保护常用物品）.").defaultValue(false).build());
   private final Setting<Boolean> toggleOffOnClear = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("清空后自动关闭").description("背包中无可丢弃物品后自动关闭模块.").defaultValue(false).build());
   private int tickTimer = 0;
   private boolean warnedEmptyList;
   private boolean linkedByMineSand = false;
   private boolean linkedByMining = false;

   public AutoTrash() {
      super(AddonTemplate.CATEGORY, "FO 自动扔垃圾", "自动扔垃圾：黑/白名单模式自动丢弃指定物品。");
   }

   public void enableForElytraLink() {
      this.mode.set(TrashLogic.Mode.WHITELIST);
      boolean filledDefault = TrashDefaults.shouldFillDefault(this.items.get());
      if (filledDefault) {
         this.items.set(TrashDefaults.toItems());
      }

      if (!this.isActive()) {
         this.toggle();
      }

      try {
         String text = filledDefault ? "物品列表为空，已重置为基础白名单 " + TrashDefaults.DEFAULT_WHITELIST_IDS.size() + " 项" : "沿用你的白名单列表（" + this.items.get().size() + " 项）";
         MeteorToast toast = new meteordevelopment.meteorclient.utils.render.MeteorToast.Builder("已联动开启 FO 自动扔垃圾").icon(Items.SHULKER_BOX).text(text).build();
         this.mc.getToastManager().addToast(toast);
      } catch (Exception var4) {
      }
   }

   public void disableForElytraLink() {
      if (this.isActive()) {
         this.toggle();
      }
   }

   public void enableForMineSandLink() {
      this.mode.set(TrashLogic.Mode.WHITELIST);
      List<Item> list = new ArrayList<>(this.items.get());
      if (!list.contains(Items.SAND)) {
         list.add(Items.SAND);
         this.items.set(list);
      }

      this.linkedByMineSand = true;
      if (!this.isActive()) {
         this.toggle();
      }

      try {
         MeteorToast toast = new meteordevelopment.meteorclient.utils.render.MeteorToast.Builder("已联动开启 FO 自动扔垃圾（自动挖沙）")
            .icon(Items.SHULKER_BOX)
            .text("白名单模式，已确保沙在保留列表（" + list.size() + " 项）")
            .build();
         this.mc.getToastManager().addToast(toast);
      } catch (Exception var3) {
      }
   }

   public void disableForMineSandLink() {
      if (this.linkedByMineSand && this.isActive()) {
         this.toggle();
      }

      this.linkedByMineSand = false;
   }

   public void enableForMineLink() {
      this.mode.set(TrashLogic.Mode.WHITELIST);
      List<Item> list = new ArrayList<>(this.items.get());

      for (Item keep : List.of(Items.QUARTZ, Items.DIAMOND, Items.DIAMOND_BLOCK, Items.ANCIENT_DEBRIS)) {
         if (!list.contains(keep)) {
            list.add(keep);
         }
      }

      this.items.set(list);
      this.linkedByMining = true;
      if (!this.isActive()) {
         this.toggle();
      }

      try {
         MeteorToast toast = new meteordevelopment.meteorclient.utils.render.MeteorToast.Builder("已联动开启 FO 自动扔垃圾（自动挖矿）")
            .icon(Items.SHULKER_BOX)
            .text("白名单模式，已确保石英/钻石/钻石块/残骸在保留列表（" + list.size() + " 项）")
            .build();
         this.mc.getToastManager().addToast(toast);
      } catch (Exception var4) {
      }
   }

   public void disableForMineLink() {
      if (this.linkedByMining && this.isActive()) {
         this.toggle();
      }

      this.linkedByMining = false;
   }

   public boolean isTrashItem(Item item) {
      List<Item> list = this.items.get();
      boolean listConfigured = !list.isEmpty();
      boolean inList = list.contains(item);
      return TrashLogic.shouldDrop(this.mode.get(), listConfigured, inList);
   }

   @Override
   public void onActivate() {
      this.tickTimer = 0;
      this.warnedEmptyList = false;
      this.info("已启动 (模式: " + this.mode.get() + ", 列表物品数: " + this.items.get().size() + ", 已启用附魔书规则: " + this.buildBookRules().size() + " 条).");
   }

   @EventHandler
   private void onTick(Pre event) {
      if (this.isActive()) {
         if (this.mc.player != null && this.mc.level != null) {
            if (this.mc.screen == null) {
               List<Item> list = this.items.get();
               boolean listConfigured = !list.isEmpty();
               List<TrashLogic.BookRule> rules = this.buildBookRules();
               boolean rulesConfigured = !rules.isEmpty();
               if (!listConfigured && !rulesConfigured) {
                  if (this.mode.get() == TrashLogic.Mode.WHITELIST && !this.warnedEmptyList) {
                     this.warnedEmptyList = true;
                     this.info("白名单模式但物品列表为空且未启用任何附魔书规则，未丢弃任何物品 (请配置物品列表或在附魔书过滤里调高附魔等级).");
                  }
               } else if (this.tickTimer > 0) {
                  this.tickTimer--;
               } else {
                  int droppedCount = 0;
                  int start = this.excludeHotbar.get() ? 9 : 0;
                  int end = this.mc.player.getInventory().getContainerSize();

                  for (int i = start; i < end; i++) {
                     if (i != this.mc.player.getInventory().getSelectedSlot()) {
                        ItemStack stack = this.mc.player.getInventory().getItem(i);
                        if (!stack.isEmpty()) {
                           boolean drop;
                           if (stack.is(Items.ENCHANTED_BOOK) && rulesConfigured) {
                              boolean inList = TrashLogic.bookMatches(rules, this.bookEnchantIds(stack)) || list.contains(Items.ENCHANTED_BOOK);
                              drop = TrashLogic.shouldDrop(this.mode.get(), true, inList);
                           } else {
                              if (!listConfigured) {
                                 continue;
                              }

                              drop = TrashLogic.shouldDrop(this.mode.get(), listConfigured, list.contains(stack.getItem()));
                           }

                           if (drop) {
                              this.dropItem(i);
                              droppedCount++;
                           }
                        }
                     }
                  }

                  if (droppedCount > 0) {
                     this.tickTimer = this.delay.get();
                  } else if (this.toggleOffOnClear.get()) {
                     this.info("背包中已无垃圾物品，自动关闭.");
                     this.toggle();
                  }
               }
            }
         }
      }
   }

   private List<TrashLogic.BookRule> buildBookRules() {
      return TrashLogic.rulesFromLevelMap((Map<String, Integer>)this.enchantBookLevels.get());
   }

   private Map<String, Integer> bookEnchantIds(ItemStack stack) {
      ItemEnchantments enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
      Map<String, Integer> out = new HashMap<>();

      for (Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
         entry.getKey().unwrapKey().ifPresent(key -> out.put(key.identifier().toString(), entry.getIntValue()));
      }

      return out;
   }

   private void dropItem(int slot) {
      if (this.mc.gameMode != null) {
         int screenSlot = SlotUtils.indexToId(slot);
         this.mc
            .gameMode
            .handleContainerInput(this.mc.player.containerMenu.containerId, screenSlot, this.dropAll.get() ? 1 : 0, ContainerInput.THROW, this.mc.player);
      }
   }
}

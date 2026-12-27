package com.fo.addon.ancient.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestExtractor;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.AncientEnchantData;
import com.fo.addon.ancient.core.AncientJigsawSimulator;
import com.fo.addon.ancient.core.AncientLootEvaluator;
import com.fo.addon.ancient.core.AncientLootTable;
import com.fo.addon.ancient.core.AncientOpenedChestPolicy;
import com.fo.addon.ancient.core.AncientResourceSource;
import com.fo.addon.ancient.core.AncientSearchLogic;
import com.fo.addon.ancient.core.AncientSeedStore;
import com.fo.addon.ancient.core.AncientStealStats;
import com.fo.addon.ancient.core.CubiomesJNI;
import com.fo.addon.ancient.core.FoundChest;
import com.fo.addon.ancient.core.GameVersionOption;
import com.fo.addon.ancient.core.LootTarget;
import com.fo.addon.ancient.core.StealStatsFile;
import com.fo.addon.ancient.core.XaeroWaypointBridge;
import com.fo.addon.utils.AncientCityLocatorLogic;
import com.fo.addon.utils.AncientStealLogic;
import com.fo.addon.utils.StealStatsSetting;
import it.unimi.dsi.fastutil.objects.Object2IntMap.Entry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.BlockHitResult;

public class FOAncientCitySearch extends Module {
   private static final String STORE_FILE_NAME = "fo-ancient-chests.json";
   private static final String WAYPOINT_COLOR_GOLD = "GOLD";
   private static final String WAYPOINT_COLOR_BLUE = "BLUE";
   private static final String WAYPOINT_COLOR_PURPLE = "PURPLE";
   private static final int TARGET_FRESH_TICKS = 10;
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgSeed = this.settings.createGroup("种子设置");
   private final SettingGroup sgHighlight = this.settings.createGroup("高亮");
   private final SettingGroup sgSteal = this.settings.createGroup("自动偷取");
   private final SettingGroup sgStats = this.settings.createGroup("累计统计");
   private final Setting<LootTarget> searchTypeSetting;
   private final Setting<GameVersionOption> gameVersionSetting;
   private final Setting<Integer> searchRadiusSetting;
   private final Setting<Boolean> showDistanceSetting;
   private final Setting<Boolean> autoSearchSetting;
   private final Setting<Boolean> debugModeSetting;
   private final Setting<String> seedSetting;
   private final Setting<Boolean> applySeedSetting;
   private final Setting<Boolean> startSearchSetting;
   private final Setting<Boolean> highlightSetting;
   private final Setting<Integer> highlightRadiusSetting;
   private final Setting<SettingColor> goldColorSetting;
   private final Setting<SettingColor> blueColorSetting;
   private final Setting<SettingColor> purpleColorSetting;
   private final Setting<Boolean> autoCleanSetting;
   private final Setting<Boolean> beamSetting;
   private final Setting<XaeroWaypointBridge.Preference> waypointChannelSetting;
   private final Setting<Boolean> autoStealSetting;
   private final Setting<Boolean> stealOnlyHitsSetting;
   private final Setting<Boolean> stealStatsSetting;
   private final Setting<List<Item>> stealItemsSetting;
   private final Setting<Integer> swiftSneakMinLevelSetting;
   private final Setting<Integer> stealDelaySetting;
   private final Setting<Integer> stealRandomDelaySetting;
   private final Setting<Integer> stealInitDelaySetting;
   private final Minecraft mc;
   private Long manualSeed;
   private boolean searching;
   private CompletableFuture<Void> searchTask;
   private final Deque<FOAncientCitySearch.PendingMark> pendingMarks = new ArrayDeque<>();
   private volatile Long activeSeed;
   private boolean storeReplacePending;
   private AncientChestStore chestStore = new AncientChestStore();
   private boolean storeLoaded;
   private final AncientSeedStore seedStore = new AncientSeedStore();
   private boolean seedStoreLoaded;
   private BlockPos lastTargetedBlock;
   private long lastTargetedAtTick;
   private boolean wasContainerOpen;
   private long tickCounter;
   private int cleanCooldown;
   private final Deque<Integer> stealQueue = new ArrayDeque<>();
   private int stealQueueSyncId = -1;
   private int stealDelayTimer;
   private final Map<String, Integer> stealSummary = new LinkedHashMap<>();
   private int pendingStealSlot = -1;
   private String pendingStealItemId;
   private String pendingStealBookEnchantId;
   private int pendingStealBookLevel;
   private int pendingStealCount;
   private static final int SEARCH_HIT_RADIUS = 3;
   private boolean warnedNoSearchRecord;
   private boolean stealStatsDirty;
   private final Map<Long, Integer> groundCache = new HashMap<>();
   private Object groundCacheWorld;
   private boolean lootSyncConfirmed;

   public FOAncientCitySearch() {
      super(AddonTemplate.CATEGORY, "FO 古城战利品搜索", "精确搜索古城中包含附魔金苹果和迅捷潜行3的箱子位置\n（半自动，结果输出到聊天与 Xaero 路径点；\n开启「自动偷取」后开箱即自动取走这两样）");
      this.mc = Minecraft.getInstance();
      this.searchTypeSetting = this.sgGeneral
         .add(((Builder)((Builder)((Builder)new Builder().name("搜索类型")).description("选择要搜索的物品类型")).defaultValue(LootTarget.BOTH)).build());
      this.gameVersionSetting = this.sgGeneral
         .add(
            ((Builder)((Builder)((Builder)new Builder().name("游戏版本"))
                     .description(
                        "你要预测的是哪个游戏版本的战利品。古城表在版本间有三处差异：\n≤1.20.6 用旧版附魔语法；1.21.6 \n起第 8 条由 saddle（不耗随机数）变成 \nleather（耗一次）；≥26.1 少一个 \nname_tag 条目。选错会让物品判定出错，\n但箱子位置仍然正确。单人档按自己的客户端版本选；\n连服务器按服务端原生版本选，不确定就逐个试。"
                     ))
                  .defaultValue(GameVersionOption.FROM_26_1))
               .build()
         );
      this.searchRadiusSetting = this.sgGeneral
         .add(
            new meteordevelopment.meteorclient.settings.IntSetting.Builder()
               .name("搜索半径")
               .description("以玩家为中心的搜索半径（区块）")
               .defaultValue(1000)
               .min(1000)
               .max(5000)
               .sliderMin(1000)
               .sliderMax(5000)
               .build()
         );
      this.showDistanceSetting = this.sgGeneral
         .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("显示距离").description("在结果中显示距离信息").defaultValue(true).build());
      this.autoSearchSetting = this.sgGeneral
         .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("自动搜索").description("启用模块时自动开始搜索").defaultValue(false).build());
      this.debugModeSetting = this.sgGeneral
         .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
               .name("调试模式")
               .description("开启后输出详细调试信息（DLL加载、城市定位、\n箱子判定明细、异常堆栈），便于排查问题")
               .defaultValue(false)
               .build()
         );
      this.seedSetting = this.sgSeed
         .add(
            new meteordevelopment.meteorclient.settings.StringSetting.Builder()
               .name("种子")
               .description("输入世界种子（改完记得点一次「应用种子」）")
               .defaultValue("-7346913998703726680")
               .build()
         );
      this.applySeedSetting = this.sgSeed
         .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
               .name("应用种子")
               .description("应用手动输入的种子，并记住它——以后打开模块自动生效，\n不用再点。想换种子：改上面的输入框后再点一次这里覆盖保存；\n想取消自动应用：把输入框清空后再点一次这里")
               .defaultValue(false)
               .onChanged(this::onApplySeedChanged)
               .build()
         );
      this.startSearchSetting = this.sgSeed
         .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("开始搜索").description("开始搜索古城中的物品").defaultValue(false).onChanged(v -> {
            if (v && !this.searching) {
               this.startSearch();
            }
         }).build());
      this.highlightSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
               .name("高亮箱子")
               .description("走近古城时把命中的箱子画上高亮框\n（附魔金=金色 / 迅捷潜行3=蓝色 / 两者=紫色）")
               .defaultValue(true)
               .build()
         );
      this.highlightRadiusSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.IntSetting.Builder()
               .name("高亮半径")
               .description("玩家多少格以内的命中箱子才画高亮框（方块）")
               .defaultValue(256)
               .min(8)
               .max(256)
               .sliderMin(8)
               .sliderMax(256)
               .build()
         );
      this.goldColorSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
               .name("附魔金苹果颜色")
               .description("只有附魔金苹果的箱子所用高亮颜色")
               .defaultValue(new SettingColor(255, 200, 0, 77))
               .build()
         );
      this.blueColorSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
               .name("迅捷潜行3颜色")
               .description("只有迅捷潜行3 附魔书的箱子所用高亮颜色")
               .defaultValue(new SettingColor(60, 130, 255, 77))
               .build()
         );
      this.purpleColorSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
               .name("两者都有颜色")
               .description("同时有附魔金苹果和迅捷潜行3 的箱子所用高亮颜色")
               .defaultValue(new SettingColor(170, 60, 255, 77))
               .build()
         );
      this.autoCleanSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
               .name("自动清理已开箱子")
               .description("箱子被打开或被挖掉后，\n自动删掉它的高亮框和 Xaero 路径点")
               .defaultValue(true)
               .build()
         );
      this.beamSetting = this.sgHighlight
         .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
               .name("目标柱子")
               .description("给命中箱子画一根通到地表的同色细柱（Baritone 风格、\n穿墙可见），方便从地表找到挖掘点；可见半径与「高亮半径」共用")
               .defaultValue(true)
               .build()
         );
      this.waypointChannelSetting = this.sgHighlight
         .add(
            ((Builder)((Builder)((Builder)new Builder().name("路径点写入方式"))
                     .description(
                        "玩家路径点集（默认）：等同于你自己按 B 加的路径点，\n可管理可传送，会进你的路径点列表\n（Xaero 24.7.1+）。官方第三方接口：\n路径点挂在独立来源下，不写进你自己的路径点文件\n（需 Xaero 26.x）。不想让这些点显示在小地图上，\n可在 Xaero 小地图设置里单独关闭\n小地图的路径点显示，世界地图不受影响"
                     ))
                  .defaultValue(XaeroWaypointBridge.Preference.WAYPOINT_SET))
               .build()
         );
      this.autoStealSetting = this.sgSteal
         .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("自动偷取").description("自动偷取箱子附魔金苹果和迅捷潜行三").defaultValue(true).build());
      this.stealOnlyHitsSetting = this.sgSteal
         .add(
            new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
               .name("只偷搜索命中的箱子")
               .description("开启后只从本模块搜索命中的古城箱子里取东西；\n自己基地、村庄等其它箱子一律不碰（防误偷）。\n关闭则恢复旧行为：任何箱子都偷。")
               .defaultValue(true)
               .visible(this.autoStealSetting::get)
               .build()
         );
      this.stealStatsSetting = this.sgStats
         .add(new StealStatsSetting.Builder().name("战果").description("本插件至今一共帮你拿到了多少（跨重启累计，不清零）。\n数据存在游戏目录 fo-steal-stats.json").build());
      this.stealItemsSetting = this.sgSteal
         .add(
            new meteordevelopment.meteorclient.settings.ItemListSetting.Builder()
               .name("偷取物品列表")
               .description("打开容器时自动取走的物品（按物品匹配，\n与彗星端一致）。默认只取附魔金苹果。")
               .defaultValue(Items.ENCHANTED_GOLDEN_APPLE)
               .build()
         );
      this.swiftSneakMinLevelSetting = this.sgSteal
         .add(
            new meteordevelopment.meteorclient.settings.IntSetting.Builder()
               .name("迅捷潜行最低等级")
               .description("附魔书的额外识别：迅捷潜行等级 ≥ 此值就取走\n（0=不识别附魔书，只按物品列表偷）。\n默认 3 = 只偷满级书。彗星端原版只能按物品匹配、\n认不出附魔书附的是哪条附魔，所以它拿不到迅捷潜行3 \n—— 这条是本模块比它多出来的。")
               .defaultValue(3)
               .min(0)
               .max(3)
               .sliderMin(0)
               .sliderMax(3)
               .build()
         );
      this.stealDelaySetting = this.sgSteal
         .add(
            new meteordevelopment.meteorclient.settings.IntSetting.Builder()
               .name("偷取间隔")
               .description("每取走一组之后等多少刻再取下一组\n（刻≈50 毫秒）。彗星端原版是 20 毫秒 + \n随机 50 毫秒，约合 1~2 刻。")
               .defaultValue(1)
               .min(0)
               .max(40)
               .sliderMin(0)
               .sliderMax(20)
               .build()
         );
      this.stealRandomDelaySetting = this.sgSteal
         .add(
            new meteordevelopment.meteorclient.settings.IntSetting.Builder()
               .name("随机附加延迟")
               .description("在「偷取间隔」之上再随机加 0~此值 刻，\n避免每次都固定节奏（对应彗星端的 random）")
               .defaultValue(1)
               .min(0)
               .max(40)
               .sliderMin(0)
               .sliderMax(20)
               .build()
         );
      this.stealInitDelaySetting = this.sgSteal
         .add(
            new meteordevelopment.meteorclient.settings.IntSetting.Builder()
               .name("初始延迟")
               .description("开箱到取第一组之间先等多少刻（对应彗星端的 \ninitial-delay；本模块由服务端内容同步事件触发、\n已确保槽位数据到位，所以可以很短）")
               .defaultValue(1)
               .min(0)
               .max(40)
               .sliderMin(0)
               .sliderMax(20)
               .build()
         );
      this.searching = false;
      this.manualSeed = null;
   }

   @Override
   public void onActivate() {
      this.loadStore();
      this.warnedNoSearchRecord = false;
      this.loadSeedStore();
      if (this.manualSeed == null && this.seedStore.hasSeed()) {
         this.manualSeed = this.seedStore.seed();
         this.info("已自动应用上次保存的种子: " + this.manualSeed + "（想换种子：改「种子」输入框后再点一次「应用种子」）");
      }

      if (this.manualSeed != null) {
         String boxText = this.seedSetting.get().trim();
         if (!boxText.isEmpty()) {
            try {
               if (AncientSearchLogic.parseSeedInput(boxText) != this.manualSeed) {
                  this.info("提示：「种子」输入框里是 " + boxText + "，当前生效的是 " + this.manualSeed + "；要用输入框里的那个请点一次「应用种子」");
               }
            } catch (RuntimeException var3) {
            }
         }
      }

      if (this.autoSearchSetting.get()) {
         this.startSearch();
      }

      this.info("古城附魔金搜索模块已启用");
      this.reportStoredMarks();
   }

   @Override
   public void onDeactivate() {
      this.pendingMarks.clear();
      this.abortStealQueue();
      if (this.searchTask != null && !this.searchTask.isDone()) {
         this.searchTask.cancel(true);
         this.setSearching(false);
         this.info("搜索已取消");
      }

      if (this.mc.level != null) {
         String scope = this.currentScope();
         if (scope != null && !this.chestStore.isEmpty(scope)) {
            int removed = this.clearWaypointsOf(this.chestStore.marks(scope));
            if (removed > 0) {
               this.info("已移除 " + removed + " 个 Xaero 路径点（本地记录保留，重新开启模块可恢复）");
            }
         }
      }

      this.groundCache.clear();
      this.info("古城附魔金搜索模块已禁用");
   }

   @EventHandler
   private void onTickPost(Post event) {
      this.tickCounter++;
      if (this.searchTask != null && this.searchTask.isDone()) {
         this.setSearching(false);
         this.searchTask = null;
         this.startSearchSetting.set(false);
      }

      this.flushPendingMarks();
      if (this.autoCleanSetting.get()) {
         this.cleanupStaleMarks();
      }

      if (this.autoStealSetting.get()) {
         this.processStealQueue();
      }
   }

   @EventHandler
   private void onInventory(InventoryEvent event) {
      if (this.autoStealSetting.get()) {
         if (this.mc.player != null && this.mc.level != null) {
            if (this.mc.screen instanceof AbstractContainerScreen) {
               if (!(this.mc.screen instanceof InventoryScreen)) {
                  AbstractContainerMenu handler = this.mc.player.containerMenu;
                  if (handler != null && handler != this.mc.player.inventoryMenu) {
                     if (event.packet.containerId() == handler.containerId) {
                        boolean targetKnown = this.lastTargetedBlock != null && this.tickCounter - this.lastTargetedAtTick <= 10L;
                        boolean isChest = targetKnown && this.mc.level.getBlockState(this.lastTargetedBlock).getBlock() instanceof ChestBlock;
                        if (!AncientStealLogic.shouldScanContainer(targetKnown, isChest)) {
                           this.debug("自动偷取：打开的不是箱子，跳过（" + (targetKnown ? "识别为其他容器" : "拿不到方块依据") + "）");
                        } else if (this.stealOnlyHitsSetting.get() && !this.isSearchHit(this.lastTargetedBlock)) {
                           if (!this.hasAnySearchRecord()) {
                              if (!this.warnedNoSearchRecord) {
                                 this.warnedNoSearchRecord = true;
                                 this.info("自动偷取已开启「只偷搜索命中的箱子」，但当前没有任何搜索记录，已跳过这个箱子；请先搜索一次，或在设置里关闭该选项");
                              }
                           } else {
                              this.debug("自动偷取：这个箱子不在搜索命中记录里，跳过");
                           }
                        } else {
                           int playerInvStart = Math.max(0, handler.slots.size() - 36);
                           List<Integer> hit = new ArrayList<>();

                           for (int i = 0; i < playerInvStart; i++) {
                              ItemStack stack = handler.getSlot(i).getItem();
                              if (!stack.isEmpty()) {
                                 boolean inList = this.stealItemsSetting.get().contains(stack.getItem());
                                 int swift = AncientStealLogic.swiftSneakLevel(this.bookEnchantLevels(stack));
                                 if (AncientStealLogic.shouldSteal(inList, swift, this.swiftSneakMinLevelSetting.get())) {
                                    hit.add(i);
                                 }
                              }
                           }

                           if (!hit.isEmpty()) {
                              if (this.stealQueueSyncId != handler.containerId) {
                                 this.commitPendingStealOptimistically();
                              }

                              this.stealQueue.clear();
                              this.stealQueue.addAll(hit);
                              this.stealQueueSyncId = handler.containerId;
                              this.stealDelayTimer = Math.max(0, this.stealInitDelaySetting.get());
                              this.stealSummary.clear();
                              this.debug("自动偷取：命中 " + hit.size() + " 个槽位");
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void processStealQueue() {
      if (!this.stealQueue.isEmpty() || this.pendingStealSlot >= 0) {
         AbstractContainerMenu handler = this.mc.player == null ? null : this.mc.player.containerMenu;
         boolean sameScreen = this.mc.screen instanceof AbstractContainerScreen && handler != null && handler.containerId == this.stealQueueSyncId;
         if (!sameScreen) {
            this.abortStealQueue();
         } else {
            this.verifyPendingSteal(handler);
            if (this.stealQueue.isEmpty()) {
               this.reportStealSummary();
            } else if (this.stealDelayTimer > 0) {
               this.stealDelayTimer--;
            } else {
               int slotId = this.stealQueue.poll();
               ItemStack stack = handler.getSlot(slotId).getItem();
               if (!stack.isEmpty()) {
                  this.stealSummary.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
                  this.rememberPendingSteal(slotId, stack);
                  InvUtils.shiftClick().slotId(slotId);
               }

               int bound = this.stealRandomDelaySetting.get();
               this.stealDelayTimer = AncientStealLogic.delayTicks(
                  this.stealDelaySetting.get(), bound, bound > 0 ? ThreadLocalRandom.current().nextInt(0, bound) : 0
               );
            }
         }
      }
   }

   private void rememberPendingSteal(int slotId, ItemStack stack) {
      this.pendingStealSlot = slotId;
      this.pendingStealCount = stack.getCount();
      this.pendingStealItemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
      int swift = AncientStealLogic.swiftSneakLevel(this.bookEnchantLevels(stack));
      this.pendingStealBookEnchantId = swift > 0 ? "minecraft:swift_sneak" : null;
      this.pendingStealBookLevel = swift;
   }

   private void verifyPendingSteal(AbstractContainerMenu handler) {
      if (this.pendingStealSlot >= 0) {
         int slot = this.pendingStealSlot;
         int amount = this.pendingStealCount;
         String itemId = this.pendingStealItemId;
         String bookEnchantId = this.pendingStealBookEnchantId;
         int bookLevel = this.pendingStealBookLevel;
         this.clearPendingSteal();
         if (handler != null && slot < handler.slots.size()) {
            ItemStack now = handler.getSlot(slot).getItem();
            int left = now.isEmpty() ? 0 : now.getCount();
            int taken = Math.max(0, amount - left);
            if (taken > 0) {
               AncientStealStats stats = AncientStealStats.get();
               if (bookEnchantId != null && bookLevel > 0) {
                  stats.addBook(bookEnchantId, bookLevel, taken);
               } else if (itemId != null) {
                  stats.addItem(itemId, taken);
               }

               this.stealStatsDirty = true;
            }
         }
      }
   }

   private void commitPendingStealOptimistically() {
      if (this.pendingStealSlot >= 0) {
         String itemId = this.pendingStealItemId;
         String bookEnchantId = this.pendingStealBookEnchantId;
         int bookLevel = this.pendingStealBookLevel;
         int amount = this.pendingStealCount;
         this.clearPendingSteal();
         AncientStealStats stats = AncientStealStats.get();
         if (bookEnchantId != null && bookLevel > 0) {
            stats.addBook(bookEnchantId, bookLevel, amount);
         } else if (itemId != null) {
            stats.addItem(itemId, amount);
         }

         this.stealStatsDirty = true;
      }
   }

   private void clearPendingSteal() {
      this.pendingStealSlot = -1;
      this.pendingStealItemId = null;
      this.pendingStealBookEnchantId = null;
      this.pendingStealBookLevel = 0;
      this.pendingStealCount = 0;
   }

   private void saveStealStatsIfDirty() {
      if (this.stealStatsDirty) {
         if (StealStatsFile.save(AncientStealStats.get())) {
            this.stealStatsDirty = false;
         } else {
            this.debug("累计统计落盘失败，稍后重试");
         }
      }
   }

   private void abortStealQueue() {
      this.commitPendingStealOptimistically();
      this.stealQueue.clear();
      this.stealQueueSyncId = -1;
      this.reportStealSummary();
   }

   private void reportStealSummary() {
      if (!this.stealSummary.isEmpty()) {
         StringBuilder sb = new StringBuilder();
         this.stealSummary.forEach((name, count) -> {
            if (!sb.isEmpty()) {
               sb.append("、");
            }

            sb.append(name).append("×").append(count);
         });
         this.info("自动偷取完成：" + sb);
         this.stealSummary.clear();
      }

      this.saveStealStatsIfDirty();
   }

   private Map<String, Integer> bookEnchantLevels(ItemStack stack) {
      if (!stack.is(Items.ENCHANTED_BOOK)) {
         return Map.of();
      }

      ItemEnchantments enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
      Map<String, Integer> out = new HashMap<>();

      for (Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
         entry.getKey().unwrapKey().ifPresent(key -> out.put(key.identifier().toString(), entry.getIntValue()));
      }

      return out;
   }

   @EventHandler
   private void onRender(Render3DEvent event) {
      if (this.highlightSetting.get() && this.mc.player != null && this.mc.level != null) {
         String scope = this.currentScope();
         if (scope != null) {
            if (!this.chestStore.isEmpty(scope)) {
               Long storedSeed = this.chestStore.scopeSeed(scope);
               Long currentSeed = this.currentSeedGuess();
               if (storedSeed == null || currentSeed == null || storedSeed.equals(currentSeed)) {
                  BlockPos p = this.mc.player.blockPosition();

                  for (AncientChestStore.Mark m : AncientChestStore.within(
                     this.chestStore.marks(scope), p.getX(), p.getY(), p.getZ(), this.highlightRadiusSetting.get()
                  )) {
                     SettingColor color = this.colorOf(m.label());
                     event.renderer.box(new BlockPos(m.x(), m.y(), m.z()), color, color, ShapeMode.Both, 0);
                     if (this.beamSetting.get()) {
                        this.drawBeam(event, m.x(), m.y(), m.z(), color);
                     }
                  }
               }
            }
         }
      }
   }

   private void drawBeam(Render3DEvent event, int x, int y, int z, SettingColor color) {
      Object dim = this.mc.level != null ? this.mc.level.dimension() : null;
      if (dim != this.groundCacheWorld) {
         this.groundCache.clear();
         this.groundCacheWorld = dim;
      }

      long key = (long)x << 32 | z & 4294967295L;
      Integer ground = this.groundCache.get(key);
      if (ground == null) {
         ground = this.findSurfaceY(x, z);
         if (ground == null) {
            return;
         }

         this.groundCache.put(key, ground);
      }

      if (ground > y + 1) {
         double half = 0.0625;
         event.renderer.box(x + 0.5 - half, y + 1, z + 0.5 - half, x + 0.5 + half, ground.intValue(), z + 0.5 + half, color, color, ShapeMode.Both, 0);
      }
   }

   private Integer findSurfaceY(int x, int z) {
      BlockPos pos = new BlockPos(x, this.mc.level.getMinY(), z);
      if (!this.isChunkLoaded(pos)) {
         return null;
      }

      try {
         return this.mc.level.getHeight(Types.WORLD_SURFACE, x, z);
      } catch (RuntimeException e) {
         return null;
      }
   }

   private SettingColor colorOf(String label) {
      if ("附魔金".equals(label)) {
         return this.goldColorSetting.get();
      } else {
         return "迅捷3".equals(label) ? this.blueColorSetting.get() : this.purpleColorSetting.get();
      }
   }

   private String waypointColorOf(String label) {
      if ("附魔金".equals(label)) {
         return "GOLD";
      } else {
         return "迅捷3".equals(label) ? "BLUE" : "PURPLE";
      }
   }

   private String currentScope() {
      if (this.mc.level == null) {
         return null;
      }

      String server = this.mc.getCurrentServer() != null ? this.mc.getCurrentServer().ip : "单人";
      return server + "|" + this.mc.level.dimension().identifier();
   }

   private boolean isSearchHit(BlockPos pos) {
      if (pos == null) {
         return false;
      }

      String scope = this.currentScope();
      return scope == null ? false : this.chestStore.isSearchHit(scope, pos.getX(), pos.getZ(), 3);
   }

   private boolean hasAnySearchRecord() {
      String scope = this.currentScope();
      return scope == null ? false : this.chestStore.size(scope) > 0 || this.chestStore.openedCount(scope) > 0;
   }

   private static Path storePath() {
      return FabricLoader.getInstance().getGameDir().resolve("fo-ancient-chests.json");
   }

   private void loadStore() {
      if (!this.storeLoaded) {
         this.storeLoaded = true;
         Path path = storePath();

         try {
            this.chestStore = Files.exists(path) ? AncientChestStore.fromJson(Files.readString(path, StandardCharsets.UTF_8)) : new AncientChestStore();
         } catch (IOException | RuntimeException e) {
            this.chestStore = new AncientChestStore();
            this.warning("读取古城箱子记录失败，已从空记录开始: " + e.getMessage());
         }
      }
   }

   private void saveStore() {
      Path path = storePath();

      try {
         Files.writeString(path, this.chestStore.toJson(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         this.warning("保存古城箱子记录失败: " + e.getMessage());
      }
   }

   private void reportStoredMarks() {
      this.loadStore();
      String scope = this.currentScope();
      if (scope != null) {
         Long storedSeed = this.chestStore.scopeSeed(scope);
         Long currentSeed = this.currentSeedGuess();
         if (storedSeed != null && currentSeed != null && !storedSeed.equals(currentSeed)) {
            int n = this.chestStore.size(scope);
            this.chestStore.clear(scope);
            this.saveStore();
            this.info("本地记录（" + n + " 个）属于另一个种子（" + storedSeed + "），已清空；请重新搜索");
         } else {
            List<AncientChestStore.Mark> marks = this.chestStore.marks(scope);
            if (!marks.isEmpty()) {
               boolean syncsLoot = this.lootSyncConfirmed;

               for (AncientChestStore.Mark m : marks) {
                  BlockPos pos = new BlockPos(m.x(), m.y(), m.z());
                  if (this.isChunkLoaded(pos)
                     && this.mc.level.getBlockState(pos).getBlock() instanceof ChestBlock
                     && this.mc.level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity lootable
                     && lootable.getLootTable() != null) {
                     syncsLoot = true;
                     break;
                  }
               }

               this.lootSyncConfirmed = syncsLoot;
               List<AncientChestStore.Mark> alive = new ArrayList<>();
               int removedMined = 0;
               int removedOpened = 0;

               for (AncientChestStore.Mark m : marks) {
                  BlockPos pos = new BlockPos(m.x(), m.y(), m.z());
                  if (!this.isChunkLoaded(pos)) {
                     alive.add(m);
                  } else if (!(this.mc.level.getBlockState(pos).getBlock() instanceof ChestBlock)) {
                     removedMined++;
                  } else if (this.mc.level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity lootable) {
                     AncientOpenedChestPolicy.Decision d = AncientOpenedChestPolicy.decide(syncsLoot, lootable.getLootTable() != null);
                     if (d == AncientOpenedChestPolicy.Decision.UNOPENED) {
                        alive.add(m);
                     } else if (d == AncientOpenedChestPolicy.Decision.OPENED) {
                        this.chestStore.markOpened(scope, m.x(), m.z());
                        removedOpened++;
                     } else {
                        alive.add(m);
                     }
                  } else {
                     alive.add(m);
                  }
               }

               if (removedMined + removedOpened > 0) {
                  this.chestStore.clearMarks(scope);
                  if (storedSeed != null) {
                     this.chestStore.setScopeSeed(scope, storedSeed);
                  }

                  for (AncientChestStore.Mark m : alive) {
                     this.chestStore.add(scope, m);
                  }

                  this.saveStore();
               }

               if (alive.isEmpty()) {
                  this.info("本地记录已全部失效（被挖 " + removedMined + " 个，已开 " + removedOpened + " 个），请重新搜索");
               } else {
                  this.info("本地已保存 " + alive.size() + " 个古城目标箱子，走近会自动高亮；正在把路径点写回 Xaero（已跳过被挖 " + removedMined + " 个、已开 " + removedOpened + " 个）...");
                  List<FOAncientCitySearch.PendingMark> batch = new ArrayList<>();

                  for (int i = 0; i < alive.size(); i++) {
                     AncientChestStore.Mark m = alive.get(i);
                     batch.add(new FOAncientCitySearch.PendingMark(m.x(), m.y(), m.z(), m.label(), m.label() + " #" + (i + 1)));
                  }

                  this.writeWaypoints(batch);
               }
            }
         }
      }
   }

   private Long currentSeedGuess() {
      try {
         if (this.mc.getSingleplayerServer() != null) {
            return this.mc.getSingleplayerServer().overworld().getSeed();
         }

         if (this.applySeedSetting.get()) {
            return AncientSearchLogic.parseSeedInput(this.seedSetting.get().trim());
         }
      } catch (RuntimeException var2) {
      }

      return null;
   }

   private void cleanupStaleMarks() {
      if (this.mc.player != null && this.mc.level != null) {
         String scope = this.currentScope();
         if (scope != null && !this.chestStore.isEmpty(scope)) {
            boolean changed = false;
            if (this.mc.hitResult instanceof BlockHitResult hit) {
               this.lastTargetedBlock = hit.getBlockPos();
               this.lastTargetedAtTick = this.tickCounter;
            }

            boolean containerOpen = this.mc.screen instanceof AbstractContainerScreen && !(this.mc.screen instanceof InventoryScreen);
            if (containerOpen && !this.wasContainerOpen && this.lastTargetedBlock != null && this.tickCounter - this.lastTargetedAtTick <= 10L) {
               if (this.mc.level.getBlockState(this.lastTargetedBlock).getBlock() instanceof ChestBlock
                  && this.chestStore.isSearchHit(scope, this.lastTargetedBlock.getX(), this.lastTargetedBlock.getZ(), 3)) {
                  this.chestStore.markOpened(scope, this.lastTargetedBlock.getX(), this.lastTargetedBlock.getZ());
               }

               if (this.chestStore.remove(scope, this.lastTargetedBlock.getX(), this.lastTargetedBlock.getZ())) {
                  XaeroWaypointBridge.removeWaypointAt(this.lastTargetedBlock.getX(), this.lastTargetedBlock.getZ());
                  this.debug("箱子已打开，删除高亮与路径点: " + this.lastTargetedBlock.toShortString());
                  changed = true;
               }

               if (this.removePartnerMark(scope, this.lastTargetedBlock)) {
                  changed = true;
               }
            }

            this.wasContainerOpen = containerOpen;
            if (--this.cleanCooldown <= 0) {
               this.cleanCooldown = 20;
               BlockPos p = this.mc.player.blockPosition();
               int radius = Math.min(this.highlightRadiusSetting.get(), 128);

               for (AncientChestStore.Mark m : AncientChestStore.within(this.chestStore.marks(scope), p.getX(), p.getY(), p.getZ(), radius)) {
                  BlockPos pos = new BlockPos(m.x(), m.y(), m.z());
                  if (this.isChunkLoaded(pos)) {
                     BlockState state = this.mc.level.getBlockState(pos);
                     if (state.getBlock() instanceof ChestBlock) {
                        if (this.mc.level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity lootable) {
                           boolean present = lootable.getLootTable() != null;
                           AncientOpenedChestPolicy.Decision d = AncientOpenedChestPolicy.decide(this.lootSyncConfirmed, present);
                           if (present) {
                              this.lootSyncConfirmed = true;
                           } else if (d == AncientOpenedChestPolicy.Decision.OPENED) {
                              this.chestStore.markOpened(scope, m.x(), m.z());
                              if (this.chestStore.remove(scope, m.x(), m.z())) {
                                 XaeroWaypointBridge.removeWaypointAt(m.x(), m.z());
                                 this.debug("箱子已开过（战利品已生成），删除高亮与路径点: " + pos.toShortString());
                                 changed = true;
                              }
                           }
                        }
                     } else if (this.chestStore.remove(scope, m.x(), m.z())) {
                        XaeroWaypointBridge.removeWaypointAt(m.x(), m.z());
                        this.debug("箱子不在了（被挖/被替换），删除高亮与路径点: " + pos.toShortString());
                        changed = true;
                     }
                  }
               }
            }

            if (changed) {
               this.saveStore();
            }
         }
      }
   }

   private boolean removePartnerMark(String scope, BlockPos pos) {
      BlockState state = this.mc.level.getBlockState(pos);
      if (!(state.getBlock() instanceof ChestBlock)) {
         return false;
      }

      Direction facing = state.getValue(ChestBlock.FACING);
      ChestType type = state.getValue(ChestBlock.TYPE);
      if (type == ChestType.SINGLE) {
         return false;
      }

      Direction partnerDir = type == ChestType.LEFT ? facing.getClockWise() : facing.getCounterClockWise();
      BlockPos partner = pos.relative(partnerDir);
      if (!this.isChunkLoaded(partner)) {
         return false;
      }

      BlockState partnerState = this.mc.level.getBlockState(partner);
      if (partnerState.getBlock() instanceof ChestBlock && partnerState.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
         this.chestStore.markOpened(scope, partner.getX(), partner.getZ());
         if (this.chestStore.remove(scope, partner.getX(), partner.getZ())) {
            XaeroWaypointBridge.removeWaypointAt(partner.getX(), partner.getZ());
            this.debug("双箱另一半已随开删除高亮与路径点: " + partner.toShortString());
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean isChunkLoaded(BlockPos pos) {
      try {
         return this.mc.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
      } catch (RuntimeException e) {
         return false;
      }
   }

   private void startSearch() {
      if (this.searching) {
         this.warning("搜索正在进行中...");
      } else if (this.mc.player == null) {
         this.error("玩家不存在");
      } else {
         Long seed = this.manualSeed;
         if (seed == null && this.mc.getSingleplayerServer() != null) {
            seed = this.mc.getSingleplayerServer().overworld().getSeed();
         }

         if (seed == null) {
            this.error("无法获取世界种子，请手动设置种子");
         } else {
            this.activeSeed = seed;
            this.storeReplacePending = true;
            this.pendingMarks.clear();
            this.setSearching(true);
            BlockPos playerPos = this.mc.player.blockPosition();
            this.info("开始搜索古城中的" + this.searchTypeSetting.get() + "... 半径: " + this.searchRadiusSetting.get() + " 区块 版本: " + this.gameVersionSetting.get());
            long finalSeed = seed;
            this.searchTask = CompletableFuture.runAsync(() -> {
               try {
                  this.scanForCities(finalSeed, playerPos);
               } catch (Throwable t) {
                  this.error("异步任务异常: " + t.getMessage());
                  this.debugStack(t);
               } finally {
                  this.setSearching(false);
               }
            });
         }
      }
   }

   private void scanForCities(long seed, BlockPos playerPos) {
      List<FoundChest> results = new ArrayList<>();
      int radius = this.searchRadiusSetting.get();
      CubiomesJNI jni = null;
      long generator = 0L;
      boolean jniReady = false;
      this.debug("DLL 加载状态: " + CubiomesJNI.isLibraryLoaded());

      try {
         if (CubiomesJNI.isLibraryLoaded()) {
            jni = new CubiomesJNI();
            int versionId = this.gameVersionSetting.get() == GameVersionOption.FROM_26_1 ? 24 : 23;
            generator = jni.initGenerator(versionId, seed);
            jniReady = true;
            this.debug("生成器初始化完成: versionId=" + versionId + " generator=" + generator);
         }
      } catch (Throwable t) {
         this.debug("生成器初始化失败: " + t);
         this.debugStack(t);
         jniReady = false;
      }

      this.info("搜索参数: 半径=" + radius + "区块, 种子=" + seed);
      this.info("战利品表版本: " + this.gameVersionSetting.get());
      List<AncientCityLocatorLogic.City> cities = AncientCityLocatorLogic.findNearby(seed, playerPos.getX(), playerPos.getZ(), radius);
      this.info("定位完成: 半径内候选古城 " + cities.size() + " 座");
      if (jniReady) {
         this.info("群系验证: 已启用（cubiomes）");
      } else {
         this.warning("CubiomesJNI 原生库不可用，跳过群系验证；候选里可能包含实际不生成的古城（前往前请留意）。");
      }

      int total = cities.size();
      int done = 0;
      int found = 0;
      int lastPct = -1;

      for (AncientCityLocatorLogic.City city : cities) {
         if (!this.searching) {
            return;
         }

         done++;
         int pct = done * 100 / Math.max(1, total);
         if (pct - lastPct >= 10) {
            lastPct = pct;
            this.info("进度: " + done + "/" + total + " (" + pct + "%%)  已找到 " + found + " 个古城");
         }

         int cityChunkX = city.chunkX();
         int cityChunkZ = city.chunkZ();

         try {
            if (jniReady && jni != null) {
               int probeX = city.blockX() + 8;
               int probeZ = city.blockZ() + 8;
               boolean viable = jni.isViableAncientCity(generator, probeX, probeZ);
               this.debug("古城候选 区块 " + cityChunkX + "," + cityChunkZ + " 方块 " + city.blockX() + "," + city.blockZ() + " 群系验证=" + viable);
               if (!viable) {
                  continue;
               }
            }

            found++;
            List<FoundChest> chests = this.chestsOfOneCity(seed, cityChunkX, cityChunkZ, playerPos);
            this.debug("城市箱子收集完成: 候选 " + chests.size() + " 个");
            results.addAll(chests);
         } catch (Throwable t) {
            this.debug("古城 区块 " + cityChunkX + "," + cityChunkZ + " 处理异常: " + t);
            this.debugStack(t);
         }
      }

      if (jni != null && generator != 0L) {
         try {
            jni.freeGenerator(generator);
         } catch (Throwable var23) {
         }
      }

      this.reportResults(results, playerPos);
      this.setSearching(false);
   }

   private List<FoundChest> chestsOfOneCity(long seed, int cityChunkX, int cityChunkZ, BlockPos playerPos) {
      List<FoundChest> results = new ArrayList<>();
      AncientResourceSource structures = AncientResourceSource.bundledStructures();
      AncientResourceSource pools = AncientResourceSource.bundledPools();
      AncientResourceSource dataSource = AncientResourceSource.bundledLootTables(this.gameVersionSetting.get());
      List<AncientJigsawSimulator.Piece> pieces = AncientJigsawSimulator.simulate(seed, cityChunkX, cityChunkZ, structures, pools);
      List<AncientChestExtractor.Chest> chests = AncientChestExtractor.extract(pieces, seed, structures);
      this.debug("古城结构生成完成: 区块 " + cityChunkX + "," + cityChunkZ + " 拼图块 " + pieces.size() + " 箱子 " + chests.size());
      AncientEnchantData enchantData = AncientEnchantData.bundled();
      LootTarget target = this.searchTypeSetting.get();

      for (AncientChestExtractor.Chest chest : chests) {
         String lootTableId = chest.lootTable().replace("minecraft:", "");
         AncientLootTable table = AncientLootTable.load(lootTableId, dataSource);
         List<AncientLootEvaluator.ItemStack> items = AncientLootEvaluator.roll(table, chest.seed(), enchantData);
         boolean hasGold = target != LootTarget.SWIFT_SNEAK_3 && AncientLootEvaluator.hasEnchantedGoldenApple(items);
         boolean hasSwift = target != LootTarget.ENCHANTED_GOLDEN_APPLE && AncientLootEvaluator.hasSwiftSneak(items, 3);
         if (!hasGold && !hasSwift) {
            this.debug("箱子 " + chest.x() + "," + chest.y() + "," + chest.z() + " 判定: 附魔金=" + hasGold + " 迅捷3=" + hasSwift + "（无目标物品，跳过）");
         } else {
            double dist = Math.sqrt(
               Math.pow(chest.x() - playerPos.getX(), 2.0) + Math.pow(chest.y() - playerPos.getY(), 2.0) + Math.pow(chest.z() - playerPos.getZ(), 2.0)
            );
            String label = hasGold && hasSwift ? "两者" : (hasGold ? "附魔金" : "迅捷3");
            results.add(new FoundChest(new BlockPos(chest.x(), chest.y(), chest.z()), dist, label));
            this.debug("箱子命中: " + chest.x() + "," + chest.y() + "," + chest.z() + " -> " + label);
         }
      }

      return results;
   }

   private void reportResults(List<FoundChest> results, BlockPos playerPos) {
      if (results.isEmpty()) {
         this.warning("在指定范围内未找到包含" + this.searchTypeSetting.get() + "的古城箱子");
      } else {
         results.sort(Comparator.comparingDouble(fcx -> fcx.distance));

         for (int i = 0; i < results.size(); i++) {
            FoundChest fc = results.get(i);
            String name = this.showDistanceSetting.get()
               ? String.format("%s #%d (%.0fm)", fc.label, i + 1, fc.distance)
               : String.format("%s #%d", fc.label, i + 1);
            this.pendingMarks.add(new FOAncientCitySearch.PendingMark(fc.pos.getX(), fc.pos.getY(), fc.pos.getZ(), fc.label, name));
         }

         this.info("=".repeat(50));
         this.info("搜索完成！找到 " + results.size() + " 个箱子:");
         this.info("=".repeat(50));

         for (int i = 0; i < results.size(); i++) {
            FoundChest fc = results.get(i);
            if (this.showDistanceSetting.get()) {
               this.info(String.format("[#%d][%s] 位置: %d, %d, %d (距离: %.0f 米)", i + 1, fc.label, fc.pos.getX(), fc.pos.getY(), fc.pos.getZ(), fc.distance));
            } else {
               this.info(String.format("[#%d][%s] 位置: %d, %d, %d", i + 1, fc.label, fc.pos.getX(), fc.pos.getY(), fc.pos.getZ()));
            }
         }

         this.info("=".repeat(50));
         this.info("高亮：附魔金=金色 / 迅捷潜行3=蓝色 / 两者=紫色；走近 " + this.highlightRadiusSetting.get() + " 格内自动显示");
         this.info("已开或已被挖掉的箱子会自动删掉高亮与路径点");
         this.info("=".repeat(50));
      }
   }

   private void flushPendingMarks() {
      if (!this.pendingMarks.isEmpty()) {
         List<FOAncientCitySearch.PendingMark> batch = new ArrayList<>(this.pendingMarks);
         this.pendingMarks.clear();
         this.debug("开始写入 " + batch.size() + " 个命中点（客户端线程）");
         this.loadStore();
         String scope = this.currentScope();
         int recorded = 0;
         int skippedOpened = 0;
         List<FOAncientCitySearch.PendingMark> toWrite = new ArrayList<>();
         if (scope != null) {
            if (this.storeReplacePending) {
               this.storeReplacePending = false;
               this.clearWaypointsOf(this.chestStore.marks(scope));
               this.chestStore.clearMarks(scope);
            }

            if (this.activeSeed != null) {
               this.chestStore.setScopeSeed(scope, this.activeSeed);
            }

            for (FOAncientCitySearch.PendingMark m : batch) {
               if (this.chestStore.isOpen(scope, m.x(), m.z())) {
                  skippedOpened++;
               } else if (this.chestStore.add(scope, new AncientChestStore.Mark(m.x(), m.y(), m.z(), m.label()))) {
                  recorded++;
                  toWrite.add(m);
               }
            }

            this.saveStore();
         }

         if (!toWrite.isEmpty()) {
            this.writeWaypoints(toWrite);
         }

         if (scope != null && recorded > 0) {
            this.info(
               "已记录 " + recorded + " 个新箱子到本地（本地共 " + this.chestStore.size(scope) + " 个）" + (skippedOpened > 0 ? "；已跳过 " + skippedOpened + " 个开过的箱子" : "")
            );
         }
      }
   }

   private void writeWaypoints(List<FOAncientCitySearch.PendingMark> batch) {
      XaeroWaypointBridge.Preference pref = this.waypointChannelSetting.get();
      XaeroWaypointBridge.Channel channel = XaeroWaypointBridge.pick(pref);
      this.debug(
         "Xaero 状态: "
            + XaeroWaypointBridge.statusText()
            + " | 官方通道="
            + XaeroWaypointBridge.officialSupported()
            + " 路径点集通道="
            + XaeroWaypointBridge.waypointSetSupported()
            + " | 实测通道="
            + channel
      );
      if (channel == XaeroWaypointBridge.Channel.NONE) {
         this.warning(XaeroWaypointBridge.statusText() + "，无法添加路径点（世界内高亮不受影响）");
         if (pref != XaeroWaypointBridge.Preference.AUTO) {
            this.warning("当前「路径点写入方式」被设为「" + pref + "」，可改回「自动」再试");
         }
      } else {
         int added = 0;

         for (FOAncientCitySearch.PendingMark m : batch) {
            int waypointY = m.y() + 1;
            if (XaeroWaypointBridge.addWaypoint(pref, m.x(), waypointY, m.z(), m.waypointName(), m.label(), this.waypointColorOf(m.label()))) {
               added++;
            }
         }

         if (added == 0) {
            this.warning("Xaero 路径点写入失败（" + XaeroWaypointBridge.statusText() + "）。若此刻不在游戏世界内（例如停在主界面），请先进入世界再重试。");
         } else {
            String channelName = channel == XaeroWaypointBridge.Channel.OFFICIAL ? "官方第三方接口（不占用你自己的路径点列表）" : "玩家路径点集（会出现在你自己的路径点列表里）";
            this.info("已写入 " + added + "/" + batch.size() + " 个路径点到 Xaero，通道: " + channelName);
         }
      }
   }

   private int clearWaypointsOf(List<AncientChestStore.Mark> marks) {
      int removed = 0;

      for (AncientChestStore.Mark m : marks) {
         if (XaeroWaypointBridge.removeWaypointAt(m.x(), m.z())) {
            removed++;
         }
      }

      return removed;
   }

   private void onApplySeedChanged(boolean apply) {
      if (apply) {
         String seedText = this.seedSetting.get().trim();
         if (seedText.isEmpty()) {
            this.manualSeed = null;
            this.seedStore.setSeed(null);
            boolean cleared = this.seedStore.save();
            this.info(cleared ? "已清除保存的种子（下次打开模块不再自动应用）" : "已清除本次生效的种子（⚠️ 文件写入失败，重启后可能仍会自动应用）");
            this.applySeedSetting.set(false);
         } else {
            long parsed;
            try {
               parsed = AncientSearchLogic.parseSeedInput(seedText);
            } catch (RuntimeException e) {
               this.error("设置种子失败: " + e.getMessage());
               this.applySeedSetting.set(false);
               return;
            }

            this.manualSeed = parsed;
            this.seedStore.setSeed(parsed);
            boolean saved = this.seedStore.save();
            this.info("已设置种子: " + seedText + (saved ? "（已保存，下次打开模块自动生效）" : "（⚠️ 保存失败，本次有效但重启后需重新应用）"));
            this.applySeedSetting.set(false);
         }
      }
   }

   private void loadSeedStore() {
      if (!this.seedStoreLoaded) {
         this.seedStoreLoaded = true;
         this.seedStore.setSeed(AncientSeedStore.load().seed());
      }
   }

   private void setSearching(boolean value) {
      this.searching = value;
   }

   private void debug(String msg) {
      if (this.debugModeSetting.get()) {
         this.info("[调试] " + msg);
      }
   }

   private void debugStack(Throwable t) {
      if (this.debugModeSetting.get()) {
         this.info("[调试] 异常: " + t);

         for (StackTraceElement el : t.getStackTrace()) {
            this.info("[调试]   at " + el);
         }

         for (Throwable cause = t.getCause(); cause != null; cause = cause.getCause()) {
            this.info("[调试] 由以下原因引起: " + cause);

            for (StackTraceElement el : cause.getStackTrace()) {
               this.info("[调试]   at " + el);
            }
         }
      }
   }

   private record PendingMark(int x, int y, int z, String label, String waypointName) {
   }
}

package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.PickupNextLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import com.fo.addon.utils.TrashDefaults;
import com.fo.addon.utils.TrashLinkConfig;
import com.fo.addon.utils.TrashLinkSettings;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoTool;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class AutoMining extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgAutoTrash = this.settings.createGroup("自动扔垃圾");
   private final Setting<AutoMining.MiningMode> miningMode = this.sgGeneral
      .add(((Builder)((Builder)((Builder)new Builder().name("挖矿模式")).description("钻石（主世界）或远古残骸（下界）.")).defaultValue(AutoMining.MiningMode.DIAMOND)).build());
   private final Setting<Boolean> debrisYRange = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("残骸Y范围限制")
            .description("远古残骸模式限制挖掘 Y 8~22（残骸生成区间）；\n关闭则仅限制最低 Y=6 防挖穿基岩")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> autoTrash = this.sgAutoTrash
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("启用自动扔垃圾")
            .description("联动开启 FO 自动扔垃圾，\n使用下方配置的模式与白/黑名单；\n关闭时不影响 AutoTrash 模块自身状态.")
            .defaultValue(false)
            .build()
      );
   private final TrashLinkSettings trashLinkSettings = new TrashLinkSettings(
      this.sgAutoTrash,
      TrashDefaults.toItems(Items.QUARTZ, Items.DIAMOND, Items.DIAMOND_BLOCK, Items.ANCIENT_DEBRIS),
      this.autoTrash::get
   );
   private final Setting<Boolean> autoKillAura = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("联动杀戮光环")
            .description("开启自动挖矿时同步开启 FO 杀戮光环，\n关闭时同步关闭（成对联动）")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> debugOutput = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("调试输出").description("在聊天栏输出详细状态信息.").defaultValue(false).build());
   private final Setting<Boolean> avoidMobs = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("怪物避让")
            .description("设置 Baritone 怪物避让\n（探测半径/系数/刷怪笼避让）.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> avoidBlocks = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("方块避让")
            .description("设置 Baritone 避让深暗之域方块与刷怪笼，\n防止挖到监守者相关方块.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> avoidDeepDark = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("深暗之域避让")
            .description("主世界钻石模式下，检测到身处\n深暗之域（minecraft:deep_dark）时\n自动逃离到安全位置.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> pickDroppedItems = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("捡取挖掘掉落物")
            .description("开启后让 Baritone 在挖矿找不到新矿时把\n地面掉落物当目标捡起，兜住挖了没捡到的钻石/残骸.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Integer> pickaxeThreshold = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("镐子耐久阈值")
            .description("镐子剩余耐久低于该值时，\n残骸模式自动挖石英修复（仅残骸模式生效）.")
            .defaultValue(200)
            .min(50)
            .sliderMin(50)
            .sliderMax(500)
            .build()
      );
   private final Setting<Boolean> placeRotate = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("放置旋转")
            .description("放置/打开容器前旋转视角对准目标，\n避免服务器视线回溯拒绝交互.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Integer> craftWaitDelay = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("合成等待延时")
            .description("合成相关点击之间的等待刻数，避免点击过快被服务器忽略.")
            .defaultValue(2)
            .min(0)
            .sliderMin(0)
            .sliderMax(20)
            .build()
      );
   private AutoMining.MiningState state = AutoMining.MiningState.IDLE;
   private AutoMining.MiningState previousState = AutoMining.MiningState.IDLE;
   private int stateWaitTicks = 0;
   private int tickCount = 0;
   private int lastPickaxeCheck = 0;
   private int miningStartedTick = 0;
   private int pathTimeoutTicks = 0;
   private int pickupTimeoutTicks = 0;
   private int craftActionTicks = 0;
   private int placeActionTicks = 0;
   private int lastTrashTick = -100;
   private boolean linkedTrash = false;
   private int placeRetryTicks = 0;
   private BlockPos standingTarget = null;
   private BlockPos safeSpot = null;
   private BlockPos placeTarget = null;
   private BlockPos placedPos = null;
   private BlockPos minePos = null;
   private BlockPos escapeTarget = null;
   private BlockPos openTarget = null;
   private int repairPickaxeSlot = -1;
   private AutoMining.PickupTarget pickupTargetType = null;
   private int pickupBaseCount = 0;
   private int pickupPathTicks = 0;
   private boolean storingToEnder = false;
   private boolean pendingMiningTable = false;
   private BlockPos pendingTablePos = null;
   private int openContainerTicks = 0;
   private String appliedYRange = null;
   private boolean disconnectFlag = false;
   private String disconnectMsg = null;
   private final List<BlockPos> clearBlocks = new ArrayList<>();
   private int clearIndex = 0;
   public static final int OPEN_CONTAINER_TIMEOUT_TICKS = 400;
   private boolean tookOutBlock = false;

   public AutoMining() {
      super(AddonTemplate.CATEGORY, "FO 自动挖矿", "自动挖矿：钻石/残骸模式全自动挖掘、\n合成、存储、精准回收末影箱、深暗之域逃离。");
   }

   @Override
   public void onActivate() {
      if (this.mc.player != null && this.mc.level != null) {
         boolean isNether = this.mc.level.dimension() == Level.NETHER;
         if (this.miningMode.get() == AutoMining.MiningMode.DIAMOND && isNether) {
            this.error("钻石模式仅限主世界使用！");
            this.toggle();
         } else if (this.miningMode.get() == AutoMining.MiningMode.ANCIENT_DEBRIS && !isNether) {
            this.error("残骸模式仅限下界使用！");
            this.toggle();
         } else {
            String missing = firstMissingStartupItem(
               this.findFortunePickaxeSlot() != -1,
               this.findSlot(Items.ENDER_CHEST) != -1,
               this.findSlot(Items.CRAFTING_TABLE) != -1,
               this.findSilkTouchPickaxeSlot() != -1
            );
            if (missing != null) {
               this.error("背包缺少必要物品！需要：" + missing);
               this.toggle();
            } else {
               AutoLog logPlus = Modules.get().get(AutoLog.class);
               if (logPlus != null && !logPlus.isActive()) {
                  this.info("建议打开自动LogPlus 模块（血量/图腾过低自动下线保护）");
               }

               PathManagers.get().applyMiningAvoidance(this.avoidMobs.get(), this.avoidBlocks.get());
               PathManagers.get().setAutoTool(false);
               PathManagers.get().setMineScanDroppedItems(this.pickDroppedItems.get());
               AutoTool autoTool = Modules.get().get(AutoTool.class);
               if (autoTool != null && !autoTool.isActive()) {
                  autoTool.toggle();
               }

               if (this.autoTrash.get()) {
                  AutoTrash trash = Modules.get().get(AutoTrash.class);
                  if (trash != null) {
                     TrashLinkConfig config = this.trashLinkSettings.toConfig();
                     trash.enableForLink(this, config);
                     this.linkedTrash = true;
                     this.info(
                        "已联动开启 FO 自动扔垃圾（模式: "
                           + config.mode()
                           + "，白名单 "
                           + config.whitelist().size()
                           + " 项，黑名单 "
                           + config.blacklist().size()
                           + " 项）."
                     );
                  }
               }

               if (this.autoKillAura.get()) {
                  FOKillAura ka = Modules.get().get(FOKillAura.class);
                  if (ka != null && !ka.isActive()) {
                     ka.toggle();
                  }
               }

               this.state = AutoMining.MiningState.MINING;
               this.tickCount = 0;
               this.miningStartedTick = 0;
               this.lastPickaxeCheck = 0;
               this.escapeTarget = null;
               this.disconnectFlag = false;
               this.startMining();
               this.info("已启动（" + this.miningMode.get() + "）");
            }
         }
      } else {
         this.toggle();
      }
   }

   @Override
   public void onDeactivate() {
      PathManagers.get().resetMiningAvoidance();
      if (this.linkedTrash) {
         AutoTrash trash = Modules.get().get(AutoTrash.class);
         if (trash != null) {
            trash.disableForLink(this);
         }

         this.linkedTrash = false;
      }

      if (this.autoKillAura.get()) {
         FOKillAura ka = Modules.get().get(FOKillAura.class);
         if (ka != null && ka.isActive()) {
            ka.toggle();
         }
      }

      PathManagers.get().stop();
      this.state = AutoMining.MiningState.IDLE;
      this.previousState = AutoMining.MiningState.IDLE;
      this.safeSpot = null;
      this.placeTarget = null;
      this.placedPos = null;
      this.escapeTarget = null;
      this.standingTarget = null;
      this.openContainerTicks = 0;
      this.appliedYRange = null;
      this.clearBlocks.clear();
      this.clearIndex = 0;
      this.repairPickaxeSlot = -1;
      this.pickupTargetType = null;
      this.storingToEnder = false;
      this.pendingMiningTable = false;
      this.pendingTablePos = null;
      this.pickupPathTicks = 0;
      this.pickupBaseCount = 0;
   }

   @EventHandler
   private void onTick(Post event) {
      if (this.mc.player != null && this.mc.level != null) {
         this.tickCount++;
         if (this.miningMode.get() == AutoMining.MiningMode.DIAMOND
            && this.avoidDeepDark.get()
            && this.state != AutoMining.MiningState.ESCAPING_DEEP_DARK
            && this.isDeepDark(this.mc.player.blockPosition())) {
            PathManagers.get().stop();
            this.info("检测到深暗之域，开始逃离");
            this.escapeTarget = null;
            this.state = AutoMining.MiningState.ESCAPING_DEEP_DARK;
         } else {
            if (this.disconnectFlag) {
               this.disconnect(this.disconnectMsg != null ? this.disconnectMsg : "自动挖矿异常，自动断开连接");
               this.disconnectFlag = false;
            }

            switch (this.state) {
               case IDLE:
                  this.idle();
                  break;
               case MINING:
                  this.mining();
                  break;
               case REPAIRING_PICKAXE:
                  this.repairingPickaxe();
                  break;
               case INVENTORY_FULL:
                  this.inventoryFull();
                  break;
               case FINDING_SAFE_SPOT:
                  this.findingSafeSpot();
                  break;
               case PATHING_TO_SAFE_SPOT:
                  this.pathingToSafeSpot();
                  break;
               case CLEARING_AREA:
                  this.clearingArea();
                  break;
               case PLACING_CRAFTING_TABLE:
                  this.placingCraftingTable();
                  break;
               case CRAFTING:
                  this.crafting();
                  break;
               case PLACING_SHULKER:
                  this.placingShulker();
                  break;
               case STORING_ITEMS:
                  this.storingItems();
                  break;
               case STORING_IN_ENDER_CHEST:
                  this.storingInEnderChest();
                  break;
               case MINING_SHULKER:
                  this.miningShulker();
                  break;
               case MINING_CRAFTING_TABLE:
                  this.miningCraftingTable();
                  break;
               case MINING_ENDER_CHEST:
                  this.miningEnderChest();
                  break;
               case PLACING_ENDER_CHEST:
                  this.placingEnderChest();
                  break;
               case PICKING_UP_ITEM:
                  this.pickingUpItem();
                  break;
               case WAITING:
                  this.waiting();
                  break;
               case PLACE_ROTATE_WAIT:
               case PLACE_SNAPBACK_WAIT:
               case OPEN_ROTATE_WAIT:
               case OPEN_SNAPBACK_WAIT:
                  this.rotateWaitFallthrough();
                  break;
               case ESCAPING_DEEP_DARK:
                  this.escapingDeepDark();
            }
         }
      }
   }

   private void idle() {
      if (this.tickCount % 2 == 0) {
         this.state = AutoMining.MiningState.MINING;
         this.startMining();
      }
   }

   private void mining() {
      if (this.isInventoryFull()) {
         PathManagers.get().stop();
         this.info("背包已满，寻找安全位置存储");
         this.state = AutoMining.MiningState.INVENTORY_FULL;
      } else {
         if (this.miningMode.get() == AutoMining.MiningMode.ANCIENT_DEBRIS) {
            this.craftQuartzBlock();
         }

         if (this.miningMode.get() == AutoMining.MiningMode.ANCIENT_DEBRIS && this.tickCount - this.lastPickaxeCheck >= 20) {
            this.lastPickaxeCheck = this.tickCount;
            int slot = this.findLowDurabilityPickaxe();
            if (slot != -1) {
               this.repairPickaxeSlot = slot;
               PathManagers.get().stop();
               this.info("镐子耐久不足，开始挖掘石英修复");
               this.state = AutoMining.MiningState.REPAIRING_PICKAXE;
               return;
            }
         }

         if (shouldRestartMining(PathManagers.get().isMining(), this.tickCount - this.miningStartedTick)) {
            this.miningStartedTick = this.tickCount;
            this.startMining();
         }
      }
   }

   public static boolean shouldRestartMining(boolean miningActive, int elapsedTicks) {
      return !miningActive && elapsedTicks >= 100;
   }

   private void repairingPickaxe() {
      if (this.repairPickaxeSlot != -1 && !this.mc.player.getInventory().getItem(this.repairPickaxeSlot).isEmpty()) {
         if (!PathManagers.get().isMining()) {
            this.info("开始挖掘石英矿修复镐子");
            this.applyYRange(10, 117, "修镐石英");
            PathManagers.get().mine(Blocks.NETHER_QUARTZ_ORE);
         }

         this.craftQuartzBlock();
         if (this.isPickaxeRepaired()) {
            PathManagers.get().stop();
            this.info("镐子已完全修复，继续挖掘残骸");
            this.repairPickaxeSlot = -1;
            this.startMining();
            this.state = AutoMining.MiningState.MINING;
         }
      } else {
         this.repairPickaxeSlot = -1;
         this.state = AutoMining.MiningState.MINING;
      }
   }

   private void inventoryFull() {
      BlockPos playerPos = this.mc.player.blockPosition();
      BlockPos spot = this.findSafeSpot();
      if (spot == null) {
         this.error("找不到安全的位置放置方块");
         this.toggle();
      } else {
         this.safeSpot = spot;
         this.debug("找到安全位置: " + spot.toShortString());
         double dist = playerPos.distSqr(spot);
         this.state = dist < 4.0 ? AutoMining.MiningState.CLEARING_AREA : AutoMining.MiningState.PATHING_TO_SAFE_SPOT;
      }
   }

   private void findingSafeSpot() {
      if (this.safeSpot == null) {
         BlockPos spot = this.findSafeSpot();
         if (spot == null) {
            this.info("找不到安全的位置放置方块，等待后重试");
            this.waitTicks(AutoMining.MiningState.FINDING_SAFE_SPOT, 40);
            return;
         }

         this.safeSpot = spot;
         this.info("找到安全位置: " + spot.toShortString());
      }

      double dist = this.mc.player.blockPosition().distSqr(this.safeSpot);
      if (dist < 4.0) {
         this.state = AutoMining.MiningState.CLEARING_AREA;
      } else {
         this.state = AutoMining.MiningState.PATHING_TO_SAFE_SPOT;
      }
   }

   private void pathingToSafeSpot() {
      if (this.safeSpot == null) {
         this.state = AutoMining.MiningState.FINDING_SAFE_SPOT;
      } else {
         if (!PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(this.safeSpot, false);
            this.debug("正在前往安全位置: " + this.safeSpot.toShortString());
            this.pathTimeoutTicks = 0;
         } else {
            this.pathTimeoutTicks++;
            if (this.pathTimeoutTicks > 600) {
               PathManagers.get().stop();
               this.info("寻路超时，重新寻找安全位置");
               this.safeSpot = null;
               this.state = AutoMining.MiningState.FINDING_SAFE_SPOT;
               return;
            }
         }

         if (this.mc.player.blockPosition().distSqr(this.safeSpot) < 4.0) {
            PathManagers.get().stop();
            this.state = AutoMining.MiningState.CLEARING_AREA;
         }
      }
   }

   private void clearingArea() {
      if (this.safeSpot == null) {
         this.state = AutoMining.MiningState.FINDING_SAFE_SPOT;
      } else {
         if (this.clearBlocks.isEmpty()) {
            for (int dx = -1; dx <= 1; dx++) {
               for (int dy = -1; dy <= 1; dy++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     BlockPos p = this.safeSpot.offset(dx, dy, dz);
                     if (!this.mc.level.getBlockState(p).isAir()) {
                        this.clearBlocks.add(p);
                     }
                  }
               }
            }

            this.clearIndex = 0;
            this.debug("需要清理 " + this.clearBlocks.size() + " 个方块（3x3x3空间）");
         }

         if (this.clearIndex < this.clearBlocks.size()) {
            BlockPos target = this.clearBlocks.get(this.clearIndex);
            this.debug("正在挖掘: " + target.toShortString() + " (" + (this.clearIndex + 1) + "/" + this.clearBlocks.size() + ")");
            if (this.mineBlock(target)) {
               this.clearIndex++;
               this.debug("挖掘完成，进度: " + this.clearIndex + "/" + this.clearBlocks.size());
            }
         } else {
            this.clearBlocks.clear();
            this.clearIndex = 0;
            this.info("3x3x3空间清理完成，准备放置方块");
            if (this.miningMode.get() == AutoMining.MiningMode.DIAMOND) {
               if (this.findSlot(Items.CRAFTING_TABLE) != -1) {
                  this.info("进入放置工作台状态");
                  this.state = AutoMining.MiningState.PLACING_CRAFTING_TABLE;
               } else {
                  this.error("背包中没有工作台！");
                  this.toggle();
               }
            } else {
               this.info("进入放置潜影盒状态");
               this.state = AutoMining.MiningState.PLACING_SHULKER;
            }
         }
      }
   }

   private void placingCraftingTable() {
      if (this.safeSpot == null) {
         this.state = AutoMining.MiningState.FINDING_SAFE_SPOT;
      } else if (this.ensureStandingInHole()) {
         int slot = this.findSlot(Items.CRAFTING_TABLE);
         if (slot == -1) {
            this.error("背包中没有工作台！");
            this.toggle();
         } else {
            BlockPos target = this.findPlacePosition(this.safeSpot);
            if (target == null) {
               if (this.retryPlaceMove()) {
                  this.error("找不到合适的放置位置！");
                  this.toggle();
               }
            } else {
               this.placeRetryTicks = 0;
               this.placeTarget = target;
               this.placeBlockAt(target, slot);
               this.placedPos = target;
               this.debug("已到位，放置工作台到: " + target.toShortString());
               this.waitTicks(AutoMining.MiningState.CRAFTING, 10);
            }
         }
      }
   }

   private void crafting() {
      if (!(this.mc.screen instanceof CraftingScreen)) {
         this.closeScreenIfOpen(CraftingScreen.class);
         this.openContainer(this.placedPos);
         if (++this.openContainerTicks >= 400) {
            this.info("打开工作台超时，自动断开连接");
            this.disconnect("§c打开工作台超时，自动断开连接");
            this.toggle();
         }
      } else {
         this.openContainerTicks = 0;
         if (this.craftDiamondBlock()) {
            this.mc.player.closeContainer();
            this.pendingTablePos = this.placedPos;
            this.info("合成阶段结束，先放潜影盒存储");
            this.state = AutoMining.MiningState.PLACING_SHULKER;
         }
      }
   }

   private void placingShulker() {
      if (this.safeSpot == null) {
         this.state = AutoMining.MiningState.FINDING_SAFE_SPOT;
      } else if (this.ensureStandingInHole()) {
         Item targetItem = this.miningMode.get() == AutoMining.MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;
         if (this.hasFullShulkerInInventory() && !this.storingToEnder) {
            this.storingToEnder = true;
            this.info("背包有已装满的潜影盒，先放入末影箱换空盒");
            this.state = AutoMining.MiningState.PLACING_ENDER_CHEST;
         } else {
            int slot = this.findStorageBoxSlot(targetItem);
            if (slot == -1) {
               if (!this.storingToEnder) {
                  this.storingToEnder = true;
                  this.info("背包没有空潜影盒，从末影箱获取");
                  this.state = AutoMining.MiningState.PLACING_ENDER_CHEST;
               } else {
                  this.disconnectFlag = true;
                  this.disconnectMsg = "§c没有可用的空潜影盒，自动断开连接";
                  this.toggle();
               }
            } else {
               BlockPos target = this.findPlacePosition(this.safeSpot);
               if (target == null) {
                  if (this.retryPlaceMove()) {
                     this.error("找不到合适的放置位置！");
                     this.toggle();
                  }
               } else {
                  this.placeRetryTicks = 0;
                  this.placeTarget = target;
                  this.placeBlockAt(target, slot);
                  this.placedPos = target;
                  this.debug("已到位，放置潜影盒到: " + target.toShortString());
                  this.storingToEnder = false;
                  this.waitTicks(AutoMining.MiningState.STORING_ITEMS, 10);
               }
            }
         }
      }
   }

   private void storingItems() {
      if (this.placedPos == null) {
         this.state = AutoMining.MiningState.MINING;
      } else if (!(this.mc.screen instanceof ShulkerBoxScreen)) {
         this.closeScreenIfOpen(ShulkerBoxScreen.class);
         this.openContainer(this.placedPos);
         if (++this.openContainerTicks >= 400) {
            this.info("打开潜影盒超时，自动断开连接");
            this.disconnect("§c打开潜影盒超时，自动断开连接");
            this.toggle();
         }
      } else {
         this.openContainerTicks = 0;
         ShulkerBoxMenu h = (ShulkerBoxMenu)this.mc.player.containerMenu;
         Item target = this.miningMode.get() == AutoMining.MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;
         if (this.isShulkerFull(h)) {
            this.mc.player.closeContainer();
            this.info("潜影盒已满，挖掉潜影盒");
            this.minePos = this.placedPos;
            this.placedPos = null;
            this.state = AutoMining.MiningState.MINING_SHULKER;
         } else {
            int invSlot = this.findInvSlot(target);
            if (invSlot == -1) {
               this.mc.player.closeContainer();
               this.info("背包中没有可存储的" + target.getName(target.getDefaultInstance()).getString() + "，挖掉潜影盒");
               this.minePos = this.placedPos;
               this.placedPos = null;
               this.state = AutoMining.MiningState.MINING_SHULKER;
            } else {
               int screenSlot = invSlot < 9 ? invSlot + 54 : invSlot + 18;
               this.mc.gameMode.handleContainerInput(h.containerId, screenSlot, 0, ContainerInput.QUICK_MOVE, this.mc.player);
               this.waitTicks(AutoMining.MiningState.STORING_ITEMS, 5);
            }
         }
      }
   }

   private void storingInEnderChest() {
      if (this.placedPos == null) {
         this.storingToEnder = false;
         this.state = AutoMining.MiningState.MINING;
      } else if (!(this.mc.screen instanceof ContainerScreen)) {
         this.closeScreenIfOpen(ContainerScreen.class);
         this.openContainer(this.placedPos);
         if (++this.openContainerTicks >= 400) {
            this.info("打开末影箱超时，自动断开连接");
            this.disconnect("§c打开末影箱超时，自动断开连接");
            this.toggle();
         }
      } else {
         this.openContainerTicks = 0;
         ChestMenu h = (ChestMenu)this.mc.player.containerMenu;
         Item target = this.miningMode.get() == AutoMining.MiningMode.DIAMOND ? Items.DIAMOND_BLOCK : Items.ANCIENT_DEBRIS;
         int fullBoxSlot = this.findFullTargetBoxSlot(target);
         if (fullBoxSlot != -1) {
            int emptyEcSlot = this.findEmptyContainerSlot(h, 0, 26);
            if (emptyEcSlot != -1) {
               int screenSlot = fullBoxSlot < 9 ? fullBoxSlot + 54 : fullBoxSlot + 18;
               this.mc.gameMode.handleContainerInput(h.containerId, screenSlot, 0, ContainerInput.PICKUP, this.mc.player);
               this.mc.gameMode.handleContainerInput(h.containerId, emptyEcSlot, 0, ContainerInput.PICKUP, this.mc.player);
               this.debug("已将装满" + target.getName(target.getDefaultInstance()).getString() + "的潜影盒放入末影箱槽位 " + emptyEcSlot);
               this.waitTicks(AutoMining.MiningState.STORING_IN_ENDER_CHEST, 4);
            } else {
               int emptyBoxInEc = this.findEmptyShulkerInContainer(h);
               if (emptyBoxInEc != -1) {
                  int screenSlot = fullBoxSlot < 9 ? fullBoxSlot + 54 : fullBoxSlot + 18;
                  this.mc.gameMode.handleContainerInput(h.containerId, screenSlot, 0, ContainerInput.PICKUP, this.mc.player);
                  this.mc.gameMode.handleContainerInput(h.containerId, emptyBoxInEc, 0, ContainerInput.PICKUP, this.mc.player);
                  this.debug("末影箱已满，与槽位 " + emptyBoxInEc + " 的空潜影盒交换");
                  this.waitTicks(AutoMining.MiningState.STORING_IN_ENDER_CHEST, 4);
               } else {
                  this.disconnectFlag = true;
                  this.disconnectMsg = "§c末影箱已满且没有可交换的潜影盒，自动断开连接";
                  this.toggle();
               }
            }
         } else {
            int boxSlot = this.findTakableShulkerInContainer(h, target);
            if (boxSlot != -1) {
               if (this.hasEmptyInventorySlot()) {
                  this.mc.gameMode.handleContainerInput(h.containerId, boxSlot, 0, ContainerInput.QUICK_MOVE, this.mc.player);
                  this.debug("已从末影箱取出潜影盒，继续放置");
               } else if (!this.takeShulkerWithTrade(h, boxSlot, target)) {
                  this.disconnectFlag = true;
                  this.disconnectMsg = "§c背包已满且没有可交换的" + target.getName(target.getDefaultInstance()).getString() + "，自动断开连接";
                  this.toggle();
                  return;
               }

               this.mc.player.closeContainer();
               this.storingToEnder = false;
               this.state = AutoMining.MiningState.MINING_ENDER_CHEST;
            } else {
               this.disconnectFlag = true;
               this.disconnectMsg = "§c末影箱中没有可用的潜影盒，自动断开连接";
               this.toggle();
            }
         }
      }
   }

   private void miningShulker() {
      if (this.minePos == null) {
         this.state = AutoMining.MiningState.MINING;
      } else {
         if (this.mineBlock(this.minePos)) {
            this.info("潜影盒已挖掉，准备拾取");
            this.minePos = null;
            if (this.miningMode.get() == AutoMining.MiningMode.DIAMOND && this.pendingTablePos != null) {
               this.pendingMiningTable = true;
            }

            this.startPickup(AutoMining.PickupTarget.SHULKER_BOX);
            this.state = AutoMining.MiningState.PICKING_UP_ITEM;
         }
      }
   }

   private void miningCraftingTable() {
      if (this.placedPos == null) {
         this.state = AutoMining.MiningState.MINING;
      } else {
         if (this.mineBlock(this.placedPos)) {
            this.info("工作台已挖掉，准备拾取");
            this.placedPos = null;
            this.startPickup(AutoMining.PickupTarget.CRAFTING_TABLE);
            this.state = AutoMining.MiningState.PICKING_UP_ITEM;
         }
      }
   }

   private void miningEnderChest() {
      if (this.placedPos == null) {
         this.storingToEnder = false;
         this.state = AutoMining.MiningState.MINING;
      } else {
         if (this.mineBlockWithSilkTouch(this.placedPos)) {
            this.info("末影箱已挖掉，准备拾取");
            this.placedPos = null;
            if (this.miningMode.get() == AutoMining.MiningMode.DIAMOND && this.pendingTablePos != null) {
               this.pendingMiningTable = true;
            }

            this.startPickup(AutoMining.PickupTarget.ENDER_CHEST);
            this.state = AutoMining.MiningState.PICKING_UP_ITEM;
         }
      }
   }

   private void placingEnderChest() {
      if (this.safeSpot == null) {
         this.storingToEnder = false;
         this.state = AutoMining.MiningState.FINDING_SAFE_SPOT;
      } else if (this.ensureStandingInHole()) {
         int slot = this.findSlot(Items.ENDER_CHEST);
         if (slot == -1) {
            this.error("背包中没有末影箱！");
            this.toggle();
         } else {
            BlockPos target = this.findPlacePosition(this.safeSpot);
            if (target == null) {
               if (this.retryPlaceMove()) {
                  this.error("找不到合适的放置位置！");
                  this.toggle();
               }
            } else {
               this.placeRetryTicks = 0;
               this.placeTarget = target;
               this.placeBlockAt(target, slot);
               this.placedPos = target;
               this.debug("已到位，放置末影箱到: " + target.toShortString());
               this.waitTicks(AutoMining.MiningState.STORING_IN_ENDER_CHEST, 10);
            }
         }
      }
   }

   private void startPickup(AutoMining.PickupTarget target) {
      this.pickupTargetType = target;
      this.pickupTimeoutTicks = 200;
      this.pickupPathTicks = 0;
      this.pickupBaseCount = this.countTargetInInventory(target);
   }

   private int countTargetInInventory(AutoMining.PickupTarget target) {
      int count = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (this.pickupItemMatches(s.getItem(), target)) {
            count += s.getCount();
         }
      }

      return count;
   }

   private boolean pickupItemMatches(Item item, AutoMining.PickupTarget target) {
      return switch (target) {
         case SHULKER_BOX -> isShulkerBoxItem(item);
         case CRAFTING_TABLE -> item == Items.CRAFTING_TABLE;
         case ENDER_CHEST -> item == Items.ENDER_CHEST;
      };
   }

   private void pickingUpItem() {
      if (this.pickupTargetType == null) {
         this.state = AutoMining.MiningState.MINING;
      } else if (this.countTargetInInventory(this.pickupTargetType) > this.pickupBaseCount) {
         AutoMining.PickupTarget done = this.pickupTargetType;
         this.completePickup(done);
      } else {
         PathManagers.get().pickupItems(stack -> this.pickupItemMatches(stack.getItem(), this.pickupTargetType));
         this.pickupTimeoutTicks--;
         boolean wasShulker = this.pickupTargetType == AutoMining.PickupTarget.SHULKER_BOX;
         switch (PickupTimeoutLogic.decide(wasShulker, this.pickupTimeoutTicks)) {
            case WAIT:
               return;
            case RETRY:
               this.info("拾取超时，重新开始挖掘");
               PathManagers.get().stop();
               this.pickupTargetType = null;
               if (this.miningMode.get() == AutoMining.MiningMode.DIAMOND && this.pendingTablePos != null) {
                  this.placedPos = this.pendingTablePos;
                  this.pendingTablePos = null;
                  this.pendingMiningTable = false;
                  this.info("拾取超时，先挖掉工作台");
                  this.state = AutoMining.MiningState.MINING_CRAFTING_TABLE;
               } else {
                  this.pendingMiningTable = false;
                  this.pendingTablePos = null;
                  this.state = AutoMining.MiningState.MINING;
               }

               return;
            case DISCONNECT:
               this.info("拾取潜影盒超时，自动断开连接");
               PathManagers.get().stop();
               this.pickupTargetType = null;
               this.pendingMiningTable = false;
               this.pendingTablePos = null;
               this.disconnect("§c拾取潜影盒超时，自动断开连接");
               return;
         }
      }
   }

   private void completePickup(AutoMining.PickupTarget done) {
      PathManagers.get().stop();
      this.info("拾取完成");
      this.pickupTargetType = null;
      this.pickupPathTicks = 0;
      this.pickupBaseCount = 0;
      switch (PickupNextLogic.decide(PickupNextLogic.PickupKind.valueOf(done.name()), this.hasFullShulkerInInventory(), this.pendingMiningTable)) {
         case PLACE_ENDER_CHEST:
            this.info("背包有满盒，先放置末影箱换空盒");
            this.state = AutoMining.MiningState.PLACING_ENDER_CHEST;
            break;
         case MINE_CRAFTING_TABLE:
            this.pendingMiningTable = false;
            this.placedPos = this.pendingTablePos;
            this.pendingTablePos = null;
            this.info("拾取完成，挖掉工作台");
            this.state = AutoMining.MiningState.MINING_CRAFTING_TABLE;
            break;
         case MINING:
            this.pendingMiningTable = false;
            this.pendingTablePos = null;
            this.state = AutoMining.MiningState.MINING;
      }
   }

   private void waiting() {
      if (this.stateWaitTicks > 0) {
         this.stateWaitTicks--;
      } else {
         this.state = this.previousState;
      }
   }

   private void rotateWaitFallthrough() {
      this.state = this.previousState != AutoMining.MiningState.IDLE ? this.previousState : AutoMining.MiningState.MINING;
   }

   private void escapingDeepDark() {
      if (this.escapeTarget == null) {
         this.escapeTarget = this.computeEscapeTargetPos();
         if (this.escapeTarget == null) {
            this.error("无法计算逃离方向，请手动离开深暗之域");
            this.state = AutoMining.MiningState.MINING;
         } else {
            PathManagers.get().moveTo(this.escapeTarget, false);
            this.info("正在逃离深暗之域: " + this.escapeTarget.toShortString());
         }
      } else {
         if (!this.isDeepDark(this.mc.player.blockPosition()) && this.mc.player.blockPosition().distSqr(this.escapeTarget) < 100.0) {
            PathManagers.get().stop();
            this.info("已逃离深暗之域，继续挖掘");
            this.escapeTarget = null;
            this.state = AutoMining.MiningState.MINING;
         }
      }
   }

   private BlockPos computeEscapeTargetPos() {
      BlockPos p = this.mc.player.blockPosition();
      int[] deepX = new int[81];
      int[] deepZ = new int[81];
      int count = 0;

      for (int ox = -64; ox <= 64; ox += 16) {
         for (int oz = -64; oz <= 64; oz += 16) {
            if (this.isDeepDark(p.offset(ox, 0, oz))) {
               deepX[count] = p.getX() + ox;
               deepZ[count] = p.getZ() + oz;
               count++;
            }
         }
      }

      int[] target = computeEscapeTarget(p.getX(), p.getY(), p.getZ(), deepX, deepZ, count);
      return target == null ? null : new BlockPos(target[0], target[1], target[2]);
   }

   public static int[] computeEscapeTarget(int playerX, int playerY, int playerZ, int[] deepX, int[] deepZ, int count) {
      if (count <= 0) {
         return null;
      }

      long sumX = 0L;
      long sumZ = 0L;

      for (int i = 0; i < count; i++) {
         sumX += deepX[i];
         sumZ += deepZ[i];
      }

      int avgX = (int)(sumX / count);
      int avgZ = (int)(sumZ / count);
      int dx = playerX - avgX;
      int dz = playerZ - avgZ;
      double dist = Math.sqrt((double)dx * dx + (double)dz * dz);
      if (dist < 1.0) {
         dx = 1;
         dz = 0;
         dist = 1.0;
      }

      int tx = playerX + (int)(dx / dist * 128.0);
      int tz = playerZ + (int)(dz / dist * 128.0);
      int ty = Math.max(playerY, 0);
      return new int[]{tx, ty, tz};
   }

   private void startMining() {
      switch ((AutoMining.MiningMode)this.miningMode.get()) {
         case DIAMOND:
            this.applyYRange(6, 256, "钻石挖掘");
            PathManagers.get().mine(Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);
            break;
         case ANCIENT_DEBRIS:
            int[] range = debrisYRange(this.debrisYRange.get());
            this.applyYRange(range[0], range[1], "残骸挖掘");
            PathManagers.get().mine(Blocks.ANCIENT_DEBRIS);
      }
   }

   private void applyYRange(int minY, int maxY, String label) {
      PathManagers.get().setMiningYRange(minY, maxY);
      if (isYRangeChanged(this.appliedYRange, minY, maxY)) {
         this.appliedYRange = minY + "~" + maxY;
         this.info("Y范围已切换：" + label + "（" + minY + "~" + maxY + "）");
      }
   }

   public static boolean isYRangeChanged(String appliedKey, int minY, int maxY) {
      return !(minY + "~" + maxY).equals(appliedKey);
   }

   public static int[] debrisYRange(boolean limited) {
      return limited ? new int[]{8, 22} : new int[]{6, 256};
   }

   private boolean mineBlock(BlockPos pos) {
      return this.mineBlockWithTool(pos, this.findBestToolSlot(pos));
   }

   private boolean mineBlockWithSilkTouch(BlockPos pos) {
      boolean hasSilk = this.findSilkTouchPickaxeSlot() != -1;
      AutoMining.ToolStrategy s = pickaxeStrategy(false, true, hasSilk);
      int toolSlot = s == AutoMining.ToolStrategy.SILK_TOUCH ? this.findSilkTouchPickaxeSlot() : this.findBestToolSlot(pos);
      return this.mineBlockWithTool(pos, toolSlot);
   }

   private boolean mineBlockWithTool(BlockPos pos, int toolSlot) {
      if (this.mc.level.getBlockState(pos).isAir()) {
         return true;
      }

      if (this.mc.level.getBlockState(pos).getDestroySpeed(this.mc.level, pos) < 0.0F) {
         this.debug("方块不可挖掘: " + pos.toShortString());
         return true;
      }

      if (!(this.mc.player.blockPosition().distSqr(pos) > 25.0)) {
         if (toolSlot != -1 && toolSlot != this.mc.player.getInventory().getSelectedSlot()) {
            if (toolSlot > 8) {
               InvUtils.move().from(toolSlot).toHotbar(this.mc.player.getInventory().getSelectedSlot());
            } else {
               InvUtils.swap(toolSlot, false);
               this.mc.player.connection.send(new ServerboundSetCarriedItemPacket(toolSlot));
            }
         }

         int faceIdx = FacingLogic.bestFaceIndex(
            this.mc.player.getEyePosition().x,
            this.mc.player.getEyePosition().y,
            this.mc.player.getEyePosition().z,
            pos.getX() + 0.5,
            pos.getY() + 0.5,
            pos.getZ() + 0.5
         );
         Direction face = Direction.values()[faceIdx];
         this.mc.player.swing(InteractionHand.MAIN_HAND);
         this.mc.gameMode.continueDestroyBlock(pos, face);
         return this.mc.level.getBlockState(pos).isAir();
      } else {
         if (this.minePos == null || !this.minePos.equals(pos)) {
            this.minePos = pos;
            PathManagers.get().moveTo(pos, false);
            this.debug("距离方块太远，开始寻路: " + pos.toShortString());
         }

         return false;
      }
   }

   private void placeBlockAt(BlockPos target, int invSlot) {
      if (invSlot > 8) {
         InvUtils.move().from(invSlot).toHotbar(this.mc.player.getInventory().getSelectedSlot());
      } else {
         InvUtils.swap(invSlot, false);
         this.mc.player.connection.send(new ServerboundSetCarriedItemPacket(invSlot));
      }

      BlockPos below = target.below();
      if (this.placeRotate.get()) {
         InteractionUtils.interactBlockSafely(below, Direction.UP);
      } else {
         if (this.mc.player == null || this.mc.level == null) {
            return;
         }

         BlockHitResult hit = new BlockHitResult(new Vec3(below.getX() + 0.5, below.getY() + 1.0, below.getZ() + 0.5), Direction.UP, below, false);
         this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit);
      }
   }

   private void closeScreenIfOpen(Class<?> target) {
      if (this.mc.screen != null && !target.isInstance(this.mc.screen)) {
         this.mc.player.closeContainer();
      }
   }

   public static boolean isOpenContainerTimeout(int waitedTicks) {
      return waitedTicks >= 400;
   }

   private void openContainer(BlockPos pos) {
      if (pos != null && this.mc.screen == null) {
         if (this.mc.player.blockPosition().distSqr(pos) > 9.0) {
            PathManagers.get().moveTo(pos, false);
         } else {
            int faceIdx = FacingLogic.bestFaceIndex(
               this.mc.player.getEyePosition().x,
               this.mc.player.getEyePosition().y,
               this.mc.player.getEyePosition().z,
               pos.getX() + 0.5,
               pos.getY() + 0.5,
               pos.getZ() + 0.5
            );
            Direction face = Direction.values()[faceIdx];
            InteractionUtils.interactBlockSafely(pos, face);
         }
      }
   }

   private boolean craftDiamondBlock() {
      if (this.craftActionTicks > 0) {
         this.craftActionTicks--;
         return false;
      }

      if (!(this.mc.screen instanceof CraftingScreen)) {
         return false;
      }

      CraftingMenu h = (CraftingMenu)this.mc.player.containerMenu;
      ItemStack out = h.getSlot(0).getItem();
      if (!out.isEmpty() && out.getItem() == Items.DIAMOND_BLOCK) {
         if (!this.hasEmptyInventorySlot()) {
            int dropDiamondSlot = this.findLargestDiamondSlot(h);
            if (dropDiamondSlot == -1) {
               this.info("背包已满且没有可丢弃的钻石，先存储现有物品");
               this.tookOutBlock = false;
               return true;
            }

            this.mc.gameMode.handleContainerInput(h.containerId, dropDiamondSlot, 0, ContainerInput.PICKUP, this.mc.player);
            this.mc.gameMode.handleContainerInput(h.containerId, -999, 0, ContainerInput.PICKUP, this.mc.player);
            this.info("背包已满，丢弃一组钻石以腾出空间");
         }

         this.mc.gameMode.handleContainerInput(h.containerId, 0, 0, ContainerInput.QUICK_MOVE, this.mc.player);
         this.tookOutBlock = true;
         this.craftActionTicks = 5;
         this.debug("取出钻石块");
         return false;
      } else {
         if (this.craftActionTicks == 0 && out.isEmpty() && this.tookOutBlock) {
            this.tookOutBlock = false;
            return true;
         }

         if (this.diamondCount(h) < 9) {
            this.debug("钻石不足9个，无法合成，先存储现有钻石块");
            this.tookOutBlock = false;
            return true;
         }

         int diamondSlot = this.findLargestDiamondSlot(h);
         if (diamondSlot == -1) {
            return false;
         }

         this.clearCraftingGrid(h);
         this.craftActionTicks = this.craftWaitDelay.get();
         this.mc.gameMode.handleContainerInput(h.containerId, diamondSlot, 0, ContainerInput.PICKUP, this.mc.player);
         this.mc.gameMode.handleContainerInput(h.containerId, -999, 0, ContainerInput.QUICK_CRAFT, this.mc.player);

         for (int i = 1; i <= 9; i++) {
            this.mc.gameMode.handleContainerInput(h.containerId, i, 1, ContainerInput.QUICK_CRAFT, this.mc.player);
         }

         this.mc.gameMode.handleContainerInput(h.containerId, -999, 2, ContainerInput.QUICK_CRAFT, this.mc.player);
         this.returnCursorStack(h);
         this.tookOutBlock = false;
         this.info("合成格已填满，等待合成结果...");
         return false;
      }
   }

   private int diamondCount(CraftingMenu h) {
      int count = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (s.getItem() == Items.DIAMOND) {
            count += s.getCount();
         }
      }

      for (int i = 1; i <= 9; i++) {
         ItemStack s = h.getSlot(i).getItem();
         if (s.getItem() == Items.DIAMOND) {
            count += s.getCount();
         }
      }

      return count;
   }

   private int findLargestDiamondSlot(CraftingMenu h) {
      int best = -1;
      int bestCount = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (s.getItem() == Items.DIAMOND && s.getCount() > bestCount) {
            bestCount = s.getCount();
            best = i;
         }
      }

      return best == -1 ? -1 : CraftingSlotMath.inventoryIndexToCraftingScreenSlot(best);
   }

   private void clearCraftingGrid(CraftingMenu h) {
      for (int i = 1; i <= 9; i++) {
         ItemStack s = h.getSlot(i).getItem();
         if (!s.isEmpty() && s.getItem() != Items.DIAMOND) {
            this.mc.gameMode.handleContainerInput(h.containerId, i, 0, ContainerInput.QUICK_MOVE, this.mc.player);
         }
      }
   }

   private void returnCursorStack(AbstractContainerMenu h) {
      if (!h.getCarried().isEmpty()) {
         for (int i = 0; i < 36; i++) {
            if (this.mc.player.getInventory().getItem(i).isEmpty()) {
               int screenSlot = i < 9 ? i + 37 : i + 1;
               this.mc.gameMode.handleContainerInput(h.containerId, screenSlot, 0, ContainerInput.PICKUP, this.mc.player);
               return;
            }
         }

         this.mc.gameMode.handleContainerInput(h.containerId, -999, 0, ContainerInput.PICKUP, this.mc.player);
      }
   }

   private void craftQuartzBlock() {
      InventoryMenu h = this.mc.player.inventoryMenu;
      ItemStack out = h.getSlot(0).getItem();
      if (!out.isEmpty() && out.getItem() == Items.QUARTZ_BLOCK) {
         this.mc.gameMode.handleContainerInput(h.containerId, 0, 0, ContainerInput.PICKUP, this.mc.player);
         this.mc.gameMode.handleContainerInput(h.containerId, -999, 0, ContainerInput.PICKUP, this.mc.player);
         this.returnCursorStackPlayer(h);
         this.info("丢弃石英块");
      } else if (this.countQuartz(h) >= 4) {
         int gridQuartz = 0;

         for (int i = 1; i <= 4; i++) {
            ItemStack s = h.getSlot(i).getItem();
            if (s.getItem() == Items.QUARTZ) {
               gridQuartz += s.getCount();
            }
         }

         if (gridQuartz > 0 && gridQuartz < 4) {
            this.debug("合成栏石英不足4个，清空合成栏");

            for (int i = 1; i <= 4; i++) {
               if (!h.getSlot(i).getItem().isEmpty()) {
                  this.mc.gameMode.handleContainerInput(h.containerId, i, 0, ContainerInput.QUICK_MOVE, this.mc.player);
                  return;
               }
            }
         } else if (gridQuartz < 4) {
            int quartzSlot = this.findQuartzScreenSlot(h);
            if (quartzSlot != -1) {
               this.mc.gameMode.handleContainerInput(h.containerId, quartzSlot, 0, ContainerInput.PICKUP, this.mc.player);
               this.mc.gameMode.handleContainerInput(h.containerId, -999, 0, ContainerInput.QUICK_CRAFT, this.mc.player);

               for (int i = 1; i <= 4; i++) {
                  this.mc.gameMode.handleContainerInput(h.containerId, i, 1, ContainerInput.QUICK_CRAFT, this.mc.player);
               }

               this.mc.gameMode.handleContainerInput(h.containerId, -999, 2, ContainerInput.QUICK_CRAFT, this.mc.player);
               if (!h.getCarried().isEmpty()) {
                  this.mc.gameMode.handleContainerInput(h.containerId, quartzSlot, 0, ContainerInput.PICKUP, this.mc.player);
               }

               this.returnCursorStackPlayer(h);
               this.debug("放入石英到合成栏");
            }
         }
      }
   }

   private int countQuartz(InventoryMenu h) {
      int count = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (s.getItem() == Items.QUARTZ) {
            count += s.getCount();
         }
      }

      for (int i = 1; i <= 4; i++) {
         ItemStack s = h.getSlot(i).getItem();
         if (s.getItem() == Items.QUARTZ) {
            count += s.getCount();
         }
      }

      return count;
   }

   private int findQuartzScreenSlot(InventoryMenu h) {
      for (int i = 9; i <= 35; i++) {
         if (h.getSlot(i).getItem().getItem() == Items.QUARTZ) {
            return i;
         }
      }

      for (int i = 36; i <= 44; i++) {
         if (h.getSlot(i).getItem().getItem() == Items.QUARTZ) {
            return i;
         }
      }

      return -1;
   }

   private void returnCursorStackPlayer(InventoryMenu h) {
      if (!h.getCarried().isEmpty()) {
         for (int i = 9; i <= 35; i++) {
            if (h.getSlot(i).getItem().isEmpty()) {
               this.mc.gameMode.handleContainerInput(h.containerId, i, 0, ContainerInput.PICKUP, this.mc.player);
               return;
            }
         }

         for (int i = 36; i <= 44; i++) {
            if (h.getSlot(i).getItem().isEmpty()) {
               this.mc.gameMode.handleContainerInput(h.containerId, i, 0, ContainerInput.PICKUP, this.mc.player);
               return;
            }
         }

         this.mc.gameMode.handleContainerInput(h.containerId, -999, 0, ContainerInput.PICKUP, this.mc.player);
      }
   }

   public static boolean isInventoryFull(int[] mainInventoryCounts) {
      for (int i = 9; i < 36; i++) {
         if (mainInventoryCounts[i] <= 0) {
            return false;
         }
      }

      return true;
   }

   private boolean isInventoryFull() {
      int[] counts = new int[36];

      for (int i = 0; i < 36; i++) {
         counts[i] = this.mc.player.getInventory().getItem(i).getCount();
      }

      return isInventoryFull(counts);
   }

   private int getFortuneLevel(ItemStack stack) {
      if (this.mc.level == null) {
         return 0;
      }

      Registry<Enchantment> reg = this.mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
      Holder<Enchantment> entry = reg.wrapAsHolder(reg.getValue(Enchantments.FORTUNE));
      return EnchantmentHelper.getItemEnchantmentLevel(entry, stack);
   }

   private int findFortunePickaxeSlot() {
      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (isPickaxe(s.getItem()) && this.getFortuneLevel(s) > 0) {
            return i;
         }
      }

      return -1;
   }

   private int findLowDurabilityPickaxe() {
      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (isPickaxe(s.getItem()) && isPickaxeDurabilityLow(s.getMaxDamage(), s.getDamageValue(), this.pickaxeThreshold.get())) {
            return i;
         }
      }

      return -1;
   }

   private boolean isPickaxeRepaired() {
      if (this.repairPickaxeSlot != -1 && this.repairPickaxeSlot < this.mc.player.getInventory().getNonEquipmentItems().size()) {
         ItemStack s = this.mc.player.getInventory().getItem(this.repairPickaxeSlot);
         return !s.isEmpty() && isPickaxe(s.getItem()) ? s.getDamageValue() == 0 : false;
      } else {
         return false;
      }
   }

   public static boolean isPickaxe(Item item) {
      return item == Items.DIAMOND_PICKAXE
         || item == Items.NETHERITE_PICKAXE
         || item == Items.IRON_PICKAXE
         || item == Items.STONE_PICKAXE
         || item == Items.WOODEN_PICKAXE
         || item == Items.GOLDEN_PICKAXE;
   }

   public static boolean isPickaxeDurabilityLow(int maxDamage, int damage, int threshold) {
      return maxDamage - damage < threshold;
   }

   public static int invSlotToCraftingScreen(int invSlot) {
      return invSlot < 9 ? invSlot + 37 : invSlot + 1;
   }

   public static int invSlotToContainerScreen(int invSlot) {
      return invSlot < 9 ? invSlot + 54 : invSlot + 18;
   }

   public static boolean canCraftDiamondBlock(int diamondCount) {
      return diamondCount >= 9;
   }

   public static boolean canCraftQuartzBlock(int quartzCount) {
      return quartzCount >= 4;
   }

   private int findEmptyShulkerSlot() {
      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (isShulkerBoxItem(s.getItem()) && isShulkerEmpty(s)) {
            return i;
         }
      }

      return -1;
   }

   private int findStorageBoxSlot(Item target) {
      int size = this.mc.player.getInventory().getNonEquipmentItems().size();
      int[] targetCounts = new int[size];
      boolean[] isEmpty = new boolean[size];
      boolean[] isAllTarget = new boolean[size];

      for (int i = 0; i < size; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (isShulkerBoxItem(s.getItem())) {
            ItemContainerContents c = s.get(DataComponents.CONTAINER);
            if (c == null) {
               isEmpty[i] = true;
            } else {
               boolean allTarget = true;
               int count = 0;

               for (ItemStack inner : c.nonEmptyItemCopyStream().toList()) {
                  if (inner.getItem() == target) {
                     count += inner.getCount();
                  } else {
                     allTarget = false;
                  }
               }

               isAllTarget[i] = allTarget;
               targetCounts[i] = count;
            }
         }
      }

      return pickStorageBox(targetCounts, isEmpty, isAllTarget);
   }

   public static int pickStorageBox(int[] targetCounts, boolean[] isEmpty, boolean[] isAllTarget) {
      int bestSlot = -1;
      int bestCount = -1;

      for (int i = 0; i < targetCounts.length; i++) {
         if (isAllTarget[i] && targetCounts[i] > bestCount) {
            bestCount = targetCounts[i];
            bestSlot = i;
         }
      }

      if (bestSlot != -1) {
         return bestSlot;
      }

      for (int i = 0; i < targetCounts.length; i++) {
         if (isEmpty[i]) {
            return i;
         }
      }

      return -1;
   }

   public static boolean isShulkerEmpty(ItemStack stack) {
      ItemContainerContents c = stack.get(DataComponents.CONTAINER);
      return c == null ? true : !c.nonEmptyItemCopyStream().toList().iterator().hasNext();
   }

   private int findSlot(Item item) {
      for (int i = 0; i < 36; i++) {
         if (this.mc.player.getInventory().getItem(i).getItem() == item) {
            return i;
         }
      }

      return -1;
   }

   private int findInvSlot(Item item) {
      return this.findSlot(item);
   }

   private boolean hasEmptyInventorySlot() {
      for (int i = 0; i < 36; i++) {
         if (this.mc.player.getInventory().getItem(i).isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private boolean isShulkerFull(ShulkerBoxMenu h) {
      int[] counts = new int[27];
      int[] maxCounts = new int[27];

      for (int i = 0; i < 27; i++) {
         ItemStack s = h.getSlot(i).getItem();
         counts[i] = s.getCount();
         maxCounts[i] = s.getMaxStackSize();
      }

      return isShulkerFull(counts, maxCounts);
   }

   public static boolean isShulkerFull(int[] stackCounts, int[] maxCounts) {
      for (int i = 0; i < 27; i++) {
         if (stackCounts[i] <= 0) {
            return false;
         }

         if (stackCounts[i] < maxCounts[i]) {
            return false;
         }
      }

      return true;
   }

   private int findFullTargetBoxSlot(Item target) {
      boolean[] fullStack = new boolean[36];
      boolean[] containsTarget = new boolean[36];

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (isShulkerBoxItem(s.getItem())) {
            ItemContainerContents c = s.get(DataComponents.CONTAINER);
            if (c != null) {
               int count = 0;
               boolean allFull = true;
               boolean hasTarget = false;

               for (ItemStack inner : c.nonEmptyItemCopyStream().toList()) {
                  count++;
                  if (inner.getCount() < inner.getMaxStackSize()) {
                     allFull = false;
                  }

                  if (inner.getItem() == target) {
                     hasTarget = true;
                  }
               }

               if (count >= 27 && allFull) {
                  fullStack[i] = true;
               }

               containsTarget[i] = hasTarget;
            }
         }
      }

      return findFullTargetBoxSlotPure(fullStack, containsTarget);
   }

   public static int findFullTargetBoxSlotPure(boolean[] fullStack, boolean[] containsTarget) {
      int len = Math.min(fullStack.length, containsTarget.length);

      for (int i = 0; i < len; i++) {
         if (fullStack[i] && containsTarget[i]) {
            return i;
         }
      }

      return -1;
   }

   public static boolean isShulkerFullStack(ItemStack stack) {
      ItemContainerContents c = stack.get(DataComponents.CONTAINER);
      if (c == null) {
         return false;
      }

      int count = 0;

      for (ItemStack inner : c.nonEmptyItemCopyStream().toList()) {
         count++;
         if (inner.getCount() < inner.getMaxStackSize()) {
            return false;
         }
      }

      return count >= 27;
   }

   private boolean hasFullShulkerInInventory() {
      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (isShulkerBoxItem(s.getItem()) && isShulkerFullStack(s)) {
            return true;
         }
      }

      return false;
   }

   private int findEmptyContainerSlot(ChestMenu h, int from, int to) {
      for (int i = from; i <= to; i++) {
         if (h.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private int findEmptyShulkerInContainer(ChestMenu h) {
      for (int i = 0; i < 27; i++) {
         ItemStack s = h.getSlot(i).getItem();
         if (isShulkerBoxItem(s.getItem()) && isShulkerEmpty(s)) {
            return i;
         }
      }

      return -1;
   }

   private int findTakableShulkerInContainer(ChestMenu h, Item target) {
      boolean[] isEmpty = new boolean[27];
      boolean[] isAllTarget = new boolean[27];
      int[] filledCounts = new int[27];

      for (int i = 0; i < 27; i++) {
         ItemStack s = h.getSlot(i).getItem();
         if (isShulkerBoxItem(s.getItem())) {
            ItemContainerContents c = s.get(DataComponents.CONTAINER);
            if (c == null) {
               isEmpty[i] = true;
            } else {
               boolean allTarget = true;
               int filled = 0;

               for (ItemStack inner : c.nonEmptyItemCopyStream().toList()) {
                  filled++;
                  if (inner.getItem() != target) {
                     allTarget = false;
                     break;
                  }
               }

               isAllTarget[i] = allTarget;
               filledCounts[i] = filled;
            }
         }
      }

      return pickTakableShulker(isEmpty, isAllTarget, filledCounts);
   }

   public static int pickTakableShulker(boolean[] isEmpty, boolean[] isAllTarget, int[] filledCounts) {
      for (int i = 0; i < isEmpty.length; i++) {
         if (isEmpty[i]) {
            return i;
         }

         if (isAllTarget[i] && filledCounts[i] < 27) {
            return i;
         }
      }

      return -1;
   }

   private boolean takeShulkerWithTrade(ChestMenu h, int ecSlot, Item target) {
      boolean[] matches = new boolean[36];

      for (int i = 0; i < 36; i++) {
         matches[i] = this.mc.player.getInventory().getItem(i).getItem() == target;
      }

      int tradeSlot = findTradeSlot(matches);
      if (tradeSlot == -1) {
         return false;
      }

      int screenSlot = tradeSlot < 9 ? tradeSlot + 54 : tradeSlot + 18;
      this.mc.gameMode.handleContainerInput(h.containerId, screenSlot, 0, ContainerInput.PICKUP, this.mc.player);
      this.mc.gameMode.handleContainerInput(h.containerId, ecSlot, 0, ContainerInput.PICKUP, this.mc.player);
      this.debug("背包已满，用" + target.getName(target.getDefaultInstance()).getString() + "交换潜影盒");
      return true;
   }

   public static int findTradeSlot(boolean[] invItemMatches) {
      for (int i = 0; i < invItemMatches.length; i++) {
         if (invItemMatches[i]) {
            return i;
         }
      }

      return -1;
   }

   public static boolean isShulkerBoxItem(Item item) {
      return item instanceof BlockItem && ((BlockItem)item).getBlock() instanceof ShulkerBoxBlock;
   }

   private BlockPos findSafeSpot() {
      BlockPos playerPos = this.mc.player.blockPosition();
      int minY = this.mc.level.dimension() == Level.NETHER ? 6 : -58;

      for (int r = 1; r <= 32; r++) {
         BlockPos best = null;
         double bestDist = Double.MAX_VALUE;

         for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
               for (int dz = -r; dz <= r; dz++) {
                  if (Math.abs(dx) >= r || Math.abs(dy) >= r || Math.abs(dz) >= r) {
                     BlockPos p = playerPos.offset(dx, dy, dz);
                     if (isSafeSpotCandidate(p.getY() - 2, minY, this.isSolid5x5x5(p))) {
                        double dist = playerPos.distSqr(p);
                        if (dist < bestDist) {
                           bestDist = dist;
                           best = p;
                        }
                     }
                  }
               }
            }
         }

         if (best != null) {
            return best;
         }
      }

      return null;
   }

   public static boolean isSafeSpotCandidate(int yMinusTwo, int minY, boolean solid5x5x5) {
      return yMinusTwo >= minY && solid5x5x5;
   }

   private boolean isSolid5x5x5(BlockPos center) {
      for (int dx = -2; dx <= 2; dx++) {
         for (int dy = -2; dy <= 2; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
               BlockState s = this.mc.level.getBlockState(center.offset(dx, dy, dz));
               Block b = s.getBlock();
               if (s.isAir()
                  || b instanceof LiquidBlock
                  || b == Blocks.LAVA
                  || b == Blocks.WATER
                  || b == Blocks.MAGMA_BLOCK
                  || b instanceof DoublePlantBlock
                  || b instanceof TallGrassBlock
                  || b instanceof FlowerBlock
                  || b instanceof GrassBlock
                  || b == Blocks.TORCH
                  || b == Blocks.WALL_TORCH
                  || b == Blocks.SNOW
                  || b == Blocks.GRAVEL
                  || s.canBeReplaced()) {
                  return false;
               }
            }
         }
      }

      return true;
   }

   private BlockPos findPlacePosition(BlockPos center) {
      BlockPos playerFeet = this.mc.player.blockPosition();
      BlockPos playerHead = playerFeet.above();

      for (int dx = -1; dx <= 1; dx++) {
         for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
               BlockPos p = center.offset(dx, dy, dz);
               if (isPlaceableSlot(this.canPlaceAt(p), p.equals(playerFeet) || p.equals(playerHead))) {
                  return p;
               }
            }
         }
      }

      for (int dx = -1; dx <= 1; dx++) {
         for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
               BlockPos p = playerFeet.offset(dx, dy, dz);
               if (isPlaceableSlot(this.canPlaceAt(p), p.equals(playerFeet) || p.equals(playerHead))) {
                  return p;
               }
            }
         }
      }

      return null;
   }

   public static boolean isPlaceableSlot(boolean placeable, boolean isBlockedByPlayer) {
      return placeable && !isBlockedByPlayer;
   }

   private boolean ensureStandingInHole() {
      if (this.safeSpot == null) {
         return false;
      }

      BlockPos standPos = this.safeSpot.offset(0, -1, 0);
      if (this.mc.player.blockPosition().distSqr(standPos) <= 2.25) {
         return true;
      }

      if (!PathManagers.get().isPathing() || !standPos.equals(this.standingTarget)) {
         this.standingTarget = standPos;
         PathManagers.get().moveTo(standPos, false);
         this.info("返回放置位置: " + standPos.toShortString());
      }

      return false;
   }

   private boolean retryPlaceMove() {
      if (this.placeRetryTicks <= 0) {
         this.placeRetryTicks = 40;
         BlockPos p = this.mc.player.blockPosition().offset(1, 0, 0);
         PathManagers.get().moveTo(p, false);
         this.info("放置位置被占用，挪开一格后重试");
         return false;
      } else {
         this.placeRetryTicks--;
         return this.placeRetryTicks <= 0;
      }
   }

   public static boolean canPlaceOn(boolean targetIsAir, boolean belowIsAir, boolean belowFluidEmpty) {
      return targetIsAir && !belowIsAir && belowFluidEmpty;
   }

   private boolean canPlaceAt(BlockPos p) {
      BlockState target = this.mc.level.getBlockState(p);
      BlockState below = this.mc.level.getBlockState(p.below());
      return canPlaceOn(target.isAir(), below.isAir(), below.getFluidState().isEmpty());
   }

   private boolean isDeepDark(BlockPos pos) {
      ResourceKey<Biome> key = this.mc.level.getBiome(pos).unwrapKey().orElse(null);
      return key != null && key.equals(ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("minecraft", "deep_dark")));
   }

   private void waitTicks(AutoMining.MiningState backTo, int ticks) {
      this.previousState = backTo;
      this.stateWaitTicks = ticks;
      this.state = AutoMining.MiningState.WAITING;
   }

   private void debug(String msg) {
      if (this.debugOutput.get()) {
         this.info(msg);
      }
   }

   private void disconnect(String msg) {
      if (this.mc.player != null && this.mc.player.connection != null) {
         this.mc.player.connection.getConnection().disconnect(Component.literal(msg));
      }
   }

   public static String firstMissingStartupItem(boolean hasFortunePick, boolean hasEnderChest, boolean hasCraftingTable, boolean hasSilkPick) {
      if (!hasFortunePick) {
         return "时运镐";
      } else if (!hasEnderChest) {
         return "末影箱";
      } else if (!hasCraftingTable) {
         return "工作台";
      } else {
         return !hasSilkPick ? "精准采集镐" : null;
      }
   }

   private int findBestToolSlot(BlockPos target) {
      BlockState bs = this.mc.level.getBlockState(target);
      int fortuneSlot = -1;
      int bestEffSlot = -1;
      float bestEff = 1.0F;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (!s.isEmpty()) {
            if (isPickaxe(s.getItem()) && this.getFortuneLevel(s) > 0 && fortuneSlot == -1) {
               fortuneSlot = i;
            }

            float speed = s.getDestroySpeed(bs);
            if (speed > bestEff) {
               bestEff = speed;
               bestEffSlot = i;
            }
         }
      }

      return fortuneSlot != -1 ? fortuneSlot : bestEffSlot;
   }

   public static AutoMining.ToolStrategy pickaxeStrategy(boolean miningOre, boolean enderChest, boolean hasSilkPickaxe) {
      if (enderChest) {
         return hasSilkPickaxe ? AutoMining.ToolStrategy.SILK_TOUCH : AutoMining.ToolStrategy.FORTUNE;
      } else {
         return miningOre ? AutoMining.ToolStrategy.FORTUNE : AutoMining.ToolStrategy.ANY;
      }
   }

   private int findSilkTouchPickaxeSlot() {
      if (this.mc.level == null) {
         return -1;
      }

      Registry<Enchantment> reg = this.mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
      Holder<Enchantment> entry = reg.wrapAsHolder(reg.getValue(Enchantments.SILK_TOUCH));

      for (int i = 0; i < 36; i++) {
         ItemStack st = this.mc.player.getInventory().getItem(i);
         if (!st.isEmpty() && isPickaxe(st.getItem()) && EnchantmentHelper.getItemEnchantmentLevel(entry, st) > 0) {
            return i;
         }
      }

      return -1;
   }

   public enum MiningMode {
      DIAMOND("钻石（主世界）"),
      ANCIENT_DEBRIS("远古残骸（下界）");

      private final String label;

      MiningMode(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }

   public enum MiningState {
      IDLE,
      MINING,
      REPAIRING_PICKAXE,
      INVENTORY_FULL,
      FINDING_SAFE_SPOT,
      PATHING_TO_SAFE_SPOT,
      CLEARING_AREA,
      PLACING_CRAFTING_TABLE,
      CRAFTING,
      PLACING_SHULKER,
      STORING_ITEMS,
      STORING_IN_ENDER_CHEST,
      MINING_SHULKER,
      MINING_CRAFTING_TABLE,
      MINING_ENDER_CHEST,
      PLACING_ENDER_CHEST,
      PICKING_UP_ITEM,
      WAITING,
      PLACE_ROTATE_WAIT,
      PLACE_SNAPBACK_WAIT,
      OPEN_ROTATE_WAIT,
      OPEN_SNAPBACK_WAIT,
      ESCAPING_DEEP_DARK;
   }

   public enum PickupTarget {
      SHULKER_BOX,
      CRAFTING_TABLE,
      ENDER_CHEST;
   }

   public enum ToolStrategy {
      FORTUNE,
      SILK_TOUCH,
      ANY;
   }
}

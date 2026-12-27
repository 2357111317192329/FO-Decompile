package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoodType;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.NearestBoxLogic;
import com.fo.addon.utils.NukerMoveLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.OpenBoxRetryLogic;
import com.fo.addon.utils.StandSpotLogic;
import com.fo.addon.utils.StoreOpenLogic;
import com.fo.addon.utils.StoreSlotLogic;
import com.fo.addon.utils.SupplyFingerprintLogic;
import com.fo.addon.utils.TrashDefaults;
import com.fo.addon.utils.TrashLinkConfig;
import com.fo.addon.utils.TrashLinkSettings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class AutoMineSand extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgSupply = this.settings.createGroup("FO补给盒");
   private final SettingGroup sgStore = this.settings.createGroup("存沙");
   private final SettingGroup sgAutoTrash = this.settings.createGroup("自动扔垃圾");
   private final Setting<Integer> searchRadius = this.sgGeneral
      .add(new Builder().name("搜索半径").description("搜索沙子/潜影盒的半径").defaultValue(32).min(4).max(200).sliderMin(8).sliderMax(64).build());
   private final Setting<Boolean> autoKillAura = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("联动杀戮光环")
            .description("开启自动挖沙时同步开启 FO 杀戮光环，\n关闭时同步关闭（成对联动）")
            .defaultValue(true)
            .build()
      );
   private final Setting<Integer> delay = this.sgGeneral
      .add(new Builder().name("操作延迟").description("状态机 tick 间隔").defaultValue(5).min(0).max(40).sliderMin(0).sliderMax(20).build());
   private final Setting<Boolean> nukerMode = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("核爆挖掘(Nuker)")
            .description("开启后范围极速挖沙，关闭则用 Baritone 寻路挖")
            .defaultValue(false)
            .build()
      );
   private final Setting<Integer> nukerRange = this.sgGeneral
      .add(new Builder().name("核爆范围").description("Nuker 模式下最大挖掘半径").defaultValue(4).min(1).max(6).sliderMin(1).sliderMax(6).build());
   private final Setting<Integer> nukerMaxInstaMine = this.sgGeneral
      .add(new Builder().name("核爆发包上限").description("每 tick 最多连续发包次数（默认 30，防服务器踢出）").defaultValue(30).min(1).max(60).sliderMin(1).sliderMax(60).build());
   private final Setting<Integer> nukerMinDy = this.sgGeneral
      .add(new Builder().name("核爆纵向下限").description("Nuker 模式下相对玩家脚下可挖的最低层数").defaultValue(-6).min(-6).max(6).sliderMin(-6).sliderMax(6).build());
   private final Setting<Integer> nukerMaxDy = this.sgGeneral
      .add(new Builder().name("核爆纵向上限").description("Nuker 模式下相对玩家脚下可挖的最高层数").defaultValue(6).min(-6).max(6).sliderMin(-6).sliderMax(6).build());
   private final Setting<Boolean> nukerRotate = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("核爆自动转头")
            .description("Nuker 模式下自动转头看向目标方块（默认不转头，更防踢）")
            .defaultValue(false)
            .build()
      );
   private final Setting<String> supplyBoxName = this.sgSupply
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder().name("补给盒关键词").description("潜影盒命名包含此关键词即识别为 FO 补给盒").defaultValue("FO补给").build()
      );
   private final Setting<Integer> shovelMinDurability = this.sgSupply
      .add(new Builder().name("铲子最低耐久").description("耐久低于此值自动换新铲").defaultValue(10).min(1).max(100).sliderMin(1).sliderMax(100).build());
   private final Setting<FoodType> foodType = this.sgSupply
      .add(
         ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                     .name("补给食物种类"))
                  .description("背包该食物为 0 时从补给盒补一整组（64 个）；四选一"))
               .defaultValue(FoodType.GOLDEN_CARROT))
            .build()
      );
   private final Setting<Integer> totemTarget = this.sgSupply
      .add(new Builder().name("图腾目标数量").description("从补给盒补到多少个").defaultValue(3).min(1).max(10).sliderMin(1).sliderMax(10).build());
   private final Setting<Boolean> autoStore = this.sgStore
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("自动存沙").description("背包满自动存到附近潜影盒").defaultValue(true).build());
   private final Setting<Integer> storeEmptySlots = this.sgStore
      .add(new Builder().name("背包空槽阈值").description("空槽位少于此值触发存沙").defaultValue(2).min(0).max(9).sliderMin(0).sliderMax(9).build());
   private final Setting<SettingColor> supplyBoxColor = this.sgStore
      .add(
         new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
            .name("补给盒高亮颜色")
            .description("FO补给盒的高亮框颜色")
            .defaultValue(new SettingColor(0, 255, 0, 77))
            .build()
      );
   private final Setting<SettingColor> storeBoxColor = this.sgStore
      .add(
         new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
            .name("存沙盒高亮颜色")
            .description("存沙潜影盒的高亮框颜色")
            .defaultValue(new SettingColor(255, 255, 0, 77))
            .build()
      );
   private final Setting<Boolean> highlightBoxes = this.sgStore
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("高亮潜影盒").description("在世界中高亮补给盒和存沙盒").defaultValue(true).build());
   private final Setting<Boolean> autoTrash = this.sgAutoTrash
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("启用自动扔垃圾")
            .description("联动开启 FO 自动扔垃圾，\n使用下方配置的模式与白/黑名单；\n关闭时不影响 AutoTrash 模块自身状态.")
            .defaultValue(false)
            .build()
      );
   private final TrashLinkSettings trashLinkSettings = new TrashLinkSettings(this.sgAutoTrash, TrashDefaults.toItems(Items.SAND), this.autoTrash::get);
   private AutoMineSand.State state = AutoMineSand.State.MINING;
   private boolean linkedTrash = false;
   private int tickTimer = 0;
   private int shulkerWaitTimer = 0;
   private boolean waitingShulkerOpen = false;
   private boolean justClosed = false;
   private BlockPos initScanStand = null;
   private BlockPos initScanStandBox = null;
   private int openFailCount = 0;
   private BlockPos storeBoxPos = null;
   private final Set<BlockPos> fullStoreBoxes = new HashSet<>();
   private BlockPos nukerTarget = null;
   private List<int[]> nukerOffsets = null;
   private double nukerOffsetsRange = -1.0;
   private int storeTickCounter = 0;
   private int storeStuckSlot = -1;
   private int storeStuckTicks = 0;
   private int supplyStuckSlot = -1;
   private BlockPos supplyBoxPos = null;
   private BlockPos storeGoal = null;
   private boolean storeGoalIgnoreY = false;
   private BlockPos supplyGoal = null;
   private boolean supplyGoalIgnoreY = false;
   private final List<BlockPos> initScanBoxes = new ArrayList<>();
   private int initScanIndex = 0;
   private final Set<BlockPos> nameSyncedBoxes = new HashSet<>();
   private final Set<BlockPos> unopenableBoxes = new HashSet<>();
   private int openRetryCount = 0;
   private final Set<BlockPos> supplyLikeBoxes = new HashSet<>();
   private AutoMineSand.SupplyJob supplyJob = AutoMineSand.SupplyJob.NONE;
   private int supplyPhase = 0;
   private int supplyWaitTick = 0;
   private static final List<Item> SHOVELS = Arrays.asList(
      Items.NETHERITE_SHOVEL, Items.DIAMOND_SHOVEL, Items.IRON_SHOVEL, Items.STONE_SHOVEL, Items.WOODEN_SHOVEL
   );

   public AutoMineSand() {
      super(AddonTemplate.CATEGORY, "FO 自动挖沙", "自动寻路挖沙 + FO补给盒自动补铲/食物/图腾 + 存沙");
   }

   @Override
   public void onActivate() {
      if (!BaritoneUtils.IS_AVAILABLE) {
         this.error("Baritone 不可用！");
         this.toggle();
      } else {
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

         this.state = AutoMineSand.State.INIT_SCAN;
         this.tickTimer = 0;
         this.shulkerWaitTimer = 0;
         this.waitingShulkerOpen = false;
         this.justClosed = false;
         this.initScanStand = null;
         this.initScanStandBox = null;
         this.storeBoxPos = null;
         this.supplyBoxPos = null;
         this.fullStoreBoxes.clear();
         this.storeTickCounter = 0;
         this.storeStuckSlot = -1;
         this.storeStuckTicks = 0;
         this.supplyStuckSlot = -1;
         this.initScanBoxes.clear();
         this.initScanIndex = 0;
         this.nameSyncedBoxes.clear();
         this.unopenableBoxes.clear();
         this.supplyLikeBoxes.clear();
         this.supplyJob = AutoMineSand.SupplyJob.NONE;
         this.supplyPhase = 0;
         this.supplyWaitTick = 0;
         this.openRetryCount = 0;
         this.nukerTarget = null;
         PathManagers.get().protectShulkerBoxes(true);
         this.collectNearbyShulkers(this.initScanBoxes);
         if (this.initScanBoxes.isEmpty()) {
            this.error("附近 32 格内没有潜影盒，模块停止");
            this.toggle();
         } else {
            this.info("FO 自动挖沙启动：正在扫描附近 " + this.initScanBoxes.size() + " 个潜影盒...");
         }
      }
   }

   @Override
   public void onDeactivate() {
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
      PathManagers.get().protectShulkerBoxes(false);
      this.nukerTarget = null;
      this.info("FO 自动挖沙已停止");
   }

   @EventHandler
   private void onTick(Pre event) {
      if (this.mc.player != null && this.mc.level != null) {
         if (!this.mc.player.isUsingItem()) {
            boolean inShulker = this.mc.screen instanceof ShulkerBoxScreen;
            boolean fastState = this.state == AutoMineSand.State.INIT_SCAN
               || this.state == AutoMineSand.State.GOING_SUPPLY
               || this.state == AutoMineSand.State.OPEN_SUPPLY
               || this.state == AutoMineSand.State.GOING_STORE
               || this.state == AutoMineSand.State.OPEN_STORE;
            if (!inShulker && !fastState && this.tickTimer > 0) {
               this.tickTimer--;
            } else {
               switch (this.state) {
                  case MINING:
                     this.tickMining();
                     break;
                  case INIT_SCAN:
                     this.tickInitScan();
                     break;
                  case GOING_SUPPLY:
                     this.tickGoingSupply();
                     break;
                  case OPEN_SUPPLY:
                     this.tickOpenSupply();
                     break;
                  case GOING_STORE:
                     this.tickGoingStore();
                     break;
                  case OPEN_STORE:
                     this.tickOpenStore();
               }

               if (!inShulker && !fastState) {
                  this.tickTimer = this.delay.get();
               }
            }
         }
      }
   }

   private void collectNearbyShulkers(List<BlockPos> out) {
      BlockPos c = this.mc.player.blockPosition();
      int r = this.searchRadius.get();

      for (int x = -r; x <= r; x++) {
         for (int y = -r; y <= r; y++) {
            for (int z = -r; z <= r; z++) {
               BlockPos p = c.offset(x, y, z);
               if (this.mc.level.getBlockState(p).getBlock() instanceof ShulkerBoxBlock) {
                  out.add(p.immutable());
               }
            }
         }
      }
   }

   private void tickInitScan() {
      if (this.mc.screen instanceof ShulkerBoxScreen) {
         this.shulkerWaitTimer++;
         if (this.shulkerWaitTimer >= 3) {
            if (this.containsFingerprintShovel(this.mc.player.containerMenu) && this.initScanIndex < this.initScanBoxes.size()) {
               this.supplyLikeBoxes.add(this.initScanBoxes.get(this.initScanIndex).immutable());
            }

            this.closeScreen();
            if (this.initScanIndex < this.initScanBoxes.size()) {
               this.nameSyncedBoxes.add(this.initScanBoxes.get(this.initScanIndex).immutable());
            }

            this.initScanIndex++;
            this.shulkerWaitTimer = 0;
            this.justClosed = true;
            this.openFailCount = 0;
         }
      } else if (this.justClosed) {
         this.justClosed = false;
      } else if (this.waitingShulkerOpen) {
         this.shulkerWaitTimer++;
         if (this.shulkerWaitTimer >= 5) {
            this.waitingShulkerOpen = false;
            this.shulkerWaitTimer = 0;
         }
      } else if (this.initScanIndex >= this.initScanBoxes.size()) {
         this.finishInitScan();
      } else {
         BlockPos box = this.initScanBoxes.get(this.initScanIndex);
         if (!box.equals(this.initScanStandBox)) {
            this.initScanStand = this.findStandSpot(box);
            this.initScanStandBox = box;
         }

         boolean atStand = this.initScanStand != null
            ? this.mc.player.distanceToSqr(this.initScanStand.getX() + 0.5, this.initScanStand.getY() + 0.5, this.initScanStand.getZ() + 0.5) <= 1.0
            : this.mc.player.blockPosition().closerThan(box, 3.0);
         switch (OpenBoxRetryLogic.decide(atStand, this.openFailCount, 3)) {
            case TRY_OPEN:
               this.openShulker(box);
               this.shulkerWaitTimer = 0;
               this.waitingShulkerOpen = true;
               this.openFailCount++;
               break;
            case SKIP_BOX:
               this.info("打不开潜影盒，跳过该盒继续扫描");
               this.openFailCount = 0;
               this.initScanIndex++;
               break;
            case MOVE_TO:
               if (!PathManagers.get().isPathing()) {
                  if (this.initScanStand != null) {
                     PathManagers.get().moveToPrecise(this.initScanStand);
                  } else {
                     PathManagers.get().moveTo(box, true);
                  }
               }
         }
      }
   }

   private void finishInitScan() {
      PathManagers.get().stop();
      this.supplyBoxPos = this.findNamedShulker(this.supplyBoxName.get());
      if (this.supplyBoxPos == null) {
         this.supplyBoxPos = this.findNearestSupplyLikeBox();
         if (this.supplyBoxPos == null) {
            this.error("扫描后仍未找到命名「" + this.supplyBoxName.get() + "」的补给盒，模块停止");
            this.toggle();
            return;
         }

         this.info("补给盒名字丢失，已按盒内钻石/合金铲内容识别");
      }

      this.info("补给盒已识别");
      BlockPos store = this.findNearestStoreBox();
      if (store == null) {
         this.error("未找到存沙潜影盒，模块停止");
         this.toggle();
      } else {
         this.info("FO 自动挖沙已启动");
         this.state = AutoMineSand.State.MINING;
      }
   }

   @EventHandler
   private void onRender(Render3DEvent event) {
      if (this.highlightBoxes.get() && this.mc.player != null && this.mc.level != null) {
         BlockPos c = this.mc.player.blockPosition();
         int r = this.searchRadius.get();

         for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
               for (int z = -r; z <= r; z++) {
                  BlockPos p = c.offset(x, y, z);
                  BlockState s = this.mc.level.getBlockState(p);
                  if (s.getBlock() instanceof ShulkerBoxBlock) {
                     boolean isSupply = this.supplyBoxPos != null && p.equals(this.supplyBoxPos);
                     if (!isSupply && this.mc.level.getBlockEntity(p) instanceof ShulkerBoxBlockEntity be) {
                        Component n = be.getCustomName();
                        if (n != null && n.getString().contains(this.supplyBoxName.get())) {
                           isSupply = true;
                        }
                     }

                     if (isSupply) {
                        event.renderer.box(p, this.supplyBoxColor.get(), this.supplyBoxColor.get(), ShapeMode.Both, 0);
                     } else if (!this.fullStoreBoxes.contains(p)) {
                        event.renderer.box(p, this.storeBoxColor.get(), this.storeBoxColor.get(), ShapeMode.Both, 0);
                     }
                  }
               }
            }
         }
      }
   }

   private void tickMining() {
      if (!SHOVELS.contains(this.mc.player.getMainHandItem().getItem())) {
         FindItemResult r = InvUtils.find(
            itemStack -> SHOVELS.contains(itemStack.getItem())
               && (!itemStack.isDamageableItem() || itemStack.getMaxDamage() - itemStack.getDamageValue() > this.shovelMinDurability.get())
         );
         if (r.found()) {
            InvUtils.swap(r.slot(), false);
         }
      }

      if (this.needNewShovel()) {
         this.supplyJob = AutoMineSand.SupplyJob.SHOVEL;
         this.goToSupply("铲子耐久不足");
      } else if (this.foodCount(this.foodItem()) < 1) {
         this.supplyJob = AutoMineSand.SupplyJob.FOOD;
         this.goToSupply(this.foodType.get().label + "不足");
      } else if (this.totemCount() < this.totemTarget.get()) {
         this.supplyJob = AutoMineSand.SupplyJob.TOTEM;
         this.goToSupply("图腾不足");
      } else if (this.autoStore.get() && this.emptySlots() <= this.storeEmptySlots.get() && this.hasFullSandStack()) {
         this.goToStore();
      } else {
         if (this.nukerMode.get()) {
            this.nukerTick();
         } else {
            PathManagers.get().mine(Blocks.SAND, Blocks.RED_SAND);
         }
      }
   }

   private void nukerTick() {
      int tryMine = 0;

      while (true) {
         if (this.nukerTarget == null || !this.checkMineCondition(this.nukerTarget)) {
            this.nukerTarget = this.findNextMinePosSpherical();
         }

         if (this.nukerTarget == null) {
            switch (NukerMoveLogic.decide(this.hasSandDropsInRadius(), this.findNearestSand(this.searchRadius.get()) != null, PathManagers.get().isPathing())) {
               case PICKUP:
                  PathManagers.get().pickupItems(AutoMineSand::isSandItem);
                  break;
               case MOVE_TO_SAND:
                  BlockPos nearest = this.findNearestSand(this.searchRadius.get());
                  PathManagers.get().moveTo(nearest, false);
               case WAIT:
            }

            return;
         }

         Vec3 shouldFacing = this.nukerTarget.getCenter().subtract(this.mc.player.getEyePosition());
         Direction dir = Direction.getApproximateNearest(shouldFacing).getOpposite();
         if (this.nukerRotate.get()) {
            Vec3 targetCenter = Vec3.atCenterOf(this.nukerTarget);
            Vec3 eye = this.mc.player.getEyePosition();
            double dx = targetCenter.x - eye.x;
            double dy = targetCenter.y - eye.y;
            double dz = targetCenter.z - eye.z;
            double distXZ = Math.sqrt(dx * dx + dz * dz);
            float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float)(-Math.toDegrees(Math.atan2(dy, distXZ)));
            this.mc.player.setYRot(yaw);
            this.mc.player.setXRot(pitch);
         }

         this.mc.gameMode.continueDestroyBlock(this.nukerTarget, dir);
         if (this.isInstantBreak(this.nukerTarget)) {
            if (!this.mc.gameMode.isDestroying() && ++tryMine < this.nukerMaxInstaMine.get()) {
               continue;
            }
         }

         return;
      }
   }

   @EventHandler(priority = 200)
   private void onBlockBreakingCooldown(BlockBreakingCooldownEvent event) {
      if (this.nukerMode.get()) {
         event.cooldown = 0;
      }
   }

   private boolean checkMineCondition(BlockPos pos) {
      return this.isWithinReach(pos) && this.isSand(this.mc.level.getBlockState(pos).getBlock());
   }

   private BlockPos findNextMinePosSpherical() {
      int range = this.nukerRange.get();
      this.ensureNukerOffsets(range);
      BlockPos center = this.mc.player.getOnPos().offset(0, 1, 0);
      int lowest = this.nukerMinDy.get();
      int highest = this.nukerMaxDy.get();

      for (int[] v : this.nukerOffsets) {
         int y = v[1];
         if (y >= lowest && y <= highest) {
            BlockPos p = center.offset(v[0], y, v[2]);
            if (this.checkMineCondition(p)) {
               return p;
            }
         }
      }

      return null;
   }

   private void ensureNukerOffsets(int range) {
      if (this.nukerOffsets == null || this.nukerOffsetsRange != range) {
         this.nukerOffsets = NukerSphericalLogic.offsets(range);
         this.nukerOffsetsRange = range;
      }
   }

   private boolean isInstantBreak(BlockPos pos) {
      return this.mc.level.getBlockState(pos).getDestroyProgress(this.mc.player, this.mc.level, pos) >= 1.0F;
   }

   private boolean isWithinReach(BlockPos pos) {
      Vec3 eye = this.mc.player.getEyePosition();
      double reach = this.mc.player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
      return eye.distanceToSqr(Vec3.atCenterOf(pos)) <= reach * reach;
   }

   private boolean isSand(Block b) {
      return b == Blocks.SAND || b == Blocks.RED_SAND;
   }

   private static boolean isSandItem(ItemStack stack) {
      Item i = stack.getItem();
      return i == Items.SAND || i == Items.RED_SAND;
   }

   private boolean hasSandDropsInRadius() {
      int r = this.searchRadius.get();
      AABB box = this.mc.player.getBoundingBox().inflate(r);
      return !this.mc.level.getEntitiesOfClass(ItemEntity.class, box, e -> isSandItem(e.getItem())).isEmpty();
   }

   private BlockPos findReachableSand() {
      Vec3 eye = this.mc.player.getEyePosition();
      double reach = this.mc.player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
      BlockPos c = this.mc.player.blockPosition();
      BlockPos best = null;
      double bestDist = Double.MAX_VALUE;

      for (int x = -4; x <= 4; x++) {
         for (int y = -4; y <= 4; y++) {
            for (int z = -4; z <= 4; z++) {
               BlockPos p = c.offset(x, y, z);
               BlockState s = this.mc.level.getBlockState(p);
               if (this.isSand(s.getBlock())) {
                  double dist = eye.distanceToSqr(Vec3.atCenterOf(p));
                  if (dist <= reach * reach && dist < bestDist) {
                     bestDist = dist;
                     best = p;
                  }
               }
            }
         }
      }

      return best;
   }

   private BlockPos findNearestSand(int radius) {
      BlockPos c = this.mc.player.blockPosition();
      BlockPos best = null;
      double bestDist = Double.MAX_VALUE;

      for (int x = -radius; x <= radius; x++) {
         for (int y = -radius; y <= radius; y++) {
            for (int z = -radius; z <= radius; z++) {
               BlockPos p = c.offset(x, y, z);
               if (this.isSand(this.mc.level.getBlockState(p).getBlock())) {
                  double d = c.distSqr(p);
                  if (d < bestDist) {
                     bestDist = d;
                     best = p;
                  }
               }
            }
         }
      }

      return best;
   }

   private void goToSupply(String reason) {
      BlockPos supply = this.supplyBoxPos != null ? this.supplyBoxPos : this.findNamedShulker(this.supplyBoxName.get());
      if (supply == null) {
         this.error("未找到命名含\"" + this.supplyBoxName.get() + "\"的补给盒！");
         this.state = AutoMineSand.State.MINING;
      } else {
         this.info("前往补给盒: " + reason);
         PathManagers.get().stop();
         this.state = AutoMineSand.State.GOING_SUPPLY;
         this.supplyGoal = this.findStandSpot(supply);
         this.supplyGoalIgnoreY = this.supplyGoal == null;
         PathManagers.get().moveTo(this.supplyGoal != null ? this.supplyGoal : supply, this.supplyGoalIgnoreY);
      }
   }

   private void tickGoingSupply() {
      BlockPos supply = this.supplyBoxPos != null ? this.supplyBoxPos : this.findNamedShulker(this.supplyBoxName.get());
      if (supply == null) {
         this.state = AutoMineSand.State.MINING;
      } else {
         if (this.supplyGoal == null || this.mc.player.blockPosition().distSqr(this.supplyGoal) > 36.0) {
            this.supplyGoal = this.findStandSpot(supply);
            this.supplyGoalIgnoreY = this.supplyGoal == null;
         }

         boolean atStand = this.supplyGoal != null
            ? this.mc.player.distanceToSqr(this.supplyGoal.getX() + 0.5, this.supplyGoal.getY() + 0.5, this.supplyGoal.getZ() + 0.5) <= 1.0
            : this.mc.player.blockPosition().closerThan(supply, 3.0);
         if (atStand) {
            PathManagers.get().stop();
            this.state = AutoMineSand.State.OPEN_SUPPLY;
            this.waitingShulkerOpen = true;
            this.shulkerWaitTimer = 0;
            this.storeTickCounter = 0;
            this.openRetryCount = 0;
            this.openShulker(supply);
         } else if (!PathManagers.get().isPathing()) {
            if (this.supplyGoal != null) {
               PathManagers.get().moveToPrecise(this.supplyGoal);
            } else {
               PathManagers.get().moveTo(supply, true);
            }
         }
      }
   }

   private void tickOpenSupply() {
      boolean screenOpen = this.mc.screen instanceof ShulkerBoxScreen;
      if (screenOpen) {
         this.storeTickCounter++;
      } else {
         this.shulkerWaitTimer++;
      }

      switch (StoreOpenLogic.decide(screenOpen, this.storeTickCounter, 3, this.waitingShulkerOpen, this.shulkerWaitTimer, 40, this.openRetryCount, 5)) {
         case SYNC_WAIT:
         case WAIT_OPEN:
         default:
            break;
         case PROCEED:
            this.openRetryCount = 0;
            this.doSupply();
            break;
         case RETRY_OPEN:
            this.openRetryCount++;
            this.shulkerWaitTimer = 0;
            this.waitingShulkerOpen = true;
            BlockPos supply = this.supplyBoxPos != null ? this.supplyBoxPos : this.findNamedShulker(this.supplyBoxName.get());
            if (supply != null) {
               this.openShulker(supply);
            }
            break;
         case GIVE_UP:
            this.waitingShulkerOpen = false;
            this.closeScreen();
            this.error("补给盒连续 5 次打不开，模块停止（请检查补给盒位置/是否被方块盖住）");
            this.toggle();
      }
   }

   private void doSupply() {
      AbstractContainerMenu handler = this.mc.player.containerMenu;
      if (this.supplyStuckSlot >= 0) {
         if (++this.supplyWaitTick > 60) {
            this.error("补给物品移动超时，模块停止");
            this.closeScreen();
            this.toggle();
            return;
         }

         int checkSlot = this.supplyStuckSlot;
         ItemStack s = handler.getSlot(checkSlot).getItem();
         if (this.supplyJob == AutoMineSand.SupplyJob.SHOVEL && (this.supplyPhase == 1 || this.supplyPhase == 2)) {
            if (!s.isEmpty()) {
               return;
            }

            this.supplyStuckSlot = -1;
            this.supplyWaitTick = 0;
            if (this.supplyPhase == 1) {
               this.supplyPhase = 2;
               int newSlot = this.findShulkerItem(handler, SHOVELS, this.shovelMinDurability.get());
               if (newSlot == -1) {
                  this.error("补给盒里没有够耐久的铲子了，模块停止");
                  this.closeScreen();
                  this.toggle();
                  return;
               } else {
                  this.quickMove(newSlot);
                  this.supplyStuckSlot = newSlot;
                  this.supplyWaitTick = 0;
                  return;
               }
            } else {
               this.supplyPhase = 0;
               this.supplyJob = AutoMineSand.SupplyJob.NONE;
               this.closeScreen();
               this.state = AutoMineSand.State.MINING;
               return;
            }
         }

         if (!s.isEmpty()) {
            return;
         }

         this.supplyStuckSlot = -1;
         this.supplyWaitTick = 0;
         if (this.supplyJob == AutoMineSand.SupplyJob.FOOD) {
            this.supplyPhase = 0;
            this.supplyJob = AutoMineSand.SupplyJob.NONE;
            this.closeScreen();
            this.state = AutoMineSand.State.MINING;
            return;
         }
      }

      switch (this.supplyJob) {
         case NONE:
            this.supplyPhase = 0;
            this.closeScreen();
            this.state = AutoMineSand.State.MINING;
            break;
         case SHOVEL:
            int oldShovel = this.findWornOutShovelInPlayer(handler);
            if (oldShovel != -1) {
               if (!this.hasEmptyShulkerSlot(handler)) {
                  this.error("补给盒没位置了，补给铲子失败，模块停止");
                  this.closeScreen();
                  this.toggle();
                  return;
               }

               this.quickMove(oldShovel);
               this.supplyStuckSlot = oldShovel;
               this.supplyPhase = 1;
               this.supplyWaitTick = 0;
            } else {
               this.supplyPhase = 2;
               int newSlot = this.findShulkerItem(handler, SHOVELS, this.shovelMinDurability.get());
               if (newSlot == -1) {
                  this.error("补给盒里没有够耐久的铲子了，模块停止");
                  this.closeScreen();
                  this.toggle();
                  return;
               }

               this.quickMove(newSlot);
               this.supplyStuckSlot = newSlot;
               this.supplyWaitTick = 0;
            }
            break;
         case FOOD:
            Item food = this.foodItem();
            int slot = this.findShulkerItemExact(handler, food);
            if (slot == -1) {
               this.error("补给盒里没有所选食物（" + this.foodType.get().label + "）了，模块停止（请给补给盒补货）");
               this.closeScreen();
               this.toggle();
               return;
            }

            this.quickMove(slot);
            this.supplyStuckSlot = slot;
            break;
         case TOTEM:
            if (this.totemCount() >= this.totemTarget.get()) {
               this.supplyPhase = 0;
               this.supplyJob = AutoMineSand.SupplyJob.NONE;
               this.closeScreen();
               this.state = AutoMineSand.State.MINING;
               return;
            }

            int totemSlot = this.findShulkerItemExact(handler, Items.TOTEM_OF_UNDYING);
            if (totemSlot == -1) {
               this.error("补给盒里没有图腾了，模块停止（请给补给盒补货）");
               this.closeScreen();
               this.toggle();
               return;
            }

            this.quickMove(totemSlot);
            this.supplyStuckSlot = totemSlot;
      }
   }

   private int findWornOutShovelInPlayer(AbstractContainerMenu handler) {
      int rows = 3;

      for (int s = rows * 9; s <= rows * 9 + 35 && s < handler.slots.size(); s++) {
         ItemStack stack = handler.getSlot(s).getItem();
         if (!stack.isEmpty()
            && SHOVELS.contains(stack.getItem())
            && stack.isDamageableItem()
            && stack.getMaxDamage() - stack.getDamageValue() <= this.shovelMinDurability.get()) {
            return s;
         }
      }

      return -1;
   }

   private boolean hasEmptyShulkerSlot(AbstractContainerMenu handler) {
      for (int i = 0; i < 27 && i < handler.slots.size(); i++) {
         if (handler.getSlot(i).getItem().isEmpty()) {
            return true;
         }
      }

      return false;
   }

   private void goToStore() {
      BlockPos box = this.findNearestStoreBox();
      if (box == null) {
         this.info("没有可用的存沙潜影盒（都已满或打不开），模块停止");
         this.toggle();
      } else {
         this.storeBoxPos = box;
         this.openRetryCount = 0;
         this.info("前往存沙潜影盒");
         PathManagers.get().stop();
         this.state = AutoMineSand.State.GOING_STORE;
         this.storeGoal = this.findStandSpot(box);
         this.storeGoalIgnoreY = this.storeGoal == null;
         PathManagers.get().moveTo(this.storeGoal != null ? this.storeGoal : box, this.storeGoalIgnoreY);
      }
   }

   private void tickGoingStore() {
      if (this.storeBoxPos == null) {
         this.state = AutoMineSand.State.MINING;
      } else {
         if (this.storeGoal == null || this.mc.player.blockPosition().distSqr(this.storeGoal) > 36.0) {
            this.storeGoal = this.findStandSpot(this.storeBoxPos);
            this.storeGoalIgnoreY = this.storeGoal == null;
         }

         boolean atStand = this.storeGoal != null
            ? this.mc.player.distanceToSqr(this.storeGoal.getX() + 0.5, this.storeGoal.getY() + 0.5, this.storeGoal.getZ() + 0.5) <= 1.0
            : this.mc.player.blockPosition().closerThan(this.storeBoxPos, 3.0);
         if (atStand) {
            PathManagers.get().stop();
            this.state = AutoMineSand.State.OPEN_STORE;
            this.waitingShulkerOpen = true;
            this.shulkerWaitTimer = 0;
            this.storeTickCounter = 0;
            this.openRetryCount = 0;
            this.openShulker(this.storeBoxPos);
         } else if (!PathManagers.get().isPathing()) {
            if (this.storeGoal != null) {
               PathManagers.get().moveToPrecise(this.storeGoal);
            } else {
               PathManagers.get().moveTo(this.storeBoxPos, true);
            }
         }
      }
   }

   private void tickOpenStore() {
      boolean screenOpen = this.mc.screen instanceof ShulkerBoxScreen;
      if (screenOpen) {
         this.storeTickCounter++;
      } else {
         this.shulkerWaitTimer++;
      }

      switch (StoreOpenLogic.decide(screenOpen, this.storeTickCounter, 3, this.waitingShulkerOpen, this.shulkerWaitTimer, 40, this.openRetryCount, 3)) {
         case SYNC_WAIT:
         case WAIT_OPEN:
         default:
            break;
         case PROCEED:
            this.openRetryCount = 0;
            this.doStore();
            break;
         case RETRY_OPEN:
            this.openRetryCount++;
            this.shulkerWaitTimer = 0;
            this.waitingShulkerOpen = true;
            if (this.storeBoxPos != null) {
               this.openShulker(this.storeBoxPos);
            }
            break;
         case GIVE_UP:
            if (this.storeBoxPos != null) {
               this.unopenableBoxes.add(this.storeBoxPos.immutable());
            }

            this.info("存沙盒打不开，换下一个");
            this.closeScreen();
            this.goToStore();
      }
   }

   private void doStore() {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      if (sh != null) {
         int rows = 3;
         int playerFirst = rows * 9;
         int playerLast = rows * 9 + 35;
         if (this.storeStuckSlot >= playerFirst && this.storeStuckSlot <= playerLast) {
            ItemStack s = sh.getSlot(this.storeStuckSlot).getItem();
            if (!s.isEmpty() && isSandItem(s)) {
               this.storeStuckTicks++;
               if (this.storeStuckTicks > 20) {
                  if (this.storeBoxPos != null) {
                     this.fullStoreBoxes.add(this.storeBoxPos.immutable());
                  }

                  this.info("存沙盒已满，寻找下一个");
                  this.storeStuckSlot = -1;
                  this.storeStuckTicks = 0;
                  this.closeScreen();
                  this.goToStore();
               }

               return;
            }

            this.storeStuckSlot = -1;
            this.storeStuckTicks = 0;
         }

         int moved = 0;

         for (int s = playerFirst; s <= playerLast && moved < 1; s++) {
            ItemStack stack = sh.getSlot(s).getItem();
            if (!stack.isEmpty() && isSandItem(stack) && stack.getCount() >= 64) {
               if (StoreSlotLogic.findSandTargetSlot(this.boxCounts(sh), this.boxIsSand(sh), 64, stack.getCount()) == -1) {
                  if (this.storeBoxPos != null) {
                     this.fullStoreBoxes.add(this.storeBoxPos.immutable());
                  }

                  this.info("存沙盒已满，寻找下一个");
                  this.storeStuckSlot = -1;
                  this.storeStuckTicks = 0;
                  this.closeScreen();
                  this.goToStore();
                  return;
               }

               this.quickMove(s);
               this.storeStuckSlot = s;
               moved++;
            }
         }

         if (moved == 0) {
            this.storeStuckSlot = -1;
            this.storeStuckTicks = 0;
            this.closeScreen();
            this.state = AutoMineSand.State.MINING;
            this.info("存沙完成");
         }
      }
   }

   private int[] boxCounts(AbstractContainerMenu sh) {
      int[] c = new int[27];

      for (int i = 0; i < 27 && i < sh.slots.size(); i++) {
         c[i] = sh.getSlot(i).getItem().getCount();
      }

      return c;
   }

   private boolean[] boxIsSand(AbstractContainerMenu sh) {
      boolean[] b = new boolean[27];

      for (int i = 0; i < 27 && i < sh.slots.size(); i++) {
         b[i] = isSandItem(sh.getSlot(i).getItem());
      }

      return b;
   }

   private boolean needNewShovel() {
      FindItemResult r = InvUtils.find(itemStack -> SHOVELS.contains(itemStack.getItem()));
      if (!r.found()) {
         return true;
      }

      ItemStack s = this.mc.player.getInventory().getItem(r.slot());
      return !s.isDamageableItem() ? false : s.getMaxDamage() - s.getDamageValue() <= this.shovelMinDurability.get();
   }

   private Item foodItem() {
      return BuiltInRegistries.ITEM.getValue(Identifier.tryParse(this.foodType.get().itemId));
   }

   private int foodCount(Item item) {
      int c = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (s.getItem() == item) {
            c += s.getCount();
         }
      }

      return c;
   }

   private boolean containsFingerprintShovel(AbstractContainerMenu sh) {
      for (int i = 0; i < 27 && i < sh.slots.size(); i++) {
         ItemStack s = sh.getSlot(i).getItem();
         if (!s.isEmpty()) {
            String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
            if (SupplyFingerprintLogic.FINGERPRINT_SHOVEL_IDS.contains(id)) {
               return true;
            }
         }
      }

      return false;
   }

   private BlockPos findNearestSupplyLikeBox() {
      BlockPos c = this.mc.player.blockPosition();
      BlockPos best = null;
      double bestD = Double.MAX_VALUE;

      for (BlockPos p : this.supplyLikeBoxes) {
         if (!this.unopenableBoxes.contains(p) && this.mc.level.getBlockState(p).getBlock() instanceof ShulkerBoxBlock) {
            double d = c.distSqr(p);
            if (d < bestD) {
               bestD = d;
               best = p;
            }
         }
      }

      return best;
   }

   private int totemCount() {
      int c = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (s.getItem() == Items.TOTEM_OF_UNDYING) {
            c += s.getCount();
         }
      }

      return c;
   }

   private int emptySlots() {
      int c = 0;

      for (int i = 9; i < 36; i++) {
         if (this.mc.player.getInventory().getItem(i).isEmpty()) {
            c++;
         }
      }

      return c;
   }

   private boolean hasFullSandStack() {
      for (int i = 9; i < 36; i++) {
         ItemStack s = this.mc.player.getInventory().getItem(i);
         if (!s.isEmpty() && isSandItem(s) && s.getCount() >= 64) {
            return true;
         }
      }

      return false;
   }

   private BlockPos findNamedShulker(String nameContains) {
      BlockPos c = this.mc.player.blockPosition();
      int r = this.searchRadius.get();

      for (int x = -r; x <= r; x++) {
         for (int y = -r; y <= r; y++) {
            for (int z = -r; z <= r; z++) {
               BlockPos p = c.offset(x, y, z);
               BlockState s = this.mc.level.getBlockState(p);
               if (s.getBlock() instanceof ShulkerBoxBlock && this.mc.level.getBlockEntity(p) instanceof ShulkerBoxBlockEntity be) {
                  Component n = be.getCustomName();
                  if (n != null && n.getString().contains(nameContains)) {
                     return p;
                  }
               }
            }
         }
      }

      return null;
   }

   private BlockPos findNearestStoreBox() {
      BlockPos c = this.mc.player.blockPosition();
      List<int[]> candidates = new ArrayList<>();
      List<BlockPos> boxes = new ArrayList<>();

      for (BlockPos p : this.nameSyncedBoxes) {
         if (!this.fullStoreBoxes.contains(p) && !this.unopenableBoxes.contains(p) && (this.supplyBoxPos == null || !p.equals(this.supplyBoxPos))) {
            BlockState s = this.mc.level.getBlockState(p);
            if (s.getBlock() instanceof ShulkerBoxBlock) {
               boolean supply = false;
               if (this.mc.level.getBlockEntity(p) instanceof ShulkerBoxBlockEntity be) {
                  Component n = be.getCustomName();
                  if (n != null && n.getString().contains(this.supplyBoxName.get())) {
                     supply = true;
                  }
               }

               if (!supply) {
                  candidates.add(new int[]{p.getX(), p.getY(), p.getZ()});
                  boxes.add(p);
               }
            }
         }
      }

      int idx = NearestBoxLogic.select(c.getX(), c.getY(), c.getZ(), candidates, Set.of());
      return idx == -1 ? null : boxes.get(idx);
   }

   private int findShulkerItem(AbstractContainerMenu handler, List<Item> items, int minDurability) {
      for (int i = 0; i < 27 && i < handler.slots.size(); i++) {
         ItemStack s = handler.getSlot(i).getItem();
         if (!s.isEmpty() && items.contains(s.getItem()) && (!s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() > minDurability)) {
            return i;
         }
      }

      return -1;
   }

   private int findShulkerItemExact(AbstractContainerMenu handler, Item item) {
      for (int i = 0; i < 27 && i < handler.slots.size(); i++) {
         ItemStack s = handler.getSlot(i).getItem();
         if (!s.isEmpty() && s.getItem() == item) {
            return i;
         }
      }

      return -1;
   }

   private void quickMove(int slot) {
      this.mc.gameMode.handleContainerInput(this.mc.player.containerMenu.containerId, slot, 0, ContainerInput.QUICK_MOVE, this.mc.player);
   }

   private void openShulker(BlockPos pos) {
      if (this.mc.player.blockPosition().closerThan(pos, 5.0)) {
         Vec3 eye = this.mc.player.getEyePosition();
         Direction face = faceById(FacingLogic.bestFaceIndex(eye.x, eye.y, eye.z, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
         InteractionUtils.interactBlockSafely(pos, face);
      }
   }

   private void closeScreen() {
      if (this.mc.screen instanceof AbstractContainerScreen) {
         this.mc.player.closeContainer();
      }
   }

   private static Direction faceById(int id) {
      return switch (id) {
         case 0 -> Direction.DOWN;
         case 1 -> Direction.UP;
         case 2 -> Direction.NORTH;
         case 3 -> Direction.SOUTH;
         case 4 -> Direction.WEST;
         default -> Direction.EAST;
      };
   }

   private BlockPos findStandSpot(BlockPos box) {
      BlockPos best = this.pickStandSpot(box, StandSpotLogic.adjacentCandidates(box.getX(), box.getY(), box.getZ()));
      return best != null
         ? best
         : this.pickStandSpot(box, StandSpotLogic.withoutBelow(box.getY(), StandSpotLogic.candidates(box.getX(), box.getY(), box.getZ(), 2)));
   }

   private BlockPos pickStandSpot(BlockPos box, List<int[]> cands) {
      MutableBlockPos m = new MutableBlockPos();
      BlockPos best = null;
      double bestD = Double.MAX_VALUE;

      for (int[] c : cands) {
         m.set(c[0], c[1], c[2]);
         if (this.mc.level.getBlockState(m).canBeReplaced() && this.mc.level.getBlockState(m.below()).isRedstoneConductor(this.mc.level, m.below())) {
            double d = this.mc.player.distanceToSqr(c[0] + 0.5, c[1] + 0.5, c[2] + 0.5);
            if (d < bestD) {
               bestD = d;
               best = m.immutable();
            }
         }
      }

      return best;
   }

   private enum State {
      MINING,
      INIT_SCAN,
      GOING_SUPPLY,
      OPEN_SUPPLY,
      GOING_STORE,
      OPEN_STORE;
   }

   private enum SupplyJob {
      NONE,
      SHOVEL,
      FOOD,
      TOTEM;
   }
}

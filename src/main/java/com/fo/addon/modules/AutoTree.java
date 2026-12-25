package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.TreeLogic;
import java.util.ArrayList;
import java.util.List;
import meteordevelopment.meteorclient.events.entity.player.StartBreakingBlockEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.IntSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;

public class AutoTree extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgRender = this.settings.createGroup("Render");
   private final Setting<Integer> useDelay = this.sgGeneral
      .add(new Builder().name("操作延迟").description("每次操作之间的延迟（毫秒）.").defaultValue(50).min(0).sliderMax(1000).build());
   private final Setting<Integer> blocksPer = this.sgGeneral
      .add(new Builder().name("每tick方块数").description("每 tick 最多操作的方块数量.").defaultValue(1).min(1).sliderMax(4).build());
   private final Setting<Boolean> useBoneMeal = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("使用骨粉").description("对已种下的树苗自动使用骨粉催熟.").defaultValue(true).build());
   private final Setting<Boolean> render = this.sgRender
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("渲染").description("渲染已登记的种植位.").defaultValue(true).build());
   private final Setting<ShapeMode> shapeMode = this.sgRender
      .add(
         ((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)((meteordevelopment.meteorclient.settings.EnumSetting.Builder)new meteordevelopment.meteorclient.settings.EnumSetting.Builder()
                     .name("渲染模式"))
                  .description("渲染模式."))
               .defaultValue(ShapeMode.Both))
            .build()
      );
   private final Setting<SettingColor> lineColor = this.sgRender
      .add(
         new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
            .name("外框颜色")
            .description("外框颜色.")
            .defaultValue(new SettingColor(255, 255, 255, 255))
            .build()
      );
   private final Setting<SettingColor> sideColor = this.sgRender
      .add(
         new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
            .name("填充颜色")
            .description("填充颜色.")
            .defaultValue(new SettingColor(255, 255, 255, 50))
            .build()
      );
   private final List<BlockPos> treePos = new ArrayList<>();
   private long lastUseMs = 0L;
   private long lastHintMs = 0L;

   public AutoTree() {
      super(AddonTemplate.CATEGORY, "FO 自动种树", "自动种树：左键选择目标方块，手持树苗时自动种植。");
   }

   @Override
   public void onActivate() {
      this.treePos.clear();
      this.lastUseMs = System.currentTimeMillis() - 999999L;
      this.lastHintMs = 0L;
   }

   @Override
   public void onDeactivate() {
      this.treePos.clear();
   }

   @EventHandler
   private void onStartBreakingBlock(StartBreakingBlockEvent event) {
      if (BlockUtils.canBreak(event.blockPos)) {
         event.cancel();
         if (!this.treePos.contains(event.blockPos)) {
            this.treePos.add(event.blockPos);
            this.info("已登记种植位，手持树苗后自动种植；再点一次取消.");
         } else {
            this.treePos.remove(event.blockPos);
            this.info("已取消种植位.");
         }
      }
   }

   private void hint(String msg) {
      long now = System.currentTimeMillis();
      if (now - this.lastHintMs >= 5000L) {
         this.lastHintMs = now;
         this.info(msg);
      }
   }

   @EventHandler
   private void onTick(Pre event) {
      if (this.treePos.isEmpty()) {
         this.hint("自动种树: 请先用左键点击一个地面方块登记种植位 (再点一下取消).");
      } else if (System.currentTimeMillis() - this.lastUseMs >= this.useDelay.get().intValue()) {
         ItemStack held = this.mc.player.getInventory().getItem(this.mc.player.getInventory().getSelectedSlot());
         if (!isSaplingItem(held)) {
            this.hint("自动种树: 请手持树苗 (橡树/云杉/桦树/丛林/金合欢/深色橡树/樱花树苗).");
         } else {
            FindItemResult sapling = InvUtils.findInHotbar(AutoTree::isSaplingItem);
            FindItemResult boneMeal = InvUtils.findInHotbar(Items.BONE_MEAL);
            if (!sapling.found()) {
               this.hint("自动种树: 快捷栏没有树苗，请把树苗放进快捷栏.");
            } else if (this.useBoneMeal.get() && !boneMeal.found()) {
               this.hint("自动种树: 骨粉已用完，暂停种树等待骨粉补充 (防止树苗只种不催熟而耗尽).");
            } else {
               int done = 0;

               for (BlockPos pos : this.treePos) {
                  if (done >= this.blocksPer.get()) {
                     break;
                  }

                  BlockState up = this.mc.level.getBlockState(pos.above());
                  boolean upIsSapling = up.getBlock() instanceof SaplingBlock;
                  boolean upIsAir = this.mc.level.isEmptyBlock(pos.above()) || up.canBeReplaced();
                  TreeLogic.Action action = TreeLogic.decide(upIsSapling, upIsAir, this.useBoneMeal.get(), boneMeal.found(), sapling.found());
                  if (action == TreeLogic.Action.BONEMEAL) {
                     this.bonemealSapling(pos.above(), boneMeal.slot());
                     done++;
                     this.lastUseMs = System.currentTimeMillis();
                  } else if (action == TreeLogic.Action.PLANT) {
                     this.plantSapling(pos);
                     done++;
                     this.lastUseMs = System.currentTimeMillis();
                  }
               }
            }
         }
      }
   }

   @EventHandler
   private void onRender(Render3DEvent event) {
      if (this.render.get() && !this.treePos.isEmpty()) {
         for (BlockPos pos : this.treePos) {
            event.renderer.box(pos, this.sideColor.get(), this.lineColor.get(), this.shapeMode.get(), 0);
         }
      }
   }

   private void bonemealSapling(BlockPos saplingPos, int boneMealSlot) {
      Direction side = this.getClickSide(saplingPos);
      Vec3 point = new Vec3(
         saplingPos.getX() + 0.5 + side.getUnitVec3i().getX() * 0.5,
         saplingPos.getY() + 0.5 + side.getUnitVec3i().getY() * 0.5,
         saplingPos.getZ() + 0.5 + side.getUnitVec3i().getZ() * 0.5
      );
      InvUtils.swap(boneMealSlot, true);
      this.snapLook(point);
      this.mc.player.swing(InteractionHand.MAIN_HAND);
      BlockHitResult result = new BlockHitResult(point, side, saplingPos, false);
      this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, result);
      this.snapBack();
      InvUtils.swapBack();
   }

   private void plantSapling(BlockPos groundPos) {
      Direction side = Direction.UP;
      Vec3 point = new Vec3(
         groundPos.getX() + 0.5 + side.getUnitVec3i().getX() * 0.5,
         groundPos.getY() + 0.5 + side.getUnitVec3i().getY() * 0.5,
         groundPos.getZ() + 0.5 + side.getUnitVec3i().getZ() * 0.5
      );
      this.snapLook(point);
      this.mc.player.swing(InteractionHand.MAIN_HAND);
      BlockHitResult result = new BlockHitResult(point, side, groundPos, false);
      this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, result);
      this.snapBack();
   }

   private void snapLook(Vec3 point) {
      this.sendLookPacket((float)Rotations.getYaw(point), (float)Rotations.getPitch(point));
   }

   private void sendLookPacket(float yaw, float pitch) {
      this.mc.getConnection().send(new Rot(yaw, pitch, this.mc.player.onGround(), this.mc.player.horizontalCollision));
   }

   private void snapBack() {
      this.sendLookPacket(this.mc.player.getYRot(), this.mc.player.getXRot());
   }

   private Direction getClickSide(BlockPos pos) {
      Direction side = null;
      double range = 100.0;

      for (Direction i : Direction.values()) {
         if (this.canSee(pos, i)) {
            double d = Math.sqrt(this.mc.player.getEyePosition().distanceToSqr(pos.relative(i).getCenter()));
            if (!(d > range)) {
               side = i;
               range = d;
            }
         }
      }

      if (side != null) {
         return side;
      }

      side = Direction.UP;
      double best = Double.MAX_VALUE;

      for (Direction i : Direction.values()) {
         double d = this.mc.player.getEyePosition().distanceToSqr(pos.relative(i).getCenter());
         if (d < best) {
            best = d;
            side = i;
         }
      }

      return side;
   }

   private boolean canSee(BlockPos pos, Direction side) {
      Vec3 test = pos.getCenter().add(side.getUnitVec3i().getX() * 0.5, side.getUnitVec3i().getY() * 0.5, side.getUnitVec3i().getZ() * 0.5);
      HitResult result = this.mc.level.clip(new ClipContext(this.mc.player.getEyePosition(), test, Block.COLLIDER, Fluid.NONE, this.mc.player));
      return result == null || result.getType() == Type.MISS;
   }

   private static boolean isSaplingItem(ItemStack stack) {
      return stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof SaplingBlock;
   }
}

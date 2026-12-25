package com.fo.addon.utils;

import meteordevelopment.meteorclient.utils.player.Rotations;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class BlockClicker {
   private static final Minecraft mc = Minecraft.getInstance();

   private BlockClicker() {
   }

   public static void clickBlock(BlockPos pos, Direction side, boolean rotate, InteractionHand hand) {
      if (mc.player != null && mc.level != null && mc.getConnection() != null) {
         Vec3 hitVec = new Vec3(
            pos.getX() + 0.5 + side.getUnitVec3i().getX() * 0.499,
            pos.getY() + 0.5 + side.getUnitVec3i().getY() * 0.499,
            pos.getZ() + 0.5 + side.getUnitVec3i().getZ() * 0.499
         );
         swingHand(hand);
         BlockHitResult result = new BlockHitResult(hitVec, side, pos, false);
         if (rotate) {
            Rotation rotation = new Rotation(hitVec);
            Rotations.rotate(rotation.getYaw(), rotation.getPitch(), 60, () -> sendSequencedPacket(hand, result));
         } else {
            sendSequencedPacket(hand, result);
         }
      }
   }

   public static void clickBlockFacingPlayer(BlockPos pos, boolean rotate, InteractionHand hand) {
      if (mc.player != null && mc.level != null) {
         clickBlock(pos, pickFace(pos), rotate, hand);
      }
   }

   public static void clickBlockNoRotate(BlockPos pos, InteractionHand hand) {
      if (mc.player != null && mc.level != null && mc.getConnection() != null) {
         clickBlockNoRotate(pos, pickFace(pos), hand);
      }
   }

   public static void clickBlockNoRotate(BlockPos pos, Direction side, InteractionHand hand) {
      if (mc.player != null && mc.level != null && mc.getConnection() != null) {
         Vec3 hitVec = new Vec3(
            pos.getX() + 0.5 + side.getUnitVec3i().getX() * 0.499,
            pos.getY() + 0.5 + side.getUnitVec3i().getY() * 0.499,
            pos.getZ() + 0.5 + side.getUnitVec3i().getZ() * 0.499
         );
         swingHand(hand);
         sendSequencedPacket(hand, new BlockHitResult(hitVec, side, pos, false));
      }
   }

   private static Direction pickFace(BlockPos pos) {
      Vec3 eye = mc.player.getEyePosition();
      Vec3 center = Vec3.atCenterOf(pos);
      double dx = eye.x - center.x;
      double dy = eye.y - center.y;
      double dz = eye.z - center.z;
      boolean upBlocked = !mc.level.getBlockState(pos.above()).isAir();
      int face = StashMoveLogic.pickClickFace(dx, dy, dz, upBlocked);

      return switch (face) {
         case 0 -> Direction.EAST;
         case 1 -> Direction.WEST;
         case 2 -> Direction.SOUTH;
         case 3 -> Direction.NORTH;
         default -> Direction.UP;
      };
   }

   private static void sendSequencedPacket(InteractionHand hand, BlockHitResult result) {
      BlockStatePredictionHandler pending = mc.level.getBlockStatePredictionHandler().startPredicting();
      int sequence = pending.currentSequenceNr;
      pending.close();
      mc.getConnection().send(new ServerboundUseItemOnPacket(hand, result, sequence));
   }

   private static void swingHand(InteractionHand hand) {
      mc.player.swing(hand);
      mc.getConnection().send(new ServerboundSwingPacket(hand));
   }
}

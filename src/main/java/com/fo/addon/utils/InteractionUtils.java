package com.fo.addon.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class InteractionUtils {
   private static final Minecraft mc = Minecraft.getInstance();

   private InteractionUtils() {
   }

   public static void interactBlockSafely(BlockPos pos, Direction face) {
      if (mc.player != null && mc.level != null) {
         float oldPitch = mc.player.getXRot();
         float oldYaw = mc.player.getYRot();
         double cx = pos.getX() + 0.5 + face.getStepX() * 0.5;
         double cy = pos.getY() + 0.5 + face.getStepY() * 0.5;
         double cz = pos.getZ() + 0.5 + face.getStepZ() * 0.5;
         float[] fp = FacingLogic.yawPitchTo(cx, cy, cz, mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ());
         mc.player.setYRot(fp[0]);
         mc.player.setXRot(fp[1]);
         mc.player.connection.send(new Rot(fp[0], fp[1], mc.player.onGround(), mc.player.horizontalCollision));
         BlockHitResult hit = new BlockHitResult(new Vec3(cx, cy, cz), face, pos, false);
         mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
         mc.player.setYRot(oldYaw);
         mc.player.setXRot(oldPitch);
      }
   }
}

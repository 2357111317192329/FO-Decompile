package com.fo.addon.utils;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.utils.player.Rotations;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.PosRot;

public class RotationManager {
   Minecraft mc = Minecraft.getInstance();
   private static volatile RotationManager instance;
   public Rotation currentRotation = null;
   Timer timer = new Timer();

   private RotationManager() {
      MeteorClient.EVENT_BUS.subscribe(this);
      this.mc = Minecraft.getInstance();
   }

   public static RotationManager getInstance() {
      if (instance == null) {
         synchronized (RotationManager.class) {
            if (instance == null) {
               instance = new RotationManager();
            }
         }
      }

      return instance;
   }

   public boolean register(Rotation rotation) {
      this.currentRotation = rotation;
      this.timer.reset();
      this.mc
         .player
         .connection
         .send(
            new PosRot(
               this.mc.player.getX(),
               this.mc.player.getY(),
               this.mc.player.getZ(),
               rotation.getYaw(),
               rotation.getPitch(),
               this.mc.player.onGround(),
               this.mc.player.horizontalCollision
            )
         );
      Rotations.setCamRotation(rotation.getYaw(), rotation.getPitch());
      return true;
   }

   public void sync() {
      this.mc
         .player
         .connection
         .send(
            new PosRot(
               this.mc.player.getX(),
               this.mc.player.getY(),
               this.mc.player.getZ(),
               this.mc.player.getYRot(),
               this.mc.player.getXRot(),
               this.mc.player.onGround(),
               this.mc.player.horizontalCollision
            )
         );
      this.currentRotation = null;
   }
}

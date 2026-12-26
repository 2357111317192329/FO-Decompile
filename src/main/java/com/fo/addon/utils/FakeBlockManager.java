package com.fo.addon.utils;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.phys.Vec3;

public final class FakeBlockManager {
   private static final Minecraft mc = Minecraft.getInstance();
   public static final Int2ObjectOpenHashMap<BlockPos> fakeMining = new Int2ObjectOpenHashMap(8);

   private FakeBlockManager() {
   }

   public static void addFakeCompensate(BlockPos pos) {
      if (mc.player != null && mc.level != null && mc.getConnection() != null) {
         Direction dir = Direction.getApproximateNearest(mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
         int seq = nextSequence();
         mc.getConnection().send(new ServerboundPlayerActionPacket(Action.STOP_DESTROY_BLOCK, pos, dir, seq));
         fakeMining.put(seq, pos);
      }
   }

   public static void onAck(int serverSequence) {
      if (!fakeMining.isEmpty()) {
         ObjectIterator<Entry<BlockPos>> it = fakeMining.int2ObjectEntrySet().iterator();

         while (it.hasNext()) {
            Entry<BlockPos> e = (Entry<BlockPos>)it.next();
            if (e.getIntKey() <= serverSequence) {
               it.remove();
            }
         }
      }
   }

   private static int nextSequence() {
      BlockStatePredictionHandler re = mc.level.getBlockStatePredictionHandler().startPredicting();
      int seq = re.currentSequence();
      re.close();
      return seq;
   }
}

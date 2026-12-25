package com.fo.addon.utils;

import java.util.List;

public final class StashMoveLogic {
   public static final int PEARL_CHEST_ZONE = 0;
   public static final int PEARL_CHEST_COMMON = 1;
   public static final int PEARL_CHEST_NONE = 2;
   public static final int FACE_EAST = 0;
   public static final int FACE_WEST = 1;
   public static final int FACE_SOUTH = 2;
   public static final int FACE_NORTH = 3;
   public static final int FACE_UP = 4;

   private StashMoveLogic() {
   }

   public static StashMoveLogic.Zone nearerZone(double playerX, double playerZ, double sourceX, double sourceZ, double storeX, double storeZ) {
      if (Double.isNaN(sourceX) || Double.isNaN(sourceZ)) {
         return Double.isNaN(storeX) ? StashMoveLogic.Zone.UNKNOWN : StashMoveLogic.Zone.STORE;
      } else if (!Double.isNaN(storeX) && !Double.isNaN(storeZ)) {
         double dxs = playerX - sourceX;
         double dzs = playerZ - sourceZ;
         double dxd = playerX - storeX;
         double dzd = playerZ - storeZ;
         double toSource = dxs * dxs + dzs * dzs;
         double toStore = dxd * dxd + dzd * dzd;
         return toSource <= toStore ? StashMoveLogic.Zone.SOURCE : StashMoveLogic.Zone.STORE;
      } else {
         return StashMoveLogic.Zone.SOURCE;
      }
   }

   public static boolean teleportJumped(double lastX, double lastZ, double nowX, double nowZ, double threshold) {
      double dx = nowX - lastX;
      double dz = nowZ - lastZ;
      return dx * dx + dz * dz > threshold * threshold;
   }

   public static double nearestZoneDistance(
      double playerX, double playerZ, double sourceX, double sourceZ, boolean hasSource, double storeX, double storeZ, boolean hasStore
   ) {
      double best = Double.MAX_VALUE;
      if (hasSource) {
         best = Math.min(best, Math.hypot(playerX - sourceX, playerZ - sourceZ));
      }

      if (hasStore) {
         best = Math.min(best, Math.hypot(playerX - storeX, playerZ - storeZ));
      }

      return best;
   }

   public static int pickPearlChestSlot(boolean zoneChestSet, boolean commonChestSet) {
      if (zoneChestSet) {
         return 0;
      } else {
         return commonChestSet ? 1 : 2;
      }
   }

   public static int nextCenterStreak(int streak, boolean moved, double hd, double maxDist) {
      if (moved) {
         return 0;
      } else {
         return hd < maxDist ? streak + 1 : 0;
      }
   }

   public static boolean readyToThrow(int streak, int needTicks) {
      return streak >= needTicks;
   }

   public static boolean shouldUnload(String itemId, boolean onlyShulker) {
      if (itemId == null) {
         return false;
      } else {
         return "minecraft:ender_pearl".equals(itemId) ? false : !onlyShulker || StashPearlLogic.isShulkerBoxId(itemId);
      }
   }

   public static boolean shouldStoreInEnder(String itemId) {
      return itemId != null && !"minecraft:ender_pearl".equals(itemId);
   }

   public static boolean isEnderScreenShape(boolean genericHandler, int totalSlots) {
      return genericHandler && totalSlots == 63;
   }

   public static boolean isCoordSet(int x, int y, int z) {
      return x != 0 || y != 0 || z != 0;
   }

   public static int[] chestOtherHalfOffset(boolean left, int facingX, int facingZ) {
      return left ? new int[]{-facingZ, facingX} : new int[]{facingZ, -facingX};
   }

   public static boolean isSupportedContainer(boolean genericContainer, boolean shulkerBox) {
      return genericContainer || shulkerBox;
   }

   public static boolean needMoreBackoff(double distanceToColumn, double safeDistance) {
      return distanceToColumn < safeDistance;
   }

   public static boolean isStalled(double prevX, double prevZ, double nowX, double nowZ, double minMove) {
      double dx = nowX - prevX;
      double dz = nowZ - prevZ;
      return dx * dx + dz * dz < minMove * minMove;
   }

   public static int pickClickFace(double dx, double dy, double dz, boolean upBlocked) {
      double horizontal = Math.hypot(dx, dz);
      boolean useSide = horizontal >= Math.abs(dy) * 0.6 || dy <= 0.0 || upBlocked;
      if (useSide) {
         if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0.0 ? 0 : 1;
         } else {
            return dz >= 0.0 ? 2 : 3;
         }
      } else {
         return 4;
      }
   }

   public static StashMoveLogic.Zone storeZoneByDistance(double nearestStoreDistanceXZ, double radius) {
      if (Double.isNaN(nearestStoreDistanceXZ)) {
         return StashMoveLogic.Zone.SOURCE;
      } else {
         return nearestStoreDistanceXZ <= Math.max(0.0, radius) ? StashMoveLogic.Zone.STORE : StashMoveLogic.Zone.SOURCE;
      }
   }

   public static boolean pearlConfirmed(int streak, int needTicks) {
      return needTicks > 0 && streak >= needTicks;
   }

   public static boolean canSuicide(long nowTick, long confirmedTick, int delay) {
      return confirmedTick <= 0L ? false : nowTick - confirmedTick >= Math.max(0, delay);
   }

   public static StashMoveLogic.TakeOutcome takeOutcome(boolean anyItemInContainer, boolean anyCandidate) {
      if (anyCandidate) {
         return StashMoveLogic.TakeOutcome.TAKEN;
      } else {
         return anyItemInContainer ? StashMoveLogic.TakeOutcome.NO_MATCH : StashMoveLogic.TakeOutcome.EMPTY;
      }
   }

   public static boolean isProtectedChest(int x, int y, int z, List<int[]> anchors) {
      if (anchors == null) {
         return false;
      }

      for (int[] a : anchors) {
         if (a != null && a.length == 3 && a[0] == x && a[1] == y && a[2] == z) {
            return true;
         }
      }

      return false;
   }

   public static StashMoveLogic.BoxSide pickThrowSide(StashMoveLogic.BoxSide signSide, StashMoveLogic.BoxSide doorFacing, StashMoveLogic.BoxSide panelSide) {
      StashMoveLogic.BoxSide side = null;
      if (signSide != null && signSide != StashMoveLogic.BoxSide.UNKNOWN) {
         side = signSide;
      } else if (doorFacing != null && doorFacing != StashMoveLogic.BoxSide.UNKNOWN) {
         side = doorFacing;
      }

      StashMoveLogic.BoxSide panel = panelSide != null && panelSide != StashMoveLogic.BoxSide.UNKNOWN ? panelSide : null;
      if (side == null) {
         side = panel == null ? null : panel.opposite();
      }

      if (side != null && panel != null && side == panel) {
         side = panel.opposite();
      }

      return side == null ? StashMoveLogic.BoxSide.UNKNOWN : side;
   }

   public static StashMoveLogic.BoxSide thinPanelSide(double minX, double minZ, double maxX, double maxZ) {
      double sx = maxX - minX;
      double sz = maxZ - minZ;
      boolean thinX = sx <= 0.25 && sz >= 0.99;
      boolean thinZ = sz <= 0.25 && sx >= 0.99;
      if (thinX) {
         if (maxX >= 0.99) {
            return StashMoveLogic.BoxSide.EAST;
         } else {
            return minX <= 0.01 ? StashMoveLogic.BoxSide.WEST : StashMoveLogic.BoxSide.UNKNOWN;
         }
      } else if (thinZ) {
         if (maxZ >= 0.99) {
            return StashMoveLogic.BoxSide.SOUTH;
         } else {
            return minZ <= 0.01 ? StashMoveLogic.BoxSide.NORTH : StashMoveLogic.BoxSide.UNKNOWN;
         }
      } else {
         return StashMoveLogic.BoxSide.UNKNOWN;
      }
   }

   public static boolean pearlInColumn(double pearlX, double pearlZ, int waterX, int waterZ, double tolerance) {
      double dx = Math.abs(pearlX - (waterX + 0.5));
      double dz = Math.abs(pearlZ - (waterZ + 0.5));
      return dx <= tolerance && dz <= tolerance;
   }

   public static boolean onFrontSide(double dx, double dz, int frontDx, int frontDz, double maxPerp) {
      double along = dx * frontDx + dz * frontDz;
      double perp = Math.abs(dx * frontDz) + Math.abs(dz * frontDx);
      return along > 0.05 && along <= 1.2 && perp <= maxPerp;
   }

   public static boolean needsForwardNudge(double distToSpot, boolean onTarget, double arriveEps) {
      return distToSpot <= arriveEps && !onTarget;
   }

   public enum BoxSide {
      EAST,
      WEST,
      SOUTH,
      NORTH,
      UNKNOWN;

      public StashMoveLogic.BoxSide opposite() {
         return switch (this) {
            case EAST -> WEST;
            case WEST -> EAST;
            case SOUTH -> NORTH;
            case NORTH -> SOUTH;
            default -> UNKNOWN;
         };
      }
   }

   public enum TakeOutcome {
      TAKEN,
      EMPTY,
      NO_MATCH;
   }

   public enum Zone {
      SOURCE("待搬运箱区"),
      STORE("存储箱区"),
      UNKNOWN("未判定");

      private final String label;

      Zone(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }
}

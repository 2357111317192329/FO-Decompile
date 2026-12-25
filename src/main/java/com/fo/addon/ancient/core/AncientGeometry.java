package com.fo.addon.ancient.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AncientGeometry {
   public static final int ROT_NONE = 0;
   public static final int ROT_CW90 = 1;
   public static final int ROT_CW180 = 2;
   public static final int ROT_CCW90 = 3;
   public static final Map<String, int[]> DIR_VEC = Map.of(
      "north",
      new int[]{0, 0, -1},
      "south",
      new int[]{0, 0, 1},
      "east",
      new int[]{1, 0, 0},
      "west",
      new int[]{-1, 0, 0},
      "up",
      new int[]{0, 1, 0},
      "down",
      new int[]{0, -1, 0}
   );
   public static final Map<String, String> DIR_OPPOSITE = Map.of("north", "south", "south", "north", "east", "west", "west", "east", "up", "down", "down", "up");
   private static final Map<String, String[]> DIR_ROTATION = Map.of(
      "north",
      new String[]{"north", "east", "south", "west"},
      "south",
      new String[]{"south", "west", "north", "east"},
      "east",
      new String[]{"east", "south", "west", "north"},
      "west",
      new String[]{"west", "north", "east", "south"},
      "up",
      new String[]{"up", "up", "up", "up"},
      "down",
      new String[]{"down", "down", "down", "down"}
   );

   private AncientGeometry() {
   }

   public static String getFront(String orientation) {
      return orientation.split("_")[0];
   }

   public static String getTop(String orientation) {
      return orientation.split("_")[1];
   }

   public static String rotateOrientation(String orientation, int rotation) {
      String front = DIR_ROTATION.get(getFront(orientation))[rotation];
      String top = DIR_ROTATION.get(getTop(orientation))[rotation];
      return front + "_" + top;
   }

   public static boolean canAttach(String sourceOrient, String sourceTarget, String sourceJoint, String targetOrient, String targetName) {
      String sourceFront = getFront(sourceOrient);
      String targetFront = getFront(targetOrient);
      boolean rollable = "rollable".equals(sourceJoint);
      return sourceFront.equals(DIR_OPPOSITE.get(targetFront))
         && (rollable || getTop(sourceOrient).equals(getTop(targetOrient)))
         && sourceTarget.equals(targetName);
   }

   public static int[] rotationGetShuffled(AncientRandom rng) {
      int[] rots = new int[]{0, 1, 2, 3};
      return shuffledCopy(rots, rng);
   }

   public static int[] shuffledCopy(int[] arr, AncientRandom rng) {
      int[] out = (int[])arr.clone();
      shuffled(out, rng);
      return out;
   }

   public static <T> List<T> shuffledCopy(List<T> list, AncientRandom rng) {
      List<T> out = new ArrayList<>(list);

      for (int i = out.size(); i > 1; i--) {
         int j = rng.nextInt(i);
         T tmp = out.get(i - 1);
         out.set(i - 1, out.get(j));
         out.set(j, tmp);
      }

      return out;
   }

   public static void shuffled(int[] arr, AncientRandom rng) {
      for (int i = arr.length; i > 1; i--) {
         int j = rng.nextInt(i);
         int tmp = arr[i - 1];
         arr[i - 1] = arr[j];
         arr[j] = tmp;
      }
   }

   public static int[] transform(int[] pos, int rotation) {
      return transform(pos, rotation, new int[]{0, 0, 0});
   }

   public static int[] transform(int[] pos, int rotation, int[] pivot) {
      int x = pos[0];
      int y = pos[1];
      int z = pos[2];
      int px = pivot[0];
      int py = pivot[1];
      int pz = pivot[2];
      switch (rotation) {
         case 1:
            return new int[]{px + pz - z, y + py, pz - px + x};
         case 2:
            return new int[]{px * 2 - x, y + py, pz * 2 - z};
         case 3:
            return new int[]{px - pz + z, y + py, px + pz - x};
         default:
            return new int[]{x + px, y + py, z + pz};
      }
   }

   public static List<AncientGeometry.Aabb> subtractAabb(AncientGeometry.Aabb s, AncientGeometry.Aabb o) {
      List<AncientGeometry.Aabb> pieces = new ArrayList<>();
      if (!s.intersects(o)) {
         pieces.add(s);
         return pieces;
      }

      double ixMin = Math.max(s.minX, o.minX);
      double iyMin = Math.max(s.minY, o.minY);
      double izMin = Math.max(s.minZ, o.minZ);
      double ixMax = Math.min(s.maxX, o.maxX);
      double iyMax = Math.min(s.maxY, o.maxY);
      double izMax = Math.min(s.maxZ, o.maxZ);
      if (s.minX < ixMin) {
         pieces.add(new AncientGeometry.Aabb(s.minX, s.minY, s.minZ, ixMin, s.maxY, s.maxZ));
      }

      if (ixMax < s.maxX) {
         pieces.add(new AncientGeometry.Aabb(ixMax, s.minY, s.minZ, s.maxX, s.maxY, s.maxZ));
      }

      if (s.minY < iyMin) {
         pieces.add(new AncientGeometry.Aabb(ixMin, s.minY, s.minZ, ixMax, iyMin, s.maxZ));
      }

      if (iyMax < s.maxY) {
         pieces.add(new AncientGeometry.Aabb(ixMin, iyMax, s.minZ, ixMax, s.maxY, s.maxZ));
      }

      if (s.minZ < izMin) {
         pieces.add(new AncientGeometry.Aabb(ixMin, iyMin, s.minZ, ixMax, iyMax, izMin));
      }

      if (izMax < s.maxZ) {
         pieces.add(new AncientGeometry.Aabb(ixMin, iyMin, izMax, ixMax, iyMax, s.maxZ));
      }

      return pieces;
   }

   public static boolean joinIsNotEmpty(AncientGeometry.VoxelShape shape1, AncientGeometry.VoxelShape shape2, boolean onlySecond) {
      return onlySecond ? shape1.joinIsNotEmptyOnlySecond(shape2) : shape2.joinIsNotEmptyOnlySecond(shape1);
   }

   public static final class Aabb {
      public double minX;
      public double minY;
      public double minZ;
      public double maxX;
      public double maxY;
      public double maxZ;

      public Aabb(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
         this.minX = minX;
         this.minY = minY;
         this.minZ = minZ;
         this.maxX = maxX;
         this.maxY = maxY;
         this.maxZ = maxZ;
      }

      public static AncientGeometry.Aabb of(AncientGeometry.BoundingBox bb) {
         return new AncientGeometry.Aabb(bb.minX, bb.minY, bb.minZ, bb.maxX + 1, bb.maxY + 1, bb.maxZ + 1);
      }

      public AncientGeometry.Aabb deflate(double amount) {
         return new AncientGeometry.Aabb(this.minX + amount, this.minY + amount, this.minZ + amount, this.maxX - amount, this.maxY - amount, this.maxZ - amount);
      }

      public boolean intersects(AncientGeometry.Aabb o) {
         return this.minX < o.maxX && this.maxX > o.minX && this.minY < o.maxY && this.maxY > o.minY && this.minZ < o.maxZ && this.maxZ > o.minZ;
      }

      public boolean containsPoint(double x, double y, double z) {
         return this.minX <= x && x < this.maxX && this.minY <= y && y < this.maxY && this.minZ <= z && z < this.maxZ;
      }
   }

   public static final class BoundingBox {
      public int minX;
      public int minY;
      public int minZ;
      public int maxX;
      public int maxY;
      public int maxZ;

      public BoundingBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
         this.minX = minX;
         this.minY = minY;
         this.minZ = minZ;
         this.maxX = maxX;
         this.maxY = maxY;
         this.maxZ = maxZ;
      }

      public static AncientGeometry.BoundingBox fromCorners(int[] p0, int[] p1) {
         return new AncientGeometry.BoundingBox(
            Math.min(p0[0], p1[0]), Math.min(p0[1], p1[1]), Math.min(p0[2], p1[2]), Math.max(p0[0], p1[0]), Math.max(p0[1], p1[1]), Math.max(p0[2], p1[2])
         );
      }

      public AncientGeometry.BoundingBox moved(int dx, int dy, int dz) {
         return new AncientGeometry.BoundingBox(this.minX + dx, this.minY + dy, this.minZ + dz, this.maxX + dx, this.maxY + dy, this.maxZ + dz);
      }

      public boolean isInside(int x, int y, int z) {
         return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ && y >= this.minY && y <= this.maxY;
      }

      public boolean isInsidePos(int[] pos) {
         return this.isInside(pos[0], pos[1], pos[2]);
      }

      public int[] toTuple() {
         return new int[]{this.minX, this.minY, this.minZ, this.maxX, this.maxY, this.maxZ};
      }
   }

   public static final class VoxelShape {
      public List<AncientGeometry.Aabb> aabbs;

      public VoxelShape(List<AncientGeometry.Aabb> aabbs) {
         this.aabbs = aabbs;
      }

      public static AncientGeometry.VoxelShape create(AncientGeometry.Aabb aabb) {
         List<AncientGeometry.Aabb> l = new ArrayList<>();
         l.add(aabb);
         return new AncientGeometry.VoxelShape(l);
      }

      public static AncientGeometry.VoxelShape empty() {
         return new AncientGeometry.VoxelShape(new ArrayList<>());
      }

      public boolean isEmpty() {
         return this.aabbs.isEmpty();
      }

      public boolean joinIsNotEmptyOnlySecond(AncientGeometry.VoxelShape other) {
         for (AncientGeometry.Aabb o : other.aabbs) {
            if (!this.fullyCovers(o)) {
               return true;
            }
         }

         return false;
      }

      private boolean fullyCovers(AncientGeometry.Aabb target) {
         int txMin = (int)Math.floor(target.minX);
         int tyMin = (int)Math.floor(target.minY);
         int tzMin = (int)Math.floor(target.minZ);
         int txMax = (int)Math.ceil(target.maxX) - 1;
         int tyMax = (int)Math.ceil(target.maxY) - 1;
         int tzMax = (int)Math.ceil(target.maxZ) - 1;

         for (int x = txMin; x <= txMax; x++) {
            for (int y = tyMin; y <= tyMax; y++) {
               for (int z = tzMin; z <= tzMax; z++) {
                  boolean covered = false;

                  for (AncientGeometry.Aabb s : this.aabbs) {
                     if (s.minX <= x && x < s.maxX && s.minY <= y && y < s.maxY && s.minZ <= z && z < s.maxZ) {
                        covered = true;
                        break;
                     }
                  }

                  if (!covered) {
                     return false;
                  }
               }
            }
         }

         return true;
      }

      public AncientGeometry.VoxelShape joinOnlyFirst(AncientGeometry.VoxelShape other) {
         List<AncientGeometry.Aabb> result = new ArrayList<>(this.aabbs);

         for (AncientGeometry.Aabb o : other.aabbs) {
            List<AncientGeometry.Aabb> next = new ArrayList<>();

            for (AncientGeometry.Aabb s : result) {
               if (!s.intersects(o)) {
                  next.add(s);
               } else {
                  next.addAll(AncientGeometry.subtractAabb(s, o));
               }
            }

            result = next;
         }

         return new AncientGeometry.VoxelShape(result);
      }
   }
}

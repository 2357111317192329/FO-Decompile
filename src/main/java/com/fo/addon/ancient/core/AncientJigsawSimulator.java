package com.fo.addon.ancient.core;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

public final class AncientJigsawSimulator {
   public static final int MAX_DEPTH = 7;
   private static final int MAX_DISTANCE = 116;

   private AncientJigsawSimulator() {
   }

   public static List<AncientJigsawSimulator.Piece> simulate(long worldSeed, int chunkX, int chunkZ, Path structureDir, Path poolDir) {
      return simulate(worldSeed, chunkX, chunkZ, AncientResourceSource.directory(structureDir), AncientResourceSource.directory(poolDir));
   }

   public static List<AncientJigsawSimulator.Piece> simulate(
      long worldSeed, int chunkX, int chunkZ, AncientResourceSource structureSource, AncientResourceSource poolSource
   ) {
      AncientRandom rng = new AncientRandom(0L);
      rng.setLargeFeatureSeed(worldSeed, chunkX, chunkZ);
      int centerRotation = rng.nextInt(4);
      AncientPool startPool = AncientPool.load("minecraft:ancient_city/city_center", poolSource);
      int centerIdx = rng.nextInt(startPool.elements.size());
      AncientPool.PoolElement centerElement = startPool.elements.get(centerIdx);
      int[] position = new int[]{chunkX * 16, -27, chunkZ * 16};
      List<AncientJigsawSimulator.Jigsaw> centerJigsaws = shuffledJigsawBlocks(centerElement, position, centerRotation, rng, structureSource);
      int[] anchoredPos = null;

      for (AncientJigsawSimulator.Jigsaw j : centerJigsaws) {
         if (j.name().equals("minecraft:city_anchor")) {
            anchoredPos = j.pos();
            break;
         }
      }

      if (anchoredPos == null) {
         return new ArrayList<>();
      }

      AncientTemplate centerTpl = AncientTemplate.load(centerElement.location, structureSource);
      if (centerTpl == null) {
         return new ArrayList<>();
      }

      int[] anchorLocal = null;

      for (AncientTemplate.JigsawBlock jb : centerTpl.jigsawBlocks) {
         if (jb.name().equals("minecraft:city_anchor")) {
            anchorLocal = jb.pos();
            break;
         }
      }

      if (anchorLocal == null) {
         return new ArrayList<>();
      }

      int[] rotatedAnchor = AncientGeometry.transform(anchorLocal, centerRotation);
      int[] adjustedPos = new int[]{position[0] - rotatedAnchor[0], position[1] - rotatedAnchor[1], position[2] - rotatedAnchor[2]};
      AncientGeometry.BoundingBox centerBb = templateBoundingBox(adjustedPos, centerRotation, centerTpl.size);
      int gld = 1;
      int[] centerPos = new int[]{adjustedPos[0], adjustedPos[1] - gld, adjustedPos[2]};
      centerBb = centerBb.moved(0, -gld, 0);
      AncientJigsawSimulator.Piece centerPiece = new AncientJigsawSimulator.Piece(centerElement, centerPos, centerRotation, centerBb, 0, gld);
      List<AncientJigsawSimulator.Piece> pieces = new ArrayList<>();
      pieces.add(centerPiece);
      AncientGeometry.Aabb allowed = new AncientGeometry.Aabb(
         position[0] - 116,
         Math.max(position[1] - 116, -64),
         position[2] - 116,
         position[0] + 116 + 1,
         Math.min(position[1] + 116 + 1, 320),
         position[2] + 116 + 1
      );
      AncientGeometry.VoxelShape ctxFree = AncientGeometry.VoxelShape.create(allowed)
         .joinOnlyFirst(AncientGeometry.VoxelShape.create(AncientGeometry.Aabb.of(centerBb)));
      AncientJigsawSimulator.Holder ctxFreeHolder = new AncientJigsawSimulator.Holder(ctxFree);
      Deque<AncientJigsawSimulator.State> queue = new ArrayDeque<>();
      queue.add(new AncientJigsawSimulator.State(centerPiece, ctxFreeHolder, 0));

      while (!queue.isEmpty()) {
         AncientJigsawSimulator.State st = queue.poll();
         tryPlacingChildren(st.piece, st.free, st.depth, rng, pieces, queue, structureSource, poolSource);
      }

      return pieces;
   }

   private static void tryPlacingChildren(
      AncientJigsawSimulator.Piece sourcePiece,
      AncientJigsawSimulator.Holder contextFree,
      int depth,
      AncientRandom rng,
      List<AncientJigsawSimulator.Piece> pieces,
      Deque<AncientJigsawSimulator.State> queue,
      AncientResourceSource structureSource,
      AncientResourceSource poolSource
   ) {
      AncientPool.PoolElement sourceElement = sourcePiece.element;
      int[] sourceBoxPos = sourcePiece.position;
      int sourceRotation = sourcePiece.rotation;
      boolean sourceRigid = sourceElement.isRigid();
      AncientJigsawSimulator.Holder sourceFree = new AncientJigsawSimulator.Holder(null);
      AncientGeometry.BoundingBox sourceBb = sourcePiece.bb;
      int sourceBoxY = sourceBb.minY;

      for (AncientJigsawSimulator.Jigsaw sourceJigsaw : shuffledJigsawBlocks(sourceElement, sourceBoxPos, sourceRotation, rng, structureSource)) {
         int[] sourceJigsawPos = sourceJigsaw.pos();
         String sourceOrient = sourceJigsaw.orientation();
         int[] sourceDir = AncientGeometry.DIR_VEC.get(AncientGeometry.getFront(sourceOrient));
         int[] targetJigsawPos = new int[]{sourceJigsawPos[0] + sourceDir[0], sourceJigsawPos[1] + sourceDir[1], sourceJigsawPos[2] + sourceDir[2]};
         boolean attachInside = sourceBb.isInsidePos(targetJigsawPos);
         AncientJigsawSimulator.Holder childrenFree;
         if (attachInside) {
            childrenFree = sourceFree;
            if (childrenFree.value == null) {
               childrenFree.value = AncientGeometry.VoxelShape.create(AncientGeometry.Aabb.of(sourceBb));
            }
         } else {
            childrenFree = contextFree;
         }

         String poolName = sourceJigsaw.pool();
         if (poolName != null && !poolName.isEmpty()) {
            List<AncientPool.PoolElement> targetPieces = new ArrayList<>();
            if (depth != 7) {
               targetPieces.addAll(AncientGeometry.shuffledCopy(AncientPool.load(poolName, poolSource).elements, rng));
            }

            String fallbackName = AncientPool.load(poolName, poolSource).fallback;
            targetPieces.addAll(AncientGeometry.shuffledCopy(AncientPool.load(fallbackName, poolSource).elements, rng));
            String targetName = sourceJigsaw.target();
            boolean placed = false;

            for (AncientPool.PoolElement targetElement : targetPieces) {
               if (placed || "empty".equals(targetElement.type)) {
                  break;
               }

               int[] rotations = AncientGeometry.rotationGetShuffled(rng);

               for (int targetRotation : rotations) {
                  if (placed) {
                     break;
                  }

                  for (AncientJigsawSimulator.Jigsaw targetJigsaw : shuffledJigsawBlocks(
                     targetElement, new int[]{0, 0, 0}, targetRotation, rng, structureSource
                  )) {
                     if (placed) {
                        break;
                     }

                     if (AncientGeometry.canAttach(sourceOrient, targetName, sourceJigsaw.joint(), targetJigsaw.orientation(), targetJigsaw.name())) {
                        int[] targetJigsawLocalPos = targetJigsaw.pos();
                        int[] rawTargetBoxPos = new int[]{
                           targetJigsawPos[0] - targetJigsawLocalPos[0],
                           targetJigsawPos[1] - targetJigsawLocalPos[1],
                           targetJigsawPos[2] - targetJigsawLocalPos[2]
                        };
                        AncientGeometry.BoundingBox rawTargetBb = elementBoundingBox(targetElement, rawTargetBoxPos, targetRotation, structureSource);
                        int rawTargetY = rawTargetBb.minY;
                        boolean targetRigid = targetElement.isRigid();
                        int targetJigsawLocalY = targetJigsawLocalPos[1];
                        int sourceJigsawLocalY = sourceJigsawPos[1] - sourceBoxY;
                        int deltaY = sourceJigsawLocalY - targetJigsawLocalY + sourceDir[1];
                        int targetBoxY = sourceRigid ? sourceBoxY + deltaY : rawTargetY;
                        int yOffset = targetBoxY - rawTargetY;
                        AncientGeometry.BoundingBox targetBb = rawTargetBb.moved(0, yOffset, 0);
                        int[] targetBoxPos = new int[]{rawTargetBoxPos[0], rawTargetBoxPos[1] + yOffset, rawTargetBoxPos[2]};
                        AncientGeometry.Aabb targetAabb = AncientGeometry.Aabb.of(targetBb).deflate(0.25);
                        AncientGeometry.VoxelShape targetShape = AncientGeometry.VoxelShape.create(targetAabb);
                        if (!AncientGeometry.joinIsNotEmpty(childrenFree.value, targetShape, true)) {
                           childrenFree.value = childrenFree.value.joinOnlyFirst(AncientGeometry.VoxelShape.create(AncientGeometry.Aabb.of(targetBb)));
                           int sourceGld = sourcePiece.groundLevelDelta;
                           int targetGld = targetRigid ? sourceGld - deltaY : 0;
                           AncientJigsawSimulator.Piece targetPiece = new AncientJigsawSimulator.Piece(
                              targetElement, targetBoxPos, targetRotation, targetBb, depth + 1, targetGld
                           );
                           pieces.add(targetPiece);
                           if (depth + 1 > 7) {
                              placed = true;
                           } else {
                              queue.add(new AncientJigsawSimulator.State(targetPiece, childrenFree, depth + 1));
                              placed = true;
                           }
                           break;
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static List<AncientJigsawSimulator.Jigsaw> shuffledJigsawBlocks(
      AncientPool.PoolElement element, int[] position, int rotation, AncientRandom rng, AncientResourceSource structureSource
   ) {
      switch (element.type) {
         case "empty":
            return new ArrayList<>();
         case "feature":
            List<AncientJigsawSimulator.Jigsaw> l = new ArrayList<>();
            l.add(new AncientJigsawSimulator.Jigsaw(position, new int[]{0, 0, 0}, "down_south", "minecraft:bottom", "", "minecraft:empty", "rollable", 0));
            return l;
         case "list":
            if (!element.children.isEmpty()) {
               return shuffledJigsawBlocks(element.children.get(0), position, rotation, rng, structureSource);
            }

            return new ArrayList<>();
         case "single":
            AncientTemplate tpl = AncientTemplate.load(element.location, structureSource);
            if (tpl == null) {
               return new ArrayList<>();
            }

            List<AncientJigsawSimulator.Jigsaw> jigsaws = new ArrayList<>();

            for (AncientTemplate.JigsawBlock jb : tpl.jigsawBlocks) {
               int[] world = AncientGeometry.transform(jb.pos(), rotation);
               world = new int[]{world[0] + position[0], world[1] + position[1], world[2] + position[2]};
               String orient = AncientGeometry.rotateOrientation(jb.orientation(), rotation);
               jigsaws.add(new AncientJigsawSimulator.Jigsaw(world, jb.pos(), orient, jb.name(), jb.target(), jb.pool(), jb.joint(), jb.placementPriority()));
            }

            List<AncientJigsawSimulator.Jigsaw> shuffled = new ArrayList<>(jigsaws);

            for (int i = shuffled.size(); i > 1; i--) {
               int j = rng.nextInt(i);
               AncientJigsawSimulator.Jigsaw tmp = shuffled.get(i - 1);
               shuffled.set(i - 1, shuffled.get(j));
               shuffled.set(j, tmp);
            }

            shuffled.sort(Comparator.comparingInt(AncientJigsawSimulator.Jigsaw::placementPriority).reversed());
            return shuffled;
         default:
            return new ArrayList<>();
      }
   }

   private static AncientGeometry.BoundingBox elementBoundingBox(
      AncientPool.PoolElement element, int[] position, int rotation, AncientResourceSource structureSource
   ) {
      switch (element.type) {
         case "single":
            AncientTemplate tpl = AncientTemplate.load(element.location, structureSource);
            if (tpl == null) {
               return pointBb(position);
            }

            return templateBoundingBox(position, rotation, tpl.size);
         case "list":
            List<AncientGeometry.BoundingBox> boxes = new ArrayList<>();

            for (AncientPool.PoolElement e : element.children) {
               if (!"empty".equals(e.type)) {
                  boxes.add(elementBoundingBox(e, position, rotation, structureSource));
               }
            }

            if (boxes.isEmpty()) {
               return pointBb(position);
            } else {
               AncientGeometry.BoundingBox r = boxes.get(0);
               int minX = r.minX;
               int minY = r.minY;
               int minZ = r.minZ;
               int maxX = r.maxX;
               int maxY = r.maxY;
               int maxZ = r.maxZ;

               for (AncientGeometry.BoundingBox b : boxes) {
                  minX = Math.min(minX, b.minX);
                  minY = Math.min(minY, b.minY);
                  minZ = Math.min(minZ, b.minZ);
                  maxX = Math.max(maxX, b.maxX);
                  maxY = Math.max(maxY, b.maxY);
                  maxZ = Math.max(maxZ, b.maxZ);
               }

               return new AncientGeometry.BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
            }
         default:
            return pointBb(position);
      }
   }

   private static AncientGeometry.BoundingBox templateBoundingBox(int[] position, int rotation, int[] size) {
      int[] delta = new int[]{size[0] - 1, size[1] - 1, size[2] - 1};
      int[] corner1 = AncientGeometry.transform(new int[]{0, 0, 0}, rotation);
      int[] corner2 = AncientGeometry.transform(delta, rotation);
      return AncientGeometry.BoundingBox.fromCorners(corner1, corner2).moved(position[0], position[1], position[2]);
   }

   private static AncientGeometry.BoundingBox pointBb(int[] position) {
      return new AncientGeometry.BoundingBox(position[0], position[1], position[2], position[0], position[1], position[2]);
   }

   private static final class Holder {
      AncientGeometry.VoxelShape value;

      Holder(AncientGeometry.VoxelShape v) {
         this.value = v;
      }
   }

   public record Jigsaw(int[] pos, int[] localPos, String orientation, String name, String target, String pool, String joint, int placementPriority) {
   }

   public static final class Piece {
      public final AncientPool.PoolElement element;
      public final int[] position;
      public final int rotation;
      public final AncientGeometry.BoundingBox bb;
      public final int depth;
      public final int groundLevelDelta;

      public Piece(AncientPool.PoolElement element, int[] position, int rotation, AncientGeometry.BoundingBox bb, int depth, int groundLevelDelta) {
         this.element = element;
         this.position = position;
         this.rotation = rotation;
         this.bb = bb;
         this.depth = depth;
         this.groundLevelDelta = groundLevelDelta;
      }

      public String location() {
         switch (this.element.type) {
            case "single":
               return this.element.location;
            case "feature":
               return "minecraft:feature";
            case "empty":
               return "minecraft:empty";
            case "list":
               return !this.element.children.isEmpty() && "single".equals(this.element.children.get(0).type)
                  ? this.element.children.get(0).location
                  : "minecraft:list";
            default:
               return "unknown";
         }
      }
   }

   private static final class State {
      final AncientJigsawSimulator.Piece piece;
      final AncientJigsawSimulator.Holder free;
      final int depth;

      State(AncientJigsawSimulator.Piece p, AncientJigsawSimulator.Holder f, int d) {
         this.piece = p;
         this.free = f;
         this.depth = d;
      }
   }
}

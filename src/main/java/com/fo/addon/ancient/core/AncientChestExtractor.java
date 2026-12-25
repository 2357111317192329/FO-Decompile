package com.fo.addon.ancient.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AncientChestExtractor {
   private static final Set<String> RANDOMIZABLE = buildRandomizable();

   private AncientChestExtractor() {
   }

   private static Set<String> buildRandomizable() {
      Set<String> s = new HashSet<>();
      s.add("minecraft:chest");
      s.add("minecraft:trapped_chest");
      s.add("minecraft:barrel");
      s.add("minecraft:shulker_box");
      s.add("minecraft:dispenser");
      s.add("minecraft:dropper");
      s.add("minecraft:hopper");
      s.add("minecraft:brewing_stand");
      s.add("minecraft:furnace");
      s.add("minecraft:blast_furnace");
      s.add("minecraft:smoker");

      for (String c : new String[]{
         "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
      }) {
         s.add("minecraft:" + c + "_shulker_box");
      }

      return s;
   }

   public static List<AncientChestExtractor.Chest> extract(List<AncientJigsawSimulator.Piece> pieces, long worldSeed, Path structureDir) {
      return extract(pieces, worldSeed, AncientResourceSource.directory(structureDir));
   }

   public static List<AncientChestExtractor.Chest> extract(List<AncientJigsawSimulator.Piece> pieces, long worldSeed, AncientResourceSource structureSource) {
      Map<Long, List<AncientChestExtractor.Raw>> byChunk = new LinkedHashMap<>();
      Map<Long, int[]> chunkKeys = new LinkedHashMap<>();
      Iterator keys = pieces.iterator();

      while (true) {
         AncientJigsawSimulator.Piece piece;
         AncientTemplate tpl;
         while (true) {
            if (!keys.hasNext()) {
               List<Long> keysx = new ArrayList<>(byChunk.keySet());
               keysx.sort(Comparator.<Long>comparingInt(k -> chunkKeys.get(k)[0]).thenComparingInt(k -> chunkKeys.get(k)[1]));
               List<AncientChestExtractor.Chest> result = new ArrayList<>();

               for (long key : keysx) {
                  int[] cxz = chunkKeys.get(key);
                  AncientXoroshiro.WorldgenRandom rng = new AncientXoroshiro.WorldgenRandom();
                  long decorationSeed = rng.setDecorationSeed(worldSeed, cxz[0] * 16, cxz[1] * 16);
                  rng.setFeatureSeed(decorationSeed, 0, 7);

                  for (AncientChestExtractor.Raw c : byChunk.get(key)) {
                     c.seed = rng.nextLong();
                  }

                  for (AncientChestExtractor.Raw c : byChunk.get(key)) {
                     if (c.lootTable != null && !c.lootTable.isEmpty()) {
                        result.add(new AncientChestExtractor.Chest(c.x, c.y, c.z, c.seed, c.lootTable));
                     }
                  }
               }

               return result;
            }

            piece = (AncientJigsawSimulator.Piece)keys.next();
            String loc = piece.location();
            if (!loc.equals("minecraft:empty") && !loc.equals("minecraft:feature") && !loc.equals("unknown")) {
               if (loc.equals("minecraft:list")) {
                  if (piece.element.children.isEmpty()) {
                     continue;
                  }

                  tpl = AncientTemplate.load(piece.element.children.get(0).location, structureSource);
                  break;
               }

               tpl = AncientTemplate.load(loc, structureSource);
               break;
            }
         }

         if (tpl != null) {
            List<Map<String, Object>> containers = new ArrayList<>();

            for (Map<String, Object> b : tpl.blocks) {
               if (b.containsKey("nbt")) {
                  containers.add(b);
               }
            }

            containers.sort(
               Comparator.<Map<String, Object>>comparingInt(b -> posOf((Map<String, Object>)b)[1])
                  .thenComparingInt(b -> posOf((Map<String, Object>)b)[0])
                  .thenComparingInt(b -> posOf((Map<String, Object>)b)[2])
            );

            for (Map<String, Object> b : containers) {
               int si = b.get("state") instanceof Number n ? n.intValue() : 0;
               Map<String, Object> state = si >= 0 && si < tpl.palette.size() ? tpl.palette.get(si) : Map.of();
               String name = state.get("Name") instanceof String s ? s : "";
               if (RANDOMIZABLE.contains(name)) {
                  int[] lp = posOf(b);
                  int[] w = AncientGeometry.transform(lp, piece.rotation);
                  int wx = w[0] + piece.position[0];
                  int wy = w[1] + piece.position[1];
                  int wz = w[2] + piece.position[2];
                  Map<String, Object> nbt = (Map<String, Object>)(b.get("nbt") instanceof Map<?, ?> m ? m : Map.of());
                  String lt = nbt.get("LootTable") instanceof String s ? s : "";
                  int cx = wx >> 4;
                  int cz = wz >> 4;
                  long key = (long)cx << 32 ^ cz & 4294967295L;
                  AncientChestExtractor.Raw raw = new AncientChestExtractor.Raw();
                  raw.x = wx;
                  raw.y = wy;
                  raw.z = wz;
                  raw.chunkX = cx;
                  raw.chunkZ = cz;
                  raw.lootTable = lt;
                  byChunk.computeIfAbsent(key, k -> new ArrayList<>()).add(raw);
                  chunkKeys.put(key, new int[]{cx, cz});
               }
            }
         }
      }
   }

   private static int[] posOf(Map<String, Object> block) {
      int[] p = new int[]{0, 0, 0};
      if (block.get("pos") instanceof List<?> pl) {
         for (int i = 0; i < 3 && i < pl.size(); i++) {
            p[i] = ((Number)pl.get(i)).intValue();
         }
      }

      return p;
   }

   public record Chest(int x, int y, int z, long seed, String lootTable) {
   }

   private static final class Raw {
      int x;
      int y;
      int z;
      int chunkX;
      int chunkZ;
      long seed;
      String lootTable;
   }
}

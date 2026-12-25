package com.fo.addon.ancient.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class AncientTemplate {
   public final int[] size;
   public final List<AncientTemplate.JigsawBlock> jigsawBlocks;
   public final List<Map<String, Object>> palette;
   public final List<Map<String, Object>> blocks;
   private static final ConcurrentHashMap<String, Optional<AncientTemplate>> CACHE = new ConcurrentHashMap<>();

   private AncientTemplate(int[] size, List<AncientTemplate.JigsawBlock> jigsawBlocks, List<Map<String, Object>> palette, List<Map<String, Object>> blocks) {
      this.size = size;
      this.jigsawBlocks = jigsawBlocks;
      this.palette = palette;
      this.blocks = blocks;
   }

   public static void clearCache() {
      CACHE.clear();
   }

   public static AncientTemplate load(String location, Path structureDir) {
      return load(location, AncientResourceSource.directory(structureDir));
   }

   public static AncientTemplate load(String location, AncientResourceSource source) {
      String key = source.id() + "|" + location;
      Optional<AncientTemplate> cached = CACHE.get(key);
      if (cached != null) {
         return cached.orElse(null);
      }

      AncientTemplate parsed = parse(location, source);
      Optional<AncientTemplate> prev = CACHE.putIfAbsent(key, Optional.ofNullable(parsed));
      return prev != null ? prev.orElse(null) : parsed;
   }

   private static AncientTemplate parse(String location, AncientResourceSource source) {
      String relative = location.replace("minecraft:", "") + ".nbt";

      byte[] raw;
      try (InputStream in = source.open(relative)) {
         if (in == null) {
            return null;
         }

         raw = in.readAllBytes();
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }

      Map<String, Object> nbt = (Map<String, Object>)AncientNbt.read(raw);
      List<Map<String, Object>> blocks = castList(nbt.get("blocks"));
      List<Map<String, Object>> palette = castList(nbt.get("palette"));
      int[] size = new int[]{1, 1, 1};
      if (nbt.get("size") instanceof List<?> sz) {
         for (int i = 0; i < 3 && i < sz.size(); i++) {
            size[i] = ((Number)sz.get(i)).intValue();
         }
      }

      List<AncientTemplate.JigsawBlock> jigsaws = new ArrayList<>();

      for (Map<String, Object> block : blocks) {
         int stateIdx = block.get("state") instanceof Number n ? n.intValue() : 0;
         Map<String, Object> state = stateIdx >= 0 && stateIdx < palette.size() ? palette.get(stateIdx) : Map.of();
         if ("minecraft:jigsaw".equals(state.get("Name"))) {
            Map<String, Object> nbtData = (Map<String, Object>)(block.get("nbt") instanceof Map<?, ?> m ? m : Map.of());
            Map<String, Object> props = (Map<String, Object>)(state.get("Properties") instanceof Map<?, ?> pm ? pm : Map.of());
            int[] p = new int[]{0, 0, 0};
            if (block.get("pos") instanceof List<?> pl) {
               for (int i = 0; i < 3 && i < pl.size(); i++) {
                  p[i] = ((Number)pl.get(i)).intValue();
               }
            }

            jigsaws.add(
               new AncientTemplate.JigsawBlock(
                  p,
                  str(props.get("orientation"), "north_up"),
                  str(nbtData.get("name"), ""),
                  str(nbtData.get("target"), ""),
                  str(nbtData.get("pool"), ""),
                  str(nbtData.get("joint"), "rollable"),
                  nbtData.get("placement_priority") instanceof Number n ? n.intValue() : 0
               )
            );
         }
      }

      return new AncientTemplate(size, jigsaws, palette, blocks);
   }

   private static List<Map<String, Object>> castList(Object o) {
      List<Map<String, Object>> out = new ArrayList<>();
      if (o instanceof List) {
         for (Object e : (List)o) {
            if (e instanceof Map<?, ?> m) {
               out.add((Map<String, Object>)m);
            }
         }
      }

      return out;
   }

   private static String str(Object o, String def) {
      return o instanceof String s ? s : def;
   }

   public record JigsawBlock(int[] pos, String orientation, String name, String target, String pool, String joint, int placementPriority) {
   }
}

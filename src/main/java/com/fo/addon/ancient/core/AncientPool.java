package com.fo.addon.ancient.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class AncientPool {
   public final List<AncientPool.PoolElement> elements;
   public final String fallback;
   private static final ConcurrentHashMap<String, AncientPool> CACHE = new ConcurrentHashMap<>();

   private AncientPool(List<AncientPool.PoolElement> elements, String fallback) {
      this.elements = elements;
      this.fallback = fallback;
   }

   public static void clearCache() {
      CACHE.clear();
   }

   public static AncientPool load(String poolName, Path poolDir) {
      return load(poolName, AncientResourceSource.directory(poolDir));
   }

   public static AncientPool load(String poolName, AncientResourceSource source) {
      String key = source.id() + "|" + poolName;
      AncientPool cached = CACHE.get(key);
      if (cached != null) {
         return cached;
      }

      AncientPool loaded = parse(poolName, source);
      AncientPool prev = CACHE.putIfAbsent(key, loaded);
      return prev != null ? prev : loaded;
   }

   private static AncientPool parse(String poolName, AncientResourceSource source) {
      String relative = poolName.replace("minecraft:", "") + ".json";
      String text = readText(relative, source);
      if (text == null) {
         int slash = relative.indexOf(47);
         if (slash >= 0) {
            text = readText(relative.substring(slash + 1), source);
         }
      }

      if (text == null) {
         return emptyPool();
      }

      Map<String, Object> json = (Map<String, Object>)AncientJson.parse(text);
      List<AncientPool.PoolElement> elements = new ArrayList<>();
      if (json.get("elements") instanceof List<?> entries) {
         for (Object entryObj : entries) {
            if (entryObj instanceof Map<?, ?> entryMap) {
               Map<String, Object> entry = (Map<String, Object>)entryMap;
               int weight = entry.get("weight") instanceof Number n ? n.intValue() : 1;
               if (entry.get("element") instanceof Map<?, ?> elemMap) {
                  Map<String, Object> elem = (Map<String, Object>)elemMap;
                  AncientPool.PoolElement pe = parseElement(elem);

                  for (int i = 0; i < weight; i++) {
                     elements.add(pe);
                  }
               }
            }
         }
      }

      String fallback = json.get("fallback") instanceof String s ? s : "minecraft:empty";
      return new AncientPool(elements, fallback);
   }

   private static String readText(String relative, AncientResourceSource source) {
      try (InputStream in = source.open(relative)) {
         return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }
   }

   private static AncientPool.PoolElement parseElement(Map<String, Object> elem) {
      String etype = elem.get("element_type") instanceof String s ? s : "";
      String projection = elem.get("projection") instanceof String s ? s : "rigid";
      switch (etype) {
         case "minecraft:single_pool_element":
            return new AncientPool.PoolElement("single", elem.get("location") instanceof String s ? s : "", projection, List.of());
         case "minecraft:feature_pool_element":
            return new AncientPool.PoolElement("feature", "", projection, List.of());
         case "minecraft:list_pool_element":
            List<AncientPool.PoolElement> subs = new ArrayList<>();
            Object var7 = elem.get("elements");
            if (var7 instanceof List) {
               for (Object subObj : (List)var7) {
                  if (subObj instanceof Map<?, ?> subMap) {
                     Map<String, Object> sub = (Map<String, Object>)subMap;
                     Map<String, Object> subElem = (Map<String, Object>)(sub.get("element") instanceof Map<?, ?> im ? im : sub);
                     subs.add(parseElement(subElem));
                  }
               }
            }

            return new AncientPool.PoolElement("list", "", projection, subs);
         default:
            return new AncientPool.PoolElement("empty", "", projection, List.of());
      }
   }

   private static AncientPool emptyPool() {
      return new AncientPool(List.of(new AncientPool.PoolElement("empty", "", "rigid", List.of())), "minecraft:empty");
   }

   public static AncientPool empty() {
      return emptyPool();
   }

   public static final class PoolElement {
      public final String type;
      public final String location;
      public final String projection;
      public final List<AncientPool.PoolElement> children;

      public PoolElement(String type, String location, String projection, List<AncientPool.PoolElement> children) {
         this.type = type;
         this.location = location;
         this.projection = projection;
         this.children = children;
      }

      public boolean isRigid() {
         return !"terrain_matching".equals(this.projection);
      }
   }
}

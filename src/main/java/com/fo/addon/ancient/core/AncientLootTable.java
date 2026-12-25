package com.fo.addon.ancient.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AncientLootTable {
   public final String id;
   public final List<AncientLootTable.Pool> pools;

   private AncientLootTable(String id, List<AncientLootTable.Pool> pools) {
      this.id = id;
      this.pools = pools;
   }

   public static AncientLootTable load(String id, AncientResourceSource source) {
      String text;
      try {
         text = source.readText("loot_table/" + id + ".json");
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }

      if (text == null) {
         throw new IllegalStateException("缺少战利品表资源: loot_table/" + id + ".json");
      } else {
         return parse(id, AncientJson.parse(text));
      }
   }

   private static AncientLootTable parse(String id, Object parsed) {
      Map<String, Object> json = parsed instanceof Map ? (Map)parsed : Map.of();
      List<AncientLootTable.Pool> pools = new ArrayList<>();
      if (json.get("pools") instanceof List<?> poolList) {
         for (Object poolObj : poolList) {
            if (poolObj instanceof Map<?, ?> rawPool) {
               Map<String, Object> poolJson = (Map<String, Object>)rawPool;
               List<AncientLootTable.Entry> entries = new ArrayList<>();
               int totalWeight = 0;
               if (poolJson.get("entries") instanceof List<?> entryList) {
                  for (Object entryObj : entryList) {
                     if (entryObj instanceof Map<?, ?> rawEntry) {
                        Map<String, Object> entryJson = (Map<String, Object>)rawEntry;
                        String type = str(entryJson.get("type"), "");
                        String name = str(entryJson.get("name"), "");
                        int weight = intOf(entryJson.get("weight"), 1);
                        List<Map<String, Object>> functions = new ArrayList<>();
                        Object fnObj = entryJson.get("functions");
                        if (fnObj instanceof List) {
                           for (Object f : (List)fnObj) {
                              if (f instanceof Map<?, ?> fm) {
                                 functions.add((Map<String, Object>)fm);
                              }
                           }
                        }

                        entries.add(new AncientLootTable.Entry(type, name, weight, functions));
                        totalWeight += weight;
                     }
                  }
               }

               pools.add(new AncientLootTable.Pool(totalWeight, entries, poolJson.get("rolls")));
            }
         }
      }

      return new AncientLootTable(id, pools);
   }

   private static String str(Object o, String def) {
      return o instanceof String s ? s : def;
   }

   private static int intOf(Object o, int def) {
      return o instanceof Number n ? n.intValue() : def;
   }

   public record Entry(String type, String name, int weight, List<Map<String, Object>> functions) {
   }

   public record Pool(int totalWeight, List<AncientLootTable.Entry> entries, Object rolls) {
   }
}

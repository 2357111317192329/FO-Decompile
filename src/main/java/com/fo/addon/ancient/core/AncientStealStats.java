package com.fo.addon.ancient.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class AncientStealStats {
   public static final String GOLDEN_APPLE_ID = "minecraft:enchanted_golden_apple";
   public static final String SWIFT_SNEAK_ID = "minecraft:swift_sneak";
   private static final int FORMAT_VERSION = 1;
   private static final AncientStealStats INSTANCE = new AncientStealStats();
   private final Map<String, Integer> itemCounts = new LinkedHashMap<>();
   private final Map<String, Map<Integer, Integer>> bookCounts = new LinkedHashMap<>();

   public static AncientStealStats get() {
      return INSTANCE;
   }

   public synchronized void addItem(String itemId, int count) {
      if (itemId != null && count > 0) {
         this.itemCounts.merge(itemId, count, Integer::sum);
      }
   }

   public synchronized void addBook(String enchantId, int level, int count) {
      if (enchantId != null && level > 0 && count > 0) {
         this.bookCounts.computeIfAbsent(enchantId, k -> new LinkedHashMap<>()).merge(level, count, Integer::sum);
      }
   }

   public synchronized int itemCount(String itemId) {
      Integer n = this.itemCounts.get(itemId);
      return n == null ? 0 : n;
   }

   public synchronized int bookCount(String enchantId, int level) {
      Map<Integer, Integer> byLevel = this.bookCounts.get(enchantId);
      if (byLevel == null) {
         return 0;
      }

      Integer n = byLevel.get(level);
      return n == null ? 0 : n;
   }

   public synchronized int distinctItems() {
      return this.itemCounts.size();
   }

   public synchronized void clear() {
      this.itemCounts.clear();
      this.bookCounts.clear();
   }

   public synchronized void replaceWith(AncientStealStats other) {
      this.clear();
      if (other != null) {
         this.itemCounts.putAll(other.itemCounts);

         for (Entry<String, Map<Integer, Integer>> e : other.bookCounts.entrySet()) {
            this.bookCounts.put(e.getKey(), new LinkedHashMap<>(e.getValue()));
         }
      }
   }

   public synchronized String displayHeader() {
      return "您已使用本插件共计获取了";
   }

   public synchronized List<AncientStealStats.StatRow> displayRows() {
      List<AncientStealStats.StatRow> rows = new ArrayList<>(4);
      rows.add(new AncientStealStats.StatRow("附魔金苹果", String.valueOf(this.itemCount("minecraft:enchanted_golden_apple"))));
      rows.add(new AncientStealStats.StatRow("迅捷潜行III", String.valueOf(this.bookCount("minecraft:swift_sneak", 3))));
      if (this.bookCount("minecraft:swift_sneak", 2) > 0) {
         rows.add(new AncientStealStats.StatRow("迅捷潜行II", String.valueOf(this.bookCount("minecraft:swift_sneak", 2))));
      }

      if (this.bookCount("minecraft:swift_sneak", 1) > 0) {
         rows.add(new AncientStealStats.StatRow("迅捷潜行I", String.valueOf(this.bookCount("minecraft:swift_sneak", 1))));
      }

      return rows;
   }

   public synchronized List<String> displayLines() {
      List<String> lines = new ArrayList<>(5);
      lines.add(this.displayHeader());

      for (AncientStealStats.StatRow row : this.displayRows()) {
         lines.add(row.name() + " " + row.value());
      }

      return lines;
   }

   public synchronized String toJson() {
      StringBuilder sb = new StringBuilder(128);
      sb.append("{\"version\":").append(1).append(",\"items\":{");
      boolean first = true;

      for (Entry<String, Integer> e : this.itemCounts.entrySet()) {
         if (e.getValue() > 0) {
            if (!first) {
               sb.append(',');
            }

            first = false;
            sb.append('"').append(escape(e.getKey())).append("\":").append(e.getValue());
         }
      }

      sb.append("},\"books\":{");
      first = true;

      for (Entry<String, Map<Integer, Integer>> e : this.bookCounts.entrySet()) {
         if (!first) {
            sb.append(',');
         }

         first = false;
         sb.append('"').append(escape(e.getKey())).append("\":{");
         boolean firstLevel = true;

         for (Entry<Integer, Integer> lv : e.getValue().entrySet()) {
            if (lv.getValue() > 0) {
               if (!firstLevel) {
                  sb.append(',');
               }

               firstLevel = false;
               sb.append('"').append(lv.getKey()).append("\":").append(lv.getValue());
            }
         }

         sb.append('}');
      }

      sb.append("}}");
      return sb.toString();
   }

   public static AncientStealStats fromJson(String text) {
      AncientStealStats stats = new AncientStealStats();
      if (text != null && !text.isBlank()) {
         Object parsed;
         try {
            parsed = AncientJson.parse(text);
         } catch (RuntimeException e) {
            return stats;
         }

         if (!(parsed instanceof Map<?, ?> root)) {
            return stats;
         } else {
            if (root.get("items") instanceof Map<?, ?> items) {
               for (Entry<?, ?> e : items.entrySet()) {
                  if (e.getValue() instanceof Number n) {
                     stats.addItem(String.valueOf(e.getKey()), n.intValue());
                  }
               }
            }

            if (root.get("books") instanceof Map<?, ?> books) {
               for (Entry<?, ?> e : books.entrySet()) {
                  if (e.getValue() instanceof Map<?, ?> byLevel) {
                     for (Entry<?, ?> lv : byLevel.entrySet()) {
                        if (lv.getValue() instanceof Number n) {
                           int level;
                           try {
                              level = Integer.parseInt(String.valueOf(lv.getKey()));
                           } catch (NumberFormatException ex) {
                              continue;
                           }

                           stats.addBook(String.valueOf(e.getKey()), level, n.intValue());
                        }
                     }
                  }
               }
            }

            return stats;
         }
      } else {
         return stats;
      }
   }

   private static String escape(String s) {
      return s.replace("\\", "\\\\").replace("\"", "\\\"");
   }

   public record StatRow(String name, String value) {
   }
}

package com.fo.addon.ancient.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

public final class AncientChestStore {
   public static final String LABEL_GOLD = "附魔金";
   public static final String LABEL_SWIFT = "迅捷3";
   public static final String LABEL_BOTH = "两者";
   private static final int FORMAT_VERSION = 3;
   private final Map<String, List<AncientChestStore.Mark>> byScope = new LinkedHashMap<>();
   private final Map<String, Long> scopeSeeds = new LinkedHashMap<>();
   private final Map<String, Set<Long>> openedByScope = new LinkedHashMap<>();

   private static long key(int x, int z) {
      return (long)x << 32 | z & 4294967295L;
   }

   public synchronized List<AncientChestStore.Mark> marks(String scope) {
      return new ArrayList<>(this.byScope.getOrDefault(scope, List.of()));
   }

   public synchronized int size(String scope) {
      return this.byScope.getOrDefault(scope, List.of()).size();
   }

   public synchronized boolean isEmpty(String scope) {
      return this.size(scope) == 0;
   }

   public synchronized boolean add(String scope, AncientChestStore.Mark mark) {
      List<AncientChestStore.Mark> list = this.byScope.computeIfAbsent(scope, k -> new ArrayList<>());

      for (int i = 0; i < list.size(); i++) {
         AncientChestStore.Mark old = list.get(i);
         if (old.x() == mark.x() && old.z() == mark.z()) {
            if (old.y() == mark.y() && old.label().equals(mark.label())) {
               return false;
            }

            list.set(i, mark);
            return false;
         }
      }

      list.add(mark);
      return true;
   }

   public synchronized boolean remove(String scope, int x, int z) {
      List<AncientChestStore.Mark> list = this.byScope.get(scope);
      return list == null ? false : list.removeIf(m -> m.x() == x && m.z() == z);
   }

   public synchronized void markOpened(String scope, int x, int z) {
      this.openedByScope.computeIfAbsent(scope, k -> new LinkedHashSet<>()).add(key(x, z));
   }

   public synchronized boolean isOpen(String scope, int x, int z) {
      Set<Long> set = this.openedByScope.get(scope);
      return set != null && set.contains(key(x, z));
   }

   public synchronized int openedCount(String scope) {
      Set<Long> set = this.openedByScope.get(scope);
      return set == null ? 0 : set.size();
   }

   public synchronized boolean isSearchHit(String scope, int x, int z, int radius) {
      int r = Math.max(0, radius);
      long r2 = (long)r * r;

      for (AncientChestStore.Mark m : this.byScope.getOrDefault(scope, List.of())) {
         long dx = (long)m.x() - x;
         long dz = (long)m.z() - z;
         if (dx * dx + dz * dz <= r2) {
            return true;
         }
      }

      Set<Long> opened = this.openedByScope.get(scope);
      if (opened != null) {
         for (long k : opened) {
            long dx = (long)((int)(k >> 32)) - x;
            long dz = (long)((int)k) - z;
            if (dx * dx + dz * dz <= r2) {
               return true;
            }
         }
      }

      return false;
   }

   public synchronized void clearMarks(String scope) {
      this.byScope.remove(scope);
   }

   public synchronized void clear(String scope) {
      this.byScope.remove(scope);
      this.scopeSeeds.remove(scope);
      this.openedByScope.remove(scope);
   }

   public synchronized void setScopeSeed(String scope, long seed) {
      this.scopeSeeds.put(scope, seed);
   }

   public synchronized Long scopeSeed(String scope) {
      return this.scopeSeeds.get(scope);
   }

   public static List<AncientChestStore.Mark> within(List<AncientChestStore.Mark> marks, int px, int py, int pz, int radius) {
      List<AncientChestStore.Mark> out = new ArrayList<>();
      long r2 = (long)radius * radius;

      for (AncientChestStore.Mark m : marks) {
         long dx = (long)m.x() - px;
         long dy = (long)m.y() - py;
         long dz = (long)m.z() - pz;
         if (dx * dx + dy * dy + dz * dz <= r2) {
            out.add(m);
         }
      }

      return out;
   }

   public synchronized String toJson() {
      StringBuilder sb = new StringBuilder(256);
      sb.append("{\"version\":").append(3).append(",\"scopes\":{");
      Set<String> scopeNames = new LinkedHashSet<>();
      scopeNames.addAll(this.byScope.keySet());
      scopeNames.addAll(this.openedByScope.keySet());
      boolean firstScope = true;

      for (String scope : scopeNames) {
         List<AncientChestStore.Mark> marks = this.byScope.get(scope);
         Set<Long> opened = this.openedByScope.get(scope);
         if (marks != null && !marks.isEmpty() || opened != null && !opened.isEmpty()) {
            if (!firstScope) {
               sb.append(',');
            }

            firstScope = false;
            sb.append('"').append(escape(scope)).append("\":{\"seed\":");
            Long seed = this.scopeSeeds.get(scope);
            sb.append(seed == null ? "null" : seed);
            sb.append(",\"marks\":[");
            if (marks != null) {
               for (int i = 0; i < marks.size(); i++) {
                  AncientChestStore.Mark m = marks.get(i);
                  if (i > 0) {
                     sb.append(',');
                  }

                  sb.append("{\"x\":")
                     .append(m.x())
                     .append(",\"y\":")
                     .append(m.y())
                     .append(",\"z\":")
                     .append(m.z())
                     .append(",\"label\":\"")
                     .append(escape(m.label()))
                     .append("\"}");
               }
            }

            sb.append("],\"opened\":[");
            if (opened != null) {
               boolean first = true;

               for (long k : opened) {
                  if (!first) {
                     sb.append(',');
                  }

                  first = false;
                  sb.append('"').append((int)(k >> 32)).append(',').append((int)k).append('"');
               }
            }

            sb.append("]}");
         }
      }

      sb.append("}}");
      return sb.toString();
   }

   public static AncientChestStore fromJson(String text) {
      AncientChestStore store = new AncientChestStore();
      if (text != null && !text.isBlank()) {
         Object parsed;
         try {
            parsed = AncientJson.parse(text);
         } catch (RuntimeException e) {
            return store;
         }

         if (!(parsed instanceof Map<?, ?> root)) {
            return store;
         } else if (!(root.get("scopes") instanceof Map<?, ?> scopes)) {
            return store;
         } else {
            for (Entry<?, ?> e : scopes.entrySet()) {
               String scope = String.valueOf(e.getKey());
               if (e.getValue() instanceof List<?> list) {
                  readMarks(store, scope, list);
               } else if (e.getValue() instanceof Map<?, ?> rawScope) {
                  Map<String, Object> obj = (Map<String, Object>)rawScope;
                  if (obj.get("seed") instanceof Number n) {
                     store.setScopeSeed(scope, n.longValue());
                  }

                  if (obj.get("marks") instanceof List<?> list) {
                     readMarks(store, scope, list);
                  }

                  Object var25 = obj.get("opened");
                  if (var25 instanceof List) {
                     for (Object item : (List)var25) {
                        if (item instanceof String s) {
                           String[] parts = s.split(",");
                           if (parts.length == 2) {
                              try {
                                 store.markOpened(scope, Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()));
                              } catch (NumberFormatException var18) {
                              }
                           }
                        }
                     }
                  }
               }
            }

            return store;
         }
      } else {
         return store;
      }
   }

   private static void readMarks(AncientChestStore store, String scope, List<?> list) {
      for (Object item : list) {
         if (item instanceof Map<?, ?> raw) {
            Map<String, Object> m = (Map<String, Object>)raw;
            String label = m.get("label") instanceof String s ? s : "附魔金";
            store.add(scope, new AncientChestStore.Mark(intOf(m.get("x")), intOf(m.get("y")), intOf(m.get("z")), label));
         }
      }
   }

   private static int intOf(Object o) {
      return o instanceof Number n ? n.intValue() : 0;
   }

   private static String escape(String s) {
      StringBuilder sb = new StringBuilder(s.length() + 8);

      for (int i = 0; i < s.length(); i++) {
         char c = s.charAt(i);
         switch (c) {
            case '\t':
               sb.append("\\t");
               break;
            case '\n':
               sb.append("\\n");
               break;
            case '\r':
               sb.append("\\r");
               break;
            case '"':
               sb.append("\\\"");
               break;
            case '\\':
               sb.append("\\\\");
               break;
            default:
               if (c < ' ') {
                  sb.append(String.format("\\u%04x", Integer.valueOf(c)));
               } else {
                  sb.append(c);
               }
         }
      }

      return sb.toString();
   }

   public record Mark(int x, int y, int z, String label) {
   }
}

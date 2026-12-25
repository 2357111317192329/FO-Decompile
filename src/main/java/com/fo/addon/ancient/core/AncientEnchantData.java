package com.fo.addon.ancient.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

public final class AncientEnchantData {
   private static volatile AncientEnchantData cached;
   private final Map<String, AncientEnchantData.Enchantment> enchants;
   private final Map<String, List<String>> enchantTagsRaw;
   private final Map<String, List<String>> itemTagsRaw;
   private final Map<String, Set<String>> itemTagResolved = new ConcurrentHashMap<>();
   private final Map<String, List<String>> enchantTagResolved = new ConcurrentHashMap<>();
   private final Map<String, Set<String>> exclusiveMembership = new ConcurrentHashMap<>();

   private AncientEnchantData(
      Map<String, AncientEnchantData.Enchantment> enchants, Map<String, List<String>> enchantTagsRaw, Map<String, List<String>> itemTagsRaw
   ) {
      this.enchants = enchants;
      this.enchantTagsRaw = enchantTagsRaw;
      this.itemTagsRaw = itemTagsRaw;
      this.buildExclusiveMembership();
   }

   private void buildExclusiveMembership() {
      for (Entry<String, List<String>> e : this.enchantTagsRaw.entrySet()) {
         if (e.getKey().contains("exclusive_set/")) {
            for (String value : e.getValue()) {
               if (!value.startsWith("#")) {
                  this.exclusiveMembership.computeIfAbsent(value, k -> ConcurrentHashMap.newKeySet()).add(e.getKey());
               }
            }
         }
      }
   }

   public static AncientEnchantData bundled() {
      AncientEnchantData local = cached;
      if (local == null) {
         synchronized (AncientEnchantData.class) {
            local = cached;
            if (local == null) {
               local = load(AncientResourceSource.bundledAncient());
               cached = local;
            }
         }
      }

      return local;
   }

   public static AncientEnchantData load(AncientResourceSource source) {
      Map<String, Object> index = asMap(parse(read(source, "index.json")));
      Map<String, AncientEnchantData.Enchantment> enchants = new LinkedHashMap<>();

      for (Object idObj : asList(index.get("enchantments"))) {
         String id = (String)idObj;
         String name = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
         Map<String, Object> json = asMap(parse(read(source, "enchantment/" + name + ".json")));
         enchants.put(
            id,
            new AncientEnchantData.Enchantment(
               id,
               intOf(json.get("weight"), 1),
               intOf(json.get("max_level"), 1),
               1,
               intOf(asMap(json.get("min_cost")).get("base"), 0),
               intOf(asMap(json.get("min_cost")).get("per_level_above_first"), 0),
               intOf(asMap(json.get("max_cost")).get("base"), 0),
               intOf(asMap(json.get("max_cost")).get("per_level_above_first"), 0),
               strOf(json.get("supported_items"), ""),
               strOf(json.get("exclusive_set"), "")
            )
         );
      }

      Map<String, List<String>> enchantTags = new LinkedHashMap<>();

      for (Object idObj : asList(index.get("enchantmentTags"))) {
         String id = (String)idObj;
         enchantTags.put("#" + id, tagValues(parse(read(source, "tags/enchantment/" + localName(id) + ".json"))));
      }

      Map<String, List<String>> itemTags = new LinkedHashMap<>();

      for (Object idObj : asList(index.get("itemTags"))) {
         String id = (String)idObj;
         itemTags.put("#" + id, tagValues(parse(read(source, "tags/item/" + localName(id) + ".json"))));
      }

      return new AncientEnchantData(enchants, enchantTags, itemTags);
   }

   public static void clearCache() {
      cached = null;
   }

   public AncientEnchantData.Enchantment enchant(String id) {
      return this.enchants.get(id);
   }

   public List<String> allEnchantIds() {
      return new ArrayList<>(this.enchants.keySet());
   }

   public boolean isItemSupported(String itemId, String supportedItems) {
      if (supportedItems == null || supportedItems.isEmpty()) {
         return false;
      } else {
         return supportedItems.startsWith("#") ? this.resolveItemTag(supportedItems).contains(itemId) : supportedItems.equals(itemId);
      }
   }

   public Set<String> resolveItemTag(String tag) {
      return this.itemTagResolved.computeIfAbsent(tag, t -> {
         Set<String> out = new LinkedHashSet<>();
         this.collectItemTag(t, out, new LinkedHashSet<>());
         return out;
      });
   }

   private void collectItemTag(String tag, Set<String> out, Set<String> visiting) {
      if (visiting.add(tag)) {
         for (String v : this.itemTagsRaw.getOrDefault(tag, List.of())) {
            if (v.startsWith("#")) {
               this.collectItemTag(v, out, visiting);
            } else {
               out.add(v);
            }
         }

         visiting.remove(tag);
      }
   }

   public List<String> resolveLevelsSource(Object option, AncientEnchantData.SourceMode mode) {
      return mode == AncientEnchantData.SourceMode.REFERENCE_COMPAT ? this.allEnchantIds() : this.resolveOption(option, mode);
   }

   public List<String> resolveRandomSource(Object option, AncientEnchantData.SourceMode mode) {
      return mode == AncientEnchantData.SourceMode.REFERENCE_COMPAT && option instanceof String s && s.startsWith("#") && this.enchantTagsRaw.containsKey(s)
         ? List.copyOf(this.enchantTagsRaw.get(s))
         : this.resolveOption(option, mode);
   }

   public List<String> resolveOption(Object option, AncientEnchantData.SourceMode mode) {
      if (option == null) {
         return this.allEnchantIds();
      } else if (!(option instanceof List<?> list)) {
         String s = String.valueOf(option);
         return !s.startsWith("#") ? List.of(s) : this.resolveEnchantTag(s);
      } else {
         List<String> out = new ArrayList<>();

         for (Object o : list) {
            out.addAll(this.resolveOption(o, mode));
         }

         return out;
      }
   }

   public List<String> resolveEnchantTag(String tag) {
      return this.enchantTagResolved.computeIfAbsent(tag, t -> {
         List<String> out = new ArrayList<>();
         this.collectEnchantTag(t, out, new LinkedHashSet<>(), new LinkedHashSet<>());
         return out;
      });
   }

   private void collectEnchantTag(String tag, List<String> out, Set<String> seen, Set<String> visiting) {
      if (visiting.add(tag)) {
         for (String v : this.enchantTagsRaw.getOrDefault(tag, List.of())) {
            if (v.startsWith("#")) {
               this.collectEnchantTag(v, out, seen, visiting);
            } else if (seen.add(v)) {
               out.add(v);
            }
         }

         visiting.remove(tag);
      }
   }

   public boolean areCompatible(String a, String b) {
      AncientEnchantData.Enchantment ea = this.enchants.get(a);
      AncientEnchantData.Enchantment eb = this.enchants.get(b);
      if (ea != null && eb != null) {
         String sa = ea.exclusiveSet();
         if (!sa.isEmpty() && sa.equals(eb.exclusiveSet())) {
            return false;
         }

         Set<String> ma = this.exclusiveMembership.get(a);
         if (ma != null && !ma.isEmpty()) {
            Set<String> mb = this.exclusiveMembership.get(b);
            if (mb != null) {
               for (String tag : ma) {
                  if (mb.contains(tag)) {
                     return false;
                  }
               }
            }
         }

         return true;
      } else {
         return true;
      }
   }

   private static String read(AncientResourceSource source, String path) {
      try {
         String text = source.readText(path);
         if (text == null) {
            throw new IllegalStateException("缺少古城数据资源: " + path);
         } else {
            return text;
         }
      } catch (IOException e) {
         throw new UncheckedIOException(e);
      }
   }

   private static Object parse(String text) {
      return AncientJson.parse(text);
   }

   private static String localName(String id) {
      return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
   }

   private static Map<String, Object> asMap(Object o) {
      return o instanceof Map ? (Map)o : Map.of();
   }

   private static List<Object> asList(Object o) {
      return o instanceof List ? (List)o : List.of();
   }

   private static List<String> tagValues(Object parsed) {
      List<String> out = new ArrayList<>();

      for (Object v : asList(asMap(parsed).get("values"))) {
         if (v instanceof String s) {
            out.add(s);
         } else if (v instanceof Map<?, ?> m && m.get("id") instanceof String s) {
            out.add(s);
         }
      }

      return out;
   }

   private static int intOf(Object o, int def) {
      return o instanceof Number n ? n.intValue() : def;
   }

   private static String strOf(Object o, String def) {
      return o instanceof String s ? s : def;
   }

   public record Enchantment(
      String id,
      int weight,
      int maxLevel,
      int minLevel,
      int minCostBase,
      int minCostPerLevel,
      int maxCostBase,
      int maxCostPerLevel,
      String supportedItems,
      String exclusiveSet
   ) {
   }

   public enum SourceMode {
      MC_NATIVE,
      REFERENCE_COMPAT;
   }
}

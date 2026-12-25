package com.fo.addon.ancient.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

public final class AncientSeedStore {
   private static final String FILE_NAME = "fo-ancient-seed.json";
   private static final int FORMAT_VERSION = 1;
   private Long seed;

   public Long seed() {
      return this.seed;
   }

   public void setSeed(Long seed) {
      this.seed = seed;
   }

   public boolean hasSeed() {
      return this.seed != null;
   }

   public String toJson() {
      return "{\"version\":1,\"seed\":" + (this.seed == null ? "null" : this.seed) + "}";
   }

   public static AncientSeedStore fromJson(String text) {
      AncientSeedStore store = new AncientSeedStore();
      if (text != null && !text.isBlank()) {
         try {
            if (AncientJson.parse(text) instanceof Map<?, ?> root && root.get("seed") instanceof Number n) {
               store.seed = n.longValue();
            }
         } catch (RuntimeException var6) {
         }

         return store;
      } else {
         return store;
      }
   }

   private static Path path() {
      return FabricLoader.getInstance().getGameDir().resolve("fo-ancient-seed.json");
   }

   public static AncientSeedStore load() {
      try {
         Path p = path();
         return !Files.exists(p) ? new AncientSeedStore() : fromJson(Files.readString(p, StandardCharsets.UTF_8));
      } catch (IOException | RuntimeException e) {
         return new AncientSeedStore();
      }
   }

   public boolean save() {
      try {
         Files.writeString(path(), this.toJson(), StandardCharsets.UTF_8);
         return true;
      } catch (IOException e) {
         return false;
      }
   }
}

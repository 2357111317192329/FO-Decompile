package com.fo.addon.ancient.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class StealStatsFile {
   private static final String FILE_NAME = "fo-steal-stats.json";

   private StealStatsFile() {
   }

   public static Path path() {
      return FabricLoader.getInstance().getGameDir().resolve("fo-steal-stats.json");
   }

   public static AncientStealStats load() {
      Path path = path();

      try {
         return !Files.exists(path) ? new AncientStealStats() : AncientStealStats.fromJson(Files.readString(path, StandardCharsets.UTF_8));
      } catch (IOException | RuntimeException e) {
         return new AncientStealStats();
      }
   }

   public static boolean save(AncientStealStats stats) {
      if (stats == null) {
         return false;
      }

      try {
         Files.writeString(path(), stats.toJson(), StandardCharsets.UTF_8);
         return true;
      } catch (IOException e) {
         return false;
      }
   }
}

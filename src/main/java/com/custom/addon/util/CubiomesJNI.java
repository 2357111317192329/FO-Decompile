package com.custom.addon.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public class CubiomesJNI {
   private static boolean loaded = false;
   private static Path tempDir;

   public static boolean isLibraryLoaded() {
      return loaded;
   }

   private static void loadFromJarOrSystem() throws IOException {
      String dllName = "CubiomesJNI.dll";
      InputStream jniStream = CubiomesJNI.class.getResourceAsStream("/natives/windows/" + dllName);
      if (jniStream == null) {
         jniStream = CubiomesJNI.class.getResourceAsStream("/" + dllName);
      }

      if (jniStream != null) {
         tempDir = Files.createTempDirectory("cubiomes");
         tempDir.toFile().deleteOnExit();
         InputStream depStream = CubiomesJNI.class.getResourceAsStream("/natives/windows/cubiomes.dll");
         if (depStream == null) {
            depStream = CubiomesJNI.class.getResourceAsStream("/cubiomes.dll");
         }

         if (depStream == null) {
            throw new IOException("Cannot find cubiomes.dll in JAR");
         }

         Path depPath = tempDir.resolve("cubiomes.dll");
         Files.copy(depStream, depPath, StandardCopyOption.REPLACE_EXISTING);
         depStream.close();
         System.load(depPath.toString());
         System.out.println("[CubiomesJNI] Loaded dependency: " + depPath);
         Path jniPath = tempDir.resolve(dllName);
         Files.copy(jniStream, jniPath, StandardCopyOption.REPLACE_EXISTING);
         jniStream.close();
         System.load(jniPath.toString());
         System.out.println("[CubiomesJNI] Loaded from JAR: " + jniPath);
      } else {
         String[] candidates = new String[]{"./CubiomesJNI", "../CubiomesJNI", "../../CubiomesJNI"};

         for (String cand : candidates) {
            try {
               System.load(cand);
               System.out.println("[CubiomesJNI] Loaded from: " + cand);
               return;
            } catch (UnsatisfiedLinkError var9) {
            }
         }

         try {
            System.loadLibrary("CubiomesJNI");
            System.out.println("[CubiomesJNI] Loaded from system library path");
         } catch (UnsatisfiedLinkError e) {
            throw new IOException("Cannot find CubiomesJNI in JAR nor system library path", e);
         }
      }
   }

   public native String getBiomeName(int var1);

   public native boolean isViableAncientCity(long var1, int var3, int var4);

   public native boolean isAncientCityAt(long var1, int var3, int var4);

   public native int getBiomeAt(long var1, int var3, int var4, int var5);

   public native long initGenerator(int var1, long var2);

   public native void freeGenerator(long var1);

   public native long findAncientCity(long var1, int var3, int var4);

   public int[] findCityChunks(long generator, int regionX, int regionZ) {
      long packed = this.findAncientCity(generator, regionX, regionZ);
      if (packed == 0L) {
         return null;
      }

      int chunkX = (int)(packed >> 32);
      int chunkZ = (int)(packed & 4294967295L);
      return new int[]{chunkX >> 4, chunkZ >> 4};
   }

   static {
      try {
         loadFromJarOrSystem();
         loaded = true;
         System.out.println("[CubiomesJNI] Library loaded successfully");
      } catch (Exception e) {
         System.err.println("[CubiomesJNI] Failed to load library: " + e.getMessage());
         loaded = false;
      }
   }
}

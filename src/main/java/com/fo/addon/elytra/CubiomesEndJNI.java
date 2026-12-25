package com.fo.addon.elytra;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class CubiomesEndJNI {
   public static final int MC_1_26_3 = 29;
   public static final int MC_1_21 = 28;
   private static boolean loaded = false;

   public static boolean isLibraryLoaded() {
      return loaded;
   }

   private static void loadFromJarOrSystem() throws IOException {
      boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
      String libName = windows ? "CubiomesEndJNI.dll" : "libCubiomesEndJNI.so";
      String dir = System.getProperty("fo.cubiomesend.dir");
      if (dir != null) {
         Path p = Path.of(dir, libName);
         if (Files.exists(p)) {
            System.load(p.toAbsolutePath().toString());
            System.out.println("[CubiomesEndJNI] Loaded from: " + p);
         } else {
            Path alt = Path.of(dir, windows ? "libCubiomesEndJNI.so" : "CubiomesEndJNI.dll");
            if (Files.exists(alt)) {
               System.load(alt.toAbsolutePath().toString());
               System.out.println("[CubiomesEndJNI] Loaded from: " + alt);
            } else {
               throw new IOException("fo.cubiomesend.dir specified but " + libName + " not found in " + dir);
            }
         }
      } else {
         InputStream stream = CubiomesEndJNI.class.getResourceAsStream("/natives/windows/" + libName);
         if (stream == null && windows) {
            stream = CubiomesEndJNI.class.getResourceAsStream("/natives/windows/CubiomesEndJNI.dll");
         }

         if (stream == null) {
            stream = CubiomesEndJNI.class.getResourceAsStream("/" + libName);
         }

         if (stream == null) {
            throw new IOException("Cannot find " + libName + " in JAR nor system property dir");
         }

         Path tempDir = Files.createTempDirectory("cubiomesend");
         tempDir.toFile().deleteOnExit();
         Path libPath = tempDir.resolve(libName);
         Files.copy(stream, libPath, StandardCopyOption.REPLACE_EXISTING);
         stream.close();
         System.load(libPath.toAbsolutePath().toString());
         System.out.println("[CubiomesEndJNI] Loaded from JAR: " + libPath);
      }
   }

   public static native long initEndLocator(int var0, long var1);

   public static native void freeEndLocator(long var0);

   public static native int getEndCityAt(long var0, int var2, int var3, int[] var4);

   public static native boolean isViableEndCity(long var0, int var2, int var3);

   public static native int getEndCityShip(long var0, int var2, int var3, int[] var4);

   private CubiomesEndJNI() {
   }

   static {
      try {
         loadFromJarOrSystem();
         loaded = true;
         System.out.println("[CubiomesEndJNI] Library loaded successfully");
      } catch (Exception e) {
         System.err.println("[CubiomesEndJNI] Failed to load library: " + e.getMessage());
         loaded = false;
      }
   }
}

package com.fo.addon.ancient.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public interface AncientResourceSource {
   String STRUCTURE_PREFIX = "fo/ancient/structure/";
   String TEMPLATE_POOL_PREFIX = "fo/ancient/template_pool/";
   String ANCIENT_PREFIX = "fo/ancient/";

   String id();

   InputStream open(String var1) throws IOException;

   static AncientResourceSource directory(Path root) {
      return new AncientResourceSource.Directory(root);
   }

   static AncientResourceSource classpath(ClassLoader loader, String prefix) {
      return new AncientResourceSource.Classpath(loader, prefix);
   }

   static AncientResourceSource bundledStructures() {
      return classpath(AncientResourceSource.class.getClassLoader(), "fo/ancient/structure/");
   }

   static AncientResourceSource bundledPools() {
      return classpath(AncientResourceSource.class.getClassLoader(), "fo/ancient/template_pool/");
   }

   static AncientResourceSource bundledAncient() {
      return classpath(AncientResourceSource.class.getClassLoader(), "fo/ancient/");
   }

   static AncientResourceSource bundledLootTables(GameVersionOption option) {
      return classpath(AncientResourceSource.class.getClassLoader(), option.lootTablePrefix());
   }

   default String readText(String relativePath) throws IOException {
      try (InputStream in = this.open(relativePath)) {
         return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }
   }

   final class Classpath implements AncientResourceSource {
      private final ClassLoader loader;
      private final String prefix;

      public Classpath(ClassLoader loader, String prefix) {
         this.loader = loader == null ? AncientResourceSource.class.getClassLoader() : loader;
         this.prefix = prefix == null ? "" : prefix;
      }

      @Override
      public String id() {
         return "classpath:" + this.prefix;
      }

      @Override
      public InputStream open(String relativePath) {
         return this.loader.getResourceAsStream(this.prefix + relativePath);
      }
   }

   final class Directory implements AncientResourceSource {
      private final Path root;

      public Directory(Path root) {
         this.root = root;
      }

      public Path root() {
         return this.root;
      }

      @Override
      public String id() {
         return "dir:" + this.root.toAbsolutePath().normalize();
      }

      @Override
      public InputStream open(String relativePath) throws IOException {
         Path path = this.root.resolve(relativePath);
         return Files.exists(path) ? Files.newInputStream(path) : null;
      }
   }
}

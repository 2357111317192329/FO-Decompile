package com.fo.addon.utils;

import java.util.ArrayDeque;

public final class TeleportFloodDetector {
   private final ArrayDeque<Long> times = new ArrayDeque<>();
   private final long windowMs;
   private final int threshold;

   public TeleportFloodDetector(long windowMs, int threshold) {
      if (windowMs <= 0L) {
         throw new IllegalArgumentException("windowMs must be > 0");
      }

      if (threshold <= 0) {
         throw new IllegalArgumentException("threshold must be > 0");
      }

      this.windowMs = windowMs;
      this.threshold = threshold;
   }

   public synchronized boolean record(long nowMs) {
      this.times.addLast(nowMs);
      this.trim(nowMs);
      return this.times.size() >= this.threshold;
   }

   public synchronized int count(long nowMs) {
      this.trim(nowMs);
      return this.times.size();
   }

   public synchronized void clear() {
      this.times.clear();
   }

   private void trim(long nowMs) {
      while (!this.times.isEmpty() && nowMs - this.times.peekFirst() > this.windowMs) {
         this.times.pollFirst();
      }
   }
}

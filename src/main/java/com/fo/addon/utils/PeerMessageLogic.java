package com.fo.addon.utils;

import java.util.Collection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PeerMessageLogic {
   public static final String DEFAULT_REGEX = "^\ud83d\udce8\\s+([^➡]+?)\\s+➡\\s+(.+)$";
   private static final Pattern TIMESTAMP = Pattern.compile("<\\d{2}:\\d{2}>\\s*");
   private static final Pattern LEADING_DIGITS = Pattern.compile("^(\\d+)");

   private PeerMessageLogic() {
   }

   public static Pattern compileRegex(String regex) {
      try {
         if (regex != null && !regex.isBlank()) {
            return Pattern.compile(regex);
         }
      } catch (Exception var2) {
      }

      return Pattern.compile("^\ud83d\udce8\\s+([^➡]+?)\\s+➡\\s+(.+)$");
   }

   public static PeerMessageLogic.Parsed parsePrivate(String raw, Pattern pattern) {
      if (raw != null && pattern != null) {
         String cleaned = TIMESTAMP.matcher(raw).replaceFirst("").trim();
         Matcher m = pattern.matcher(cleaned);
         if (m.matches() && m.groupCount() >= 2) {
            String sender = m.group(1) == null ? "" : m.group(1).trim();
            String content = m.group(2) == null ? "" : m.group(2).trim();
            return !sender.isEmpty() && !content.isEmpty() ? new PeerMessageLogic.Parsed(sender, content) : null;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   public static PeerMessageLogic.Match matchKeyword(String content, String keyword) {
      if (content != null && keyword != null) {
         String k = keyword.trim();
         if (k.isEmpty()) {
            return PeerMessageLogic.Match.none();
         }

         int idx = content.indexOf(k);
         if (idx < 0) {
            return PeerMessageLogic.Match.none();
         }

         String rest = content.substring(idx + k.length()).trim();
         Matcher m = LEADING_DIGITS.matcher(rest);
         if (m.find()) {
            try {
               return new PeerMessageLogic.Match(true, Integer.parseInt(m.group(1)));
            } catch (NumberFormatException ignored) {
               return new PeerMessageLogic.Match(true, -1);
            }
         } else {
            return new PeerMessageLogic.Match(true, -1);
         }
      } else {
         return PeerMessageLogic.Match.none();
      }
   }

   public static PeerMessageLogic.Match matchRequestKeyword(String content, String keyword) {
      if (content != null && keyword != null) {
         String k = keyword.trim();
         if (k.isEmpty()) {
            return PeerMessageLogic.Match.none();
         }

         String c = content.trim();
         return !c.startsWith(k) ? PeerMessageLogic.Match.none() : matchKeyword(c, k);
      } else {
         return PeerMessageLogic.Match.none();
      }
   }

   public static boolean pullGateOpen(boolean trio, boolean peerMoverConfigured, boolean whitelistNotEmpty) {
      return trio ? peerMoverConfigured : whitelistNotEmpty;
   }

   public static boolean requesterAllowed(String sender, String expectedPartner, Collection<String> whitelist) {
      if (sender != null && !sender.isBlank()) {
         String s = sender.trim();
         if (expectedPartner != null && !expectedPartner.isBlank() && !s.equalsIgnoreCase(expectedPartner.trim())) {
            return false;
         }

         if (whitelist != null && !whitelist.isEmpty()) {
            for (String allowed : whitelist) {
               if (allowed != null && s.equalsIgnoreCase(allowed.trim())) {
                  return true;
               }
            }

            return false;
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   public static boolean pullCooldownElapsed(boolean pullActive, long nowTick, long lastEndTick, int cooldownTicks) {
      return pullActive ? false : nowTick - lastEndTick >= Math.max(0, cooldownTicks);
   }

   public static boolean ackAccepts(PeerMessageLogic.Match ack, int expectedNumber) {
      return ack != null && ack.matched() ? !ack.hasNumber() || ack.number() == expectedNumber : false;
   }

   public static String buildRequest(String keyword, int number) {
      return keyword + number;
   }

   public record Match(boolean matched, int number) {
      public static PeerMessageLogic.Match none() {
         return new PeerMessageLogic.Match(false, -1);
      }

      public boolean hasNumber() {
         return this.number >= 0;
      }
   }

   public record Parsed(String sender, String content) {
   }
}

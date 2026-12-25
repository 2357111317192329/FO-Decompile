package com.fo.addon.utils;

public final class AntiChunkLogic {
   private AntiChunkLogic() {
   }

   public static boolean shouldTrigger(double ahead, int lookahead) {
      return ahead >= 0.0 && ahead <= lookahead;
   }

   public static boolean isClear(double ahead, int lookahead, int resumeMargin) {
      return ahead < 0.0 || ahead > lookahead + resumeMargin;
   }

   public static boolean canEndClimb(int climbTicks, int clearStreak, int minClimbTicks) {
      return climbTicks >= minClimbTicks && clearStreak >= 3;
   }

   public static float stepToward(float current, float target, float speed) {
      float d = target - current;
      return Math.abs(d) <= speed ? target : current + Math.signum(d) * speed;
   }
}

package com.fo.addon.utils;

public final class OpenBoxRetryLogic {
   private OpenBoxRetryLogic() {
   }

   public static OpenBoxRetryLogic.Action decide(boolean nearBox, int failCount, int failLimit) {
      if (!nearBox) {
         return OpenBoxRetryLogic.Action.MOVE_TO;
      } else {
         return failCount >= failLimit ? OpenBoxRetryLogic.Action.SKIP_BOX : OpenBoxRetryLogic.Action.TRY_OPEN;
      }
   }

   public enum Action {
      TRY_OPEN,
      SKIP_BOX,
      MOVE_TO;
   }
}

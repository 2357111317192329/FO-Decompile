package com.fo.addon.utils;

public final class StoreOpenLogic {
   private StoreOpenLogic() {
   }

   public static StoreOpenLogic.Action decide(
      boolean screenOpen, int syncTicks, int syncWait, boolean waitingOpen, int waitTicks, int waitTimeout, int failCount, int failLimit
   ) {
      if (screenOpen) {
         return syncTicks < syncWait ? StoreOpenLogic.Action.SYNC_WAIT : StoreOpenLogic.Action.PROCEED;
      } else if (waitingOpen && waitTicks <= waitTimeout) {
         return StoreOpenLogic.Action.WAIT_OPEN;
      } else {
         return waitingOpen && failCount + 1 >= failLimit ? StoreOpenLogic.Action.GIVE_UP : StoreOpenLogic.Action.RETRY_OPEN;
      }
   }

   public enum Action {
      SYNC_WAIT,
      PROCEED,
      WAIT_OPEN,
      RETRY_OPEN,
      GIVE_UP;
   }
}

package com.fo.addon.utils;

public class RepairLogic {
   private RepairLogic() {
   }

   public static double undamagedPercent(int maxDamage, int damage) {
      if (maxDamage <= 0) {
         return 100.0;
      }

      double pct = 100.0 - (double)damage / maxDamage * 100.0;
      return Math.max(0.0, pct);
   }

   public static boolean armorTooDamaged(int maxDamage, int damage, boolean damageable, double thresholdPercent) {
      return damageable && maxDamage > 0 ? undamagedPercent(maxDamage, damage) < thresholdPercent : false;
   }
}

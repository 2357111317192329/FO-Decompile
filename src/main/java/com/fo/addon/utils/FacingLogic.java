package com.fo.addon.utils;

public final class FacingLogic {
   private FacingLogic() {
   }

   public static float[] yawPitchTo(double targetX, double targetY, double targetZ, double eyeX, double eyeY, double eyeZ) {
      double dx = targetX - eyeX;
      double dy = targetY - eyeY;
      double dz = targetZ - eyeZ;
      double distXZ = Math.sqrt(dx * dx + dz * dz);
      float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, distXZ)));
      return new float[]{yaw, pitch};
   }

   public static int bestFaceIndex(double eyeX, double eyeY, double eyeZ, double centerX, double centerY, double centerZ) {
      double dx = centerX - eyeX;
      double dy = centerY - eyeY;
      double dz = centerZ - eyeZ;
      double adx = Math.abs(dx);
      double ady = Math.abs(dy);
      double adz = Math.abs(dz);
      if (adx >= ady && adx >= adz) {
         return dx < 0.0 ? 5 : 4;
      } else if (adz >= ady && adz >= adx) {
         return dz < 0.0 ? 3 : 2;
      } else {
         return dy < 0.0 ? 1 : 0;
      }
   }
}

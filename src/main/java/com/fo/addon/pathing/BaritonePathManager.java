package com.fo.addon.pathing;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public class BaritonePathManager implements IPathManager {
   private final Object baritone;
   private final Method pathingBehaviorM;
   private final Method isPathingM;
   private final Method cancelEverythingM;
   private final Method customGoalProcessM;
   private final Method setGoalAndPathM;
   private final Method mineProcessM;
   private final Method mineM;
   private final Method followProcessM;
   private final Method pickupM;
   private final Constructor<?> goalXZCtor;
   private final Constructor<?> goalGetToBlockCtor;
   private final Constructor<?> goalNearCtor;
   private Boolean allowBreakBackup;
   private final Method isActiveM;
   private final List<Object[]> avoidanceBackup = new ArrayList<>();

   public static boolean isAvailable() {
      try {
         Class.forName("baritone.api.BaritoneAPI");
         return true;
      } catch (ClassNotFoundException e) {
         return false;
      }
   }

   public BaritonePathManager() throws ReflectiveOperationException {
      if (!isAvailable()) {
         throw new IllegalStateException("Baritone API not available");
      }

      Class<?> api = Class.forName("baritone.api.BaritoneAPI");
      Object provider = api.getMethod("getProvider").invoke(null);
      this.baritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);

      Class<?> pathingBehavior;
      try {
         pathingBehavior = Class.forName("baritone.api.behavior.IPathingBehavior");
      } catch (ClassNotFoundException e) {
         pathingBehavior = Class.forName("baritone.api.pathing.behavior.IPathingBehavior");
      }

      this.pathingBehaviorM = this.baritone.getClass().getMethod("getPathingBehavior");
      this.isPathingM = pathingBehavior.getMethod("isPathing");
      this.cancelEverythingM = pathingBehavior.getMethod("cancelEverything");
      Class<?> customGoalProcess = Class.forName("baritone.api.process.ICustomGoalProcess");
      this.customGoalProcessM = this.baritone.getClass().getMethod("getCustomGoalProcess");
      this.setGoalAndPathM = customGoalProcess.getMethod("setGoalAndPath", Class.forName("baritone.api.pathing.goals.Goal"));
      Class<?> mineProcess = Class.forName("baritone.api.process.IMineProcess");
      this.mineProcessM = this.baritone.getClass().getMethod("getMineProcess");
      this.mineM = mineProcess.getMethod("mine", Block[].class);
      this.isActiveM = mineProcess.getMethod("isActive");
      Class<?> followProcess = Class.forName("baritone.api.process.IFollowProcess");
      this.followProcessM = this.baritone.getClass().getMethod("getFollowProcess");
      this.pickupM = followProcess.getMethod("pickup", Predicate.class);
      this.goalXZCtor = Class.forName("baritone.api.pathing.goals.GoalXZ").getConstructor(int.class, int.class);
      this.goalGetToBlockCtor = Class.forName("baritone.api.pathing.goals.GoalGetToBlock").getConstructor(BlockPos.class);
      this.goalNearCtor = Class.forName("baritone.api.pathing.goals.GoalNear").getConstructor(BlockPos.class, int.class);
   }

   @Override
   public boolean isPathing() {
      try {
         return (Boolean)this.isPathingM.invoke(this.pathingBehaviorM.invoke(this.baritone));
      } catch (ReflectiveOperationException e) {
         return false;
      }
   }

   @Override
   public void stop() {
      try {
         this.cancelEverythingM.invoke(this.pathingBehaviorM.invoke(this.baritone));
      } catch (ReflectiveOperationException var2) {
      }
   }

   @Override
   public void moveTo(BlockPos pos, boolean ignoreY) {
      try {
         Object goal = ignoreY ? this.goalXZCtor.newInstance(pos.getX(), pos.getZ()) : this.goalGetToBlockCtor.newInstance(pos);
         this.setGoalAndPathM.invoke(this.customGoalProcessM.invoke(this.baritone), goal);
      } catch (ReflectiveOperationException e) {
         e.printStackTrace();
      }
   }

   @Override
   public void moveToNear(BlockPos pos, int range) {
      try {
         Object goal = this.goalNearCtor.newInstance(pos, Math.max(0, range));
         this.setGoalAndPathM.invoke(this.customGoalProcessM.invoke(this.baritone), goal);
      } catch (ReflectiveOperationException e) {
         e.printStackTrace();
      }
   }

   @Override
   public void setAllowBreak(boolean allow) {
      try {
         Class<?> api = Class.forName("baritone.api.BaritoneAPI");
         Object settings = api.getMethod("getSettings").invoke(null);
         Object settingObj = settings.getClass().getField("allowBreak").get(settings);
         Field vf = settingObj.getClass().getField("value");
         if (!allow) {
            if (this.allowBreakBackup == null) {
               this.allowBreakBackup = (Boolean)vf.get(settingObj);
            }

            vf.set(settingObj, Boolean.FALSE);
         } else if (this.allowBreakBackup != null) {
            vf.set(settingObj, this.allowBreakBackup);
            this.allowBreakBackup = null;
         }
      } catch (Exception var6) {
      }
   }

   @Override
   public void moveToPrecise(BlockPos pos) {
      try {
         Object goal = this.goalNearCtor.newInstance(pos, 0);
         this.setGoalAndPathM.invoke(this.customGoalProcessM.invoke(this.baritone), goal);
      } catch (ReflectiveOperationException e) {
         e.printStackTrace();
      }
   }

   @Override
   public void mine(Block... blocks) {
      try {
         // Keep the block array as one argument; otherwise Method.invoke spreads it as varargs.
         this.mineM.invoke(this.mineProcessM.invoke(this.baritone), (Object)blocks);
      } catch (ReflectiveOperationException var3) {
      }
   }

   @Override
   public void pickupItems(Predicate<ItemStack> filter) {
      try {
         this.pickupM.invoke(this.followProcessM.invoke(this.baritone), filter);
      } catch (ReflectiveOperationException var3) {
      }
   }

   @Override
   public void protectShulkerBoxes(boolean protect) {
      try {
         Class<?> api = Class.forName("baritone.api.BaritoneAPI");
         Object settings = api.getMethod("getSettings").invoke(null);
         Field f = settings.getClass().getField("blocksToDisallowBreaking");
         Object setting = f.get(settings);
         Field valueField = setting.getClass().getField("value");
         if (protect) {
            Block[] shulkers = new Block[]{
               Blocks.SHULKER_BOX,
               Blocks.WHITE_SHULKER_BOX,
               Blocks.ORANGE_SHULKER_BOX,
               Blocks.MAGENTA_SHULKER_BOX,
               Blocks.LIGHT_BLUE_SHULKER_BOX,
               Blocks.YELLOW_SHULKER_BOX,
               Blocks.LIME_SHULKER_BOX,
               Blocks.PINK_SHULKER_BOX,
               Blocks.GRAY_SHULKER_BOX,
               Blocks.LIGHT_GRAY_SHULKER_BOX,
               Blocks.CYAN_SHULKER_BOX,
               Blocks.PURPLE_SHULKER_BOX,
               Blocks.BLUE_SHULKER_BOX,
               Blocks.BROWN_SHULKER_BOX,
               Blocks.GREEN_SHULKER_BOX,
               Blocks.RED_SHULKER_BOX,
               Blocks.BLACK_SHULKER_BOX
            };
            valueField.set(setting, Arrays.asList(shulkers));
         } else {
            valueField.set(setting, new ArrayList());
         }
      } catch (Exception e) {
         e.printStackTrace();
      }
   }

   @Override
   public boolean isMining() {
      try {
         return (Boolean)this.isActiveM.invoke(this.mineProcessM.invoke(this.baritone));
      } catch (ReflectiveOperationException e) {
         return false;
      }
   }

   @Override
   public void applyMiningAvoidance(boolean avoidMobs, boolean avoidBlocks) {
      try {
         Class<?> api = Class.forName("baritone.api.BaritoneAPI");
         Object settings = api.getMethod("getSettings").invoke(null);
         this.backupSetting(settings, "minYLevelWhileMining");
         this.setSettingValue(settings, "minYLevelWhileMining", 6);
         if (avoidMobs) {
            String[] mobFields = new String[]{"avoidance", "mobAvoidanceRadius", "mobAvoidanceCoefficient", "mobSpawnerAvoidanceRadius"};

            for (String name : mobFields) {
               this.backupSetting(settings, name);
            }

            this.setSettingValue(settings, "avoidance", Boolean.TRUE);
            this.setSettingValue(settings, "mobAvoidanceRadius", 12);
            this.setSettingValue(settings, "mobAvoidanceCoefficient", 5.0);
            this.setSettingValue(settings, "mobSpawnerAvoidanceRadius", 16);
         }

         if (avoidBlocks) {
            this.backupSetting(settings, "blocksToAvoid");
            List<Block> avoid = new ArrayList<>();
            avoid.add(Blocks.SCULK_SENSOR);
            avoid.add(Blocks.SCULK);
            avoid.add(Blocks.SCULK_VEIN);
            avoid.add(Blocks.SCULK_CATALYST);
            avoid.add(Blocks.SCULK_SHRIEKER);
            avoid.add(Blocks.TRIAL_SPAWNER);
            avoid.add(Blocks.SPAWNER);
            this.setSettingValue(settings, "blocksToAvoid", avoid);
         }
      } catch (Exception e) {
         e.printStackTrace();
      }
   }

   private Object getSettingObject(Object settings, String fieldName) {
      try {
         return settings.getClass().getField(fieldName).get(settings);
      } catch (Exception e) {
         return null;
      }
   }

   private void backupSetting(Object settings, String fieldName) {
      try {
         Object settingObj = this.getSettingObject(settings, fieldName);
         if (settingObj == null) {
            return;
         }

         Field vf = settingObj.getClass().getField("value");
         this.avoidanceBackup.add(new Object[]{settingObj, fieldName, vf.get(settingObj)});
      } catch (Exception var5) {
      }
   }

   private boolean setSettingValue(Object settings, String fieldName, Object value) {
      try {
         Object settingObj = this.getSettingObject(settings, fieldName);
         if (settingObj == null) {
            return false;
         }

         Field vf = settingObj.getClass().getField("value");
         Class<?> type = vf.getType();
         if (!(value instanceof Integer) || type != Long.class && type != long.class) {
            if (!(value instanceof Integer) || type != Integer.class && type != int.class) {
               vf.set(settingObj, value);
            } else {
               vf.set(settingObj, value);
            }
         } else {
            vf.set(settingObj, ((Integer)value).longValue());
         }

         return true;
      } catch (Exception e) {
         return false;
      }
   }

   @Override
   public void resetMiningAvoidance() {
      for (Object[] entry : this.avoidanceBackup) {
         try {
            Object settingObj = entry[0];
            String name = (String)entry[1];
            Object oldValue = entry[2];
            Field vf = settingObj.getClass().getField("value");
            vf.set(settingObj, oldValue);
         } catch (Exception var7) {
         }
      }

      this.avoidanceBackup.clear();
   }

   @Override
   public void setAutoTool(boolean enabled) {
      try {
         Class<?> api = Class.forName("baritone.api.BaritoneAPI");
         Object settings = api.getMethod("getSettings").invoke(null);
         Object settingObj = settings.getClass().getField("autoTool").get(settings);
         Field vf = settingObj.getClass().getField("value");
         boolean backed = false;

         for (Object[] e : this.avoidanceBackup) {
            if ("autoTool".equals(e[1])) {
               backed = true;
               break;
            }
         }

         if (!backed) {
            this.avoidanceBackup.add(new Object[]{settingObj, "autoTool", vf.get(settingObj)});
         }

         vf.set(settingObj, enabled);
      } catch (Exception e) {
         e.printStackTrace();
      }
   }

   @Override
   public void setMineScanDroppedItems(boolean enabled) {
      try {
         Class<?> api = Class.forName("baritone.api.BaritoneAPI");
         Object settings = api.getMethod("getSettings").invoke(null);
         this.backupSetting(settings, "mineScanDroppedItems");
         this.setSettingValue(settings, "mineScanDroppedItems", enabled);
      } catch (Exception e) {
         e.printStackTrace();
      }
   }

   @Override
   public void setMiningYRange(int minY, int maxY) {
      try {
         Class<?> api = Class.forName("baritone.api.BaritoneAPI");
         Object settings = api.getMethod("getSettings").invoke(null);
         this.backupSettingIfAbsent(settings, "maxYLevelWhileMining");
         this.setSettingValue(settings, "minYLevelWhileMining", minY);
         this.setSettingValue(settings, "maxYLevelWhileMining", maxY);
      } catch (Exception e) {
         e.printStackTrace();
      }
   }

   private void backupSettingIfAbsent(Object settings, String fieldName) {
      Object settingObj = this.getSettingObject(settings, fieldName);
      if (settingObj != null) {
         for (Object[] entry : this.avoidanceBackup) {
            if (entry[1].equals(fieldName)) {
               return;
            }
         }

         try {
            Field vf = settingObj.getClass().getField("value");
            this.avoidanceBackup.add(new Object[]{settingObj, fieldName, vf.get(settingObj)});
         } catch (Exception var6) {
         }
      }
   }
}

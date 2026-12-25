package com.fo.addon.ancient.core;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public final class XaeroWaypointBridge {
   private static final String CLS_WAYPOINT = "xaero.common.minimap.waypoints.Waypoint";
   private static final String CLS_BUILT_IN_HUD = "xaero.hud.minimap.BuiltInHudModules";
   private static final String CLS_SESSION = "xaero.hud.minimap.module.MinimapSession";
   private static final String CLS_WORLD = "xaero.hud.minimap.world.MinimapWorld";
   private static final String CLS_CONTAINER = "xaero.hud.minimap.world.container.MinimapWorldContainer";
   private static final String CLS_WAYPOINT_SET = "xaero.hud.minimap.waypoint.set.WaypointSet";
   private static final String CLS_THIRD_PARTY_MANAGER = "xaero.hud.minimap.waypoint.thirdparty.ThirdPartyWaypointManager";
   private static final String CLS_THIRD_PARTY = "xaero.hud.minimap.waypoint.thirdparty.ThirdPartyWaypoints";
   private static final String CLS_WAYPOINT_COLOR = "xaero.hud.minimap.waypoint.WaypointColor";
   private static final String CLS_VISIBILITY_TYPE = "xaero.hud.minimap.waypoint.WaypointVisibilityType";
   private static final String VISIBILITY_WORLD_MAP_LOCAL = "WORLD_MAP_LOCAL";
   private static final String ORIGIN_NAMESPACE = "fo";
   private static final String ORIGIN_PATH = "ancient_city_chests";
   private static final Class<?> WAYPOINT_CLS = cls("xaero.common.minimap.waypoints.Waypoint");
   private static final Class<?> BUILT_IN_HUD_CLS = cls("xaero.hud.minimap.BuiltInHudModules");
   private static final Class<?> SESSION_CLS = cls("xaero.hud.minimap.module.MinimapSession");
   private static final Class<?> WORLD_CLS = cls("xaero.hud.minimap.world.MinimapWorld");
   private static final Class<?> CONTAINER_CLS = cls("xaero.hud.minimap.world.container.MinimapWorldContainer");
   private static final Class<?> WAYPOINT_SET_CLS = cls("xaero.hud.minimap.waypoint.set.WaypointSet");
   private static final Class<?> THIRD_PARTY_CLS = cls("xaero.hud.minimap.waypoint.thirdparty.ThirdPartyWaypoints");
   private static final Class<?> WAYPOINT_COLOR_CLS = cls("xaero.hud.minimap.waypoint.WaypointColor");
   private static final Class<?> VISIBILITY_TYPE_CLS = cls("xaero.hud.minimap.waypoint.WaypointVisibilityType");
   private static final boolean XAERO_PRESENT = WAYPOINT_CLS != null;
   private static final boolean NEW_ARCH = BUILT_IN_HUD_CLS != null && SESSION_CLS != null && WORLD_CLS != null;
   private static final boolean OFFICIAL_OK = NEW_ARCH
      && THIRD_PARTY_CLS != null
      && CONTAINER_CLS != null
      && namedMethod(CONTAINER_CLS, "getThirdPartyWaypointManager", 0) != null;
   private static final boolean WAYPOINT_SET_OK = NEW_ARCH && WAYPOINT_SET_CLS != null;

   private XaeroWaypointBridge() {
   }

   public static boolean isXaeroPresent() {
      return XAERO_PRESENT;
   }

   public static boolean officialSupported() {
      return OFFICIAL_OK;
   }

   public static boolean waypointSetSupported() {
      return WAYPOINT_SET_OK;
   }

   public static XaeroWaypointBridge.Channel pick(XaeroWaypointBridge.Preference pref) {
      if (!XAERO_PRESENT || !NEW_ARCH) {
         return XaeroWaypointBridge.Channel.NONE;
      } else if (pref == XaeroWaypointBridge.Preference.OFFICIAL) {
         return OFFICIAL_OK ? XaeroWaypointBridge.Channel.OFFICIAL : XaeroWaypointBridge.Channel.NONE;
      } else if (pref == XaeroWaypointBridge.Preference.WAYPOINT_SET) {
         return WAYPOINT_SET_OK ? XaeroWaypointBridge.Channel.WAYPOINT_SET : XaeroWaypointBridge.Channel.NONE;
      } else if (OFFICIAL_OK) {
         return XaeroWaypointBridge.Channel.OFFICIAL;
      } else {
         return WAYPOINT_SET_OK ? XaeroWaypointBridge.Channel.WAYPOINT_SET : XaeroWaypointBridge.Channel.NONE;
      }
   }

   public static String statusText() {
      if (!XAERO_PRESENT) {
         return "未检测到 Xaero 小地图";
      } else if (!NEW_ARCH) {
         return "检测到 Xaero，但版本过旧（需要 24.7.1 或更高）";
      } else if (!OFFICIAL_OK && !WAYPOINT_SET_OK) {
         return "检测到 Xaero，但没有可用的路径点写入通道（可能需要更新 FO）";
      } else if (!OFFICIAL_OK) {
         return "Xaero 版本较旧，只有「玩家路径点集」通道（缺少官方第三方接口）";
      } else {
         return !WAYPOINT_SET_OK ? "Xaero 版本较新，只有「官方第三方接口」通道" : "两条通道都可用";
      }
   }

   public static boolean addWaypoint(XaeroWaypointBridge.Preference pref, int x, int y, int z, String name, String group, String colorName) {
      XaeroWaypointBridge.Channel ch = pick(pref);
      if (ch == XaeroWaypointBridge.Channel.NONE) {
         return false;
      }

      try {
         Object world = currentWorld();
         if (world == null) {
            return false;
         }

         String id = waypointId(x, z);
         boolean ok = ch == XaeroWaypointBridge.Channel.OFFICIAL
            ? addOfficial(world, x, y, z, name, group, colorName, id)
            : addToPlayerSet(world, x, y, z, name, group, colorName, id);
         if (ok && ch == XaeroWaypointBridge.Channel.WAYPOINT_SET) {
            notifySetChanged();
         }

         return ok;
      } catch (Throwable t) {
         return false;
      }
   }

   public static boolean removeWaypointAt(int x, int z) {
      if (XAERO_PRESENT && NEW_ARCH) {
         try {
            Object world = currentWorld();
            if (world == null) {
               return false;
            }

            boolean removed = false;
            if (OFFICIAL_OK) {
               try {
                  if (removeOfficial(world, waypointId(x, z))) {
                     removed = true;
                  }
               } catch (Throwable var6) {
               }
            }

            try {
               if (removeFromPlayerSet(world, x, z)) {
                  removed = true;
                  notifySetChanged();
               }
            } catch (Throwable var5) {
            }

            return removed;
         } catch (Throwable t) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static String waypointId(int x, int z) {
      return "fo-ancient-" + x + "-" + z;
   }

   private static boolean addOfficial(Object world, int x, int y, int z, String name, String group, String colorName, String id) throws Exception {
      Object thirdParty = thirdParty(world);
      if (thirdParty == null) {
         return false;
      }

      Method add = namedMethod(thirdParty.getClass(), "add", 2);
      if (add == null) {
         return false;
      }

      add.invoke(thirdParty, id, newWaypoint(x, y, z, name, group, colorName));
      return true;
   }

   private static boolean removeOfficial(Object world, String id) throws Exception {
      Object thirdParty = thirdParty(world);
      if (thirdParty == null) {
         return false;
      }

      Method get = namedMethod(thirdParty.getClass(), "get", 1);
      if (get != null && get.invoke(thirdParty, id) == null) {
         return false;
      }

      Method remove = namedMethod(thirdParty.getClass(), "remove", 1);
      if (remove == null) {
         return false;
      }

      remove.invoke(thirdParty, id);
      return true;
   }

   private static Object thirdParty(Object world) throws Exception {
      if (!OFFICIAL_OK) {
         return null;
      }

      Method getContainer = namedMethod(world.getClass(), "getContainer", 0);
      if (getContainer == null) {
         return null;
      }

      Object container = getContainer.invoke(world);
      if (container == null) {
         return null;
      }

      Method getMgr = namedMethod(container.getClass(), "getThirdPartyWaypointManager", 0);
      if (getMgr == null) {
         return null;
      }

      Object manager = getMgr.invoke(container);
      if (manager == null) {
         return null;
      }

      Method get = namedMethod(manager.getClass(), "get", 1);
      if (get == null) {
         return null;
      }

      Object identifier = makeIdentifier(get.getParameterTypes()[0]);
      return identifier == null ? null : get.invoke(manager, identifier);
   }

   private static Object makeIdentifier(Class<?> idCls) {
      if (idCls == null) {
         return null;
      }

      Method fallback = null;

      try {
         for (Method m : idCls.getMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && idCls.isAssignableFrom(m.getReturnType())) {
               Class<?>[] p = m.getParameterTypes();
               if (p.length == 2 && p[0] == String.class && p[1] == String.class) {
                  if ("of".equals(m.getName())) {
                     return m.invoke(null, "fo", "ancient_city_chests");
                  }

                  if (fallback == null) {
                     fallback = m;
                  }
               }
            }
         }

         if (fallback != null) {
            return fallback.invoke(null, "fo", "ancient_city_chests");
         }

         for (Constructor<?> c : idCls.getConstructors()) {
            Class<?>[] p = c.getParameterTypes();
            if (p.length == 2 && p[0] == String.class && p[1] == String.class) {
               return c.newInstance("fo", "ancient_city_chests");
            }
         }
      } catch (Throwable var7) {
      }

      return null;
   }

   private static boolean addToPlayerSet(Object world, int x, int y, int z, String name, String group, String colorName, String id) throws Exception {
      Object set = currentWaypointSet(world);
      if (set == null) {
         return false;
      }

      Object existing = findInSet(set, x, z);
      if (existing != null) {
         applyWorldMapOnlyVisibility(existing);
         return true;
      }

      Method add = exactMethod(set.getClass(), "add", WAYPOINT_CLS);
      if (add == null) {
         return false;
      }

      add.invoke(set, newWaypoint(x, y, z, name, group, colorName));
      return true;
   }

   private static boolean removeFromPlayerSet(Object world, int x, int z) throws Exception {
      Object set = currentWaypointSet(world);
      if (set == null) {
         return false;
      }

      Object waypoint = findInSet(set, x, z);
      if (waypoint == null) {
         return false;
      }

      Method remove = exactMethod(set.getClass(), "remove", WAYPOINT_CLS);
      if (remove == null) {
         return false;
      }

      remove.invoke(set, waypoint);
      return true;
   }

   private static Object currentWaypointSet(Object world) throws Exception {
      Method getSet = namedMethod(world.getClass(), "getCurrentWaypointSet", 0);
      return getSet == null ? null : getSet.invoke(world);
   }

   private static Object findInSet(Object set, int x, int z) throws Exception {
      Method getWaypoints = namedMethod(set.getClass(), "getWaypoints", 0);
      if (getWaypoints == null) {
         return null;
      }

      if (getWaypoints.invoke(set) instanceof Iterable<?> it) {
         Method getX = namedMethod(WAYPOINT_CLS, "getX", 0);
         Method getZ = namedMethod(WAYPOINT_CLS, "getZ", 0);
         if (getX != null && getZ != null) {
            for (Object wp : it) {
               Object wx = getX.invoke(wp);
               Object wz = getZ.invoke(wp);
               if (wx instanceof Integer ix && wz instanceof Integer iz && ix == x && iz == z) {
                  return wp;
               }
            }

            return null;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static void notifySetChanged() {
      try {
         Object session = currentSession();
         if (session == null) {
            return;
         }

         Method getWaypointSession = namedMethod(session.getClass(), "getWaypointSession", 0);
         if (getWaypointSession == null) {
            return;
         }

         Object waypointSession = getWaypointSession.invoke(session);
         if (waypointSession == null) {
            return;
         }

         Method setChanged = namedMethod(waypointSession.getClass(), "setSetChangedTime", 1);
         if (setChanged != null) {
            setChanged.invoke(waypointSession, System.currentTimeMillis());
         }
      } catch (Throwable var4) {
      }
   }

   private static Object newWaypoint(int x, int y, int z, String name, String group, String colorName) throws Exception {
      Object waypoint = rawNewWaypoint(x, y, z, name, group, colorName);
      applyWorldMapOnlyVisibility(waypoint);
      return waypoint;
   }

   private static Object rawNewWaypoint(int x, int y, int z, String name, String group, String colorName) throws Exception {
      Object color = colorConstant(colorName);
      if (color != null) {
         try {
            Constructor<?> c = WAYPOINT_CLS.getConstructor(int.class, int.class, int.class, String.class, String.class, WAYPOINT_COLOR_CLS);
            return c.newInstance(x, y, z, name, group, color);
         } catch (NoSuchMethodException var8) {
         }
      }

      return WAYPOINT_CLS.getConstructor(int.class, int.class, int.class, String.class, String.class, int.class, int.class, boolean.class)
         .newInstance(x, y, z, name, group, colorIndexFallback(colorName), 0, false);
   }

   private static void applyWorldMapOnlyVisibility(Object waypoint) {
      if (VISIBILITY_TYPE_CLS != null) {
         try {
            Object value = Enum.valueOf((Class)VISIBILITY_TYPE_CLS, "WORLD_MAP_LOCAL");
            Method setVisibility = namedMethod(waypoint.getClass(), "setVisibility", 1);
            if (setVisibility != null) {
               setVisibility.invoke(waypoint, value);
            }
         } catch (Throwable var3) {
         }
      }
   }

   private static Object colorConstant(String colorName) {
      if (WAYPOINT_COLOR_CLS != null && colorName != null && !colorName.isEmpty()) {
         try {
            return Enum.valueOf((Class)WAYPOINT_COLOR_CLS, colorName);
         } catch (Throwable t) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static int colorIndexFallback(String colorName) {
      if ("GOLD".equals(colorName)) {
         return 6;
      } else {
         return "BLUE".equals(colorName) ? 9 : 13;
      }
   }

   private static Object currentSession() throws Exception {
      if (BUILT_IN_HUD_CLS == null) {
         return null;
      }

      Object module = BUILT_IN_HUD_CLS.getField("MINIMAP").get(null);
      if (module == null) {
         return null;
      }

      Method getCurrentSession = namedMethod(module.getClass(), "getCurrentSession", 0);
      return getCurrentSession == null ? null : getCurrentSession.invoke(module);
   }

   private static Object currentWorld() throws Exception {
      Object session = currentSession();
      if (session == null) {
         return null;
      }

      Method getWorldManager = namedMethod(session.getClass(), "getWorldManager", 0);
      if (getWorldManager == null) {
         return null;
      }

      Object worldManager = getWorldManager.invoke(session);
      if (worldManager == null) {
         return null;
      }

      Method getCurrentWorld = namedMethod(worldManager.getClass(), "getCurrentWorld", 0);
      return getCurrentWorld == null ? null : getCurrentWorld.invoke(worldManager);
   }

   private static Class<?> cls(String name) {
      try {
         return Class.forName(name);
      } catch (Throwable t) {
         return null;
      }
   }

   private static Method namedMethod(Class<?> start, String name, int paramCount) {
      if (start == null) {
         return null;
      }

      Method primitive = null;

      for (Class<?> c = start; c != null; c = c.getSuperclass()) {
         for (Method m : c.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
               if (!hasPrimitiveParam(m)) {
                  return accessible(m);
               }

               if (primitive == null) {
                  primitive = m;
               }
            }
         }
      }

      if (primitive != null) {
         return accessible(primitive);
      }

      for (Class<?> c = start; c != null; c = c.getSuperclass()) {
         for (Method m : c.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
               return m;
            }
         }
      }

      return null;
   }

   private static Method exactMethod(Class<?> start, String name, Class<?>... params) {
      if (start == null) {
         return null;
      }

      try {
         return accessible(start.getMethod(name, params));
      } catch (Throwable var8) {
         for (Class<?> c = start; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
               if (m.getName().equals(name) && matches(m.getParameterTypes(), params)) {
                  return accessible(m);
               }
            }
         }

         return null;
      }
   }

   private static boolean matches(Class<?>[] actual, Class<?>[] expected) {
      if (actual.length != expected.length) {
         return false;
      }

      for (int i = 0; i < actual.length; i++) {
         if (!actual[i].equals(expected[i])) {
            return false;
         }
      }

      return true;
   }

   private static boolean hasPrimitiveParam(Method m) {
      for (Class<?> p : m.getParameterTypes()) {
         if (p.isPrimitive()) {
            return true;
         }
      }

      return false;
   }

   private static Method accessible(Method m) {
      try {
         m.setAccessible(true);
      } catch (Throwable var2) {
      }

      return m;
   }

   public enum Channel {
      OFFICIAL,
      WAYPOINT_SET,
      NONE;
   }

   public enum Preference {
      AUTO("自动（优先官方接口）"),
      OFFICIAL("仅官方第三方接口"),
      WAYPOINT_SET("仅玩家路径点集");

      private final String label;

      Preference(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }
}

package com.fo.addon.utils;

import java.util.List;

public final class EnchantList {
   public static final List<EnchantList.Entry> VANILLA = List.of(
      new EnchantList.Entry("minecraft:protection", "保护", 4),
      new EnchantList.Entry("minecraft:fire_protection", "火焰保护", 4),
      new EnchantList.Entry("minecraft:feather_falling", "摔落缓冲", 4),
      new EnchantList.Entry("minecraft:blast_protection", "爆炸保护", 4),
      new EnchantList.Entry("minecraft:projectile_protection", "弹射物保护", 4),
      new EnchantList.Entry("minecraft:thorns", "荆棘", 3),
      new EnchantList.Entry("minecraft:respiration", "水下呼吸", 3),
      new EnchantList.Entry("minecraft:depth_strider", "深海探索者", 3),
      new EnchantList.Entry("minecraft:aqua_affinity", "水下速掘", 1),
      new EnchantList.Entry("minecraft:frost_walker", "冰霜行者", 2),
      new EnchantList.Entry("minecraft:soul_speed", "灵魂疾行", 3),
      new EnchantList.Entry("minecraft:swift_sneak", "迅捷潜行", 3),
      new EnchantList.Entry("minecraft:binding_curse", "绑定诅咒", 1),
      new EnchantList.Entry("minecraft:sharpness", "锋利", 5),
      new EnchantList.Entry("minecraft:smite", "亡灵杀手", 5),
      new EnchantList.Entry("minecraft:bane_of_arthropods", "节肢杀手", 5),
      new EnchantList.Entry("minecraft:knockback", "击退", 2),
      new EnchantList.Entry("minecraft:fire_aspect", "火焰附加", 2),
      new EnchantList.Entry("minecraft:looting", "抢夺", 3),
      new EnchantList.Entry("minecraft:sweeping_edge", "横扫之刃", 3),
      new EnchantList.Entry("minecraft:efficiency", "效率", 5),
      new EnchantList.Entry("minecraft:silk_touch", "精准采集", 1),
      new EnchantList.Entry("minecraft:unbreaking", "耐久", 3),
      new EnchantList.Entry("minecraft:fortune", "时运", 3),
      new EnchantList.Entry("minecraft:loyalty", "忠诚", 3),
      new EnchantList.Entry("minecraft:impaling", "穿刺", 5),
      new EnchantList.Entry("minecraft:riptide", "激流", 3),
      new EnchantList.Entry("minecraft:channeling", "引雷", 1),
      new EnchantList.Entry("minecraft:density", "致密", 5),
      new EnchantList.Entry("minecraft:breach", "破甲", 4),
      new EnchantList.Entry("minecraft:wind_burst", "风爆", 3),
      new EnchantList.Entry("minecraft:power", "力量", 5),
      new EnchantList.Entry("minecraft:punch", "冲击", 2),
      new EnchantList.Entry("minecraft:flame", "火矢", 1),
      new EnchantList.Entry("minecraft:infinity", "无限", 1),
      new EnchantList.Entry("minecraft:multishot", "多重射击", 1),
      new EnchantList.Entry("minecraft:quick_charge", "快速装填", 3),
      new EnchantList.Entry("minecraft:piercing", "穿透", 4),
      new EnchantList.Entry("minecraft:luck_of_the_sea", "海之眷顾", 3),
      new EnchantList.Entry("minecraft:lure", "饵钓", 3),
      new EnchantList.Entry("minecraft:lunge", "突进", 3),
      new EnchantList.Entry("minecraft:mending", "经验修补", 1),
      new EnchantList.Entry("minecraft:vanishing_curse", "消失诅咒", 1)
   );

   private EnchantList() {
   }

   public static EnchantList.Entry findById(String idOrShort) {
      if (idOrShort == null) {
         return null;
      }

      String id = idOrShort.contains(":") ? idOrShort : "minecraft:" + idOrShort;

      for (EnchantList.Entry e : VANILLA) {
         if (e.id().equals(id)) {
            return e;
         }
      }

      return null;
   }

   public record Entry(String id, String name, int maxLevel) {
   }
}

package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.RepairLogic;
import meteordevelopment.meteorclient.events.world.TickEvent.Post;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.BoolSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class AutoLog extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final Setting<Boolean> logOnY = this.sgGeneral.add(new Builder().name("低于Y下线").description("玩家低于指定 Y 高度时自动下线.").defaultValue(false).build());
   private final Setting<Integer> yLevel = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("Y高度")
            .description("低于此 Y 自动下线.")
            .defaultValue(256)
            .min(-128)
            .sliderMin(-128)
            .sliderMax(320)
            .visible(this.logOnY::get)
            .build()
      );
   private final Setting<Boolean> logArmor = this.sgGeneral.add(new Builder().name("护甲耐久下线").description("护甲耐久低于指定百分比时自动下线.").defaultValue(false).build());
   private final Setting<Boolean> ignoreElytra = this.sgGeneral
      .add(new Builder().name("忽略鞘翅").description("检查护甲耐久时跳过鞘翅.").defaultValue(false).visible(this.logArmor::get).build());
   private final Setting<Integer> armorPercent = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("护甲耐久阈值")
            .description("护甲剩余耐久低于此百分比时自动下线.")
            .defaultValue(5)
            .min(0)
            .sliderMin(0)
            .sliderMax(100)
            .visible(this.logArmor::get)
            .build()
      );
   private final Setting<Boolean> logPortal = this.sgGeneral.add(new Builder().name("传送门超时下线").description("在传送门内停留过久时自动下线.").defaultValue(false).build());
   private final Setting<Integer> portalTicks = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("传送门停留刻数")
            .description("在传送门内超过多少 tick 自动下线 \n(穿过传送门约需 80 tick).")
            .defaultValue(30)
            .min(1)
            .sliderMax(70)
            .visible(this.logPortal::get)
            .build()
      );
   private final Setting<Boolean> logPosition = this.sgGeneral
      .add(new Builder().name("靠近坐标下线").description("玩家靠近指定坐标时自动下线 (忽略 Y 轴).").defaultValue(false).build());
   private final Setting<BlockPos> position = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("坐标")
            .description("靠近此坐标自动下线 (忽略 Y).")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(this.logPosition::get)
            .build()
      );
   private final Setting<Integer> distance = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("触发距离")
            .description("距离坐标多远时自动下线.")
            .defaultValue(100)
            .min(0)
            .sliderMin(0)
            .sliderMax(1000)
            .visible(this.logPosition::get)
            .build()
      );
   private final Setting<Boolean> logHealth = this.sgGeneral.add(new Builder().name("生命值下线").description("生命值低于或等于设定值时自动下线.").defaultValue(false).build());
   private final Setting<Integer> healthThreshold = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("生命值阈值")
            .description("生命值低于或等于此值时自动下线 (0 表示不检查).")
            .defaultValue(6)
            .range(0, 20)
            .sliderRange(0, 20)
            .visible(this.logHealth::get)
            .build()
      );
   private final Setting<Boolean> logTotem = this.sgGeneral.add(new Builder().name("图腾下线").description("背包与副手的不死图腾少于设定数量时自动下线.").defaultValue(false).build());
   private final Setting<Integer> totemThreshold = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("图腾数量阈值")
            .description("不死图腾少于此数量时自动下线.")
            .defaultValue(3)
            .range(0, 37)
            .sliderRange(0, 37)
            .visible(this.logTotem::get)
            .build()
      );
   private final Setting<Boolean> serverNotResponding = this.sgGeneral
      .add(new Builder().name("服务器无响应下线").description("服务器一段时间无响应时自动下线.").defaultValue(false).build());
   private final Setting<Integer> serverNotRespondingSecs = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("无响应秒数")
            .description("服务器超过多少秒无响应自动下线.")
            .defaultValue(10)
            .min(1)
            .sliderMin(1)
            .sliderMax(60)
            .visible(this.serverNotResponding::get)
            .build()
      );
   private final Setting<Boolean> reconnectAfterNotResponding = this.sgGeneral
      .add(new Builder().name("无响应后重连").description("服务器无响应下线后自动重连.").defaultValue(false).visible(this.serverNotResponding::get).build());
   private final Setting<Integer> secondsToReconnect = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("重连等待秒数")
            .description("重连前等待的秒数 (会临时覆盖 \nMeteor 的自动重连设置).")
            .defaultValue(60)
            .min(10)
            .sliderMin(10)
            .sliderMax(300)
            .visible(() -> this.reconnectAfterNotResponding.get() && this.serverNotResponding.get())
            .build()
      );
   private int currPortalTicks = 0;
   private double oldDelay;
   private boolean autoReconnectEnabled;
   private boolean waitingForReconnection = false;

   public AutoLog() {
      super(AddonTemplate.CATEGORY, "FO 自动LogPlus", "多种触发条件下自动断开服务器: 低于Y / \n护甲耐久低 / 传送门超时 / 靠近坐标 / 服务器无响应.");
   }

   @Override
   public void onActivate() {
      this.currPortalTicks = 0;
      if (this.waitingForReconnection) {
         this.waitingForReconnection = false;
         AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
         Setting<Double> delay = (Setting<Double>)autoReconnect.settings.get("delay");
         delay.set(this.oldDelay);
         if (!this.autoReconnectEnabled && autoReconnect.isActive()) {
            autoReconnect.toggle();
         }
      }
   }

   @EventHandler
   private void onTick(Post event) {
      if (this.mc.player != null && !this.mc.player.getAbilities().mayfly) {
         if (this.serverNotResponding.get()
            && !this.waitingForReconnection
            && TickRate.INSTANCE.getTimeSinceLastTick() > this.serverNotRespondingSecs.get().intValue()) {
            if (this.reconnectAfterNotResponding.get()) {
               AutoReconnect autoReconnect = Modules.get().get(AutoReconnect.class);
               this.autoReconnectEnabled = autoReconnect.isActive();
               Setting<Double> delay = (Setting<Double>)autoReconnect.settings.get("delay");
               this.oldDelay = delay.get();
               delay.set((double)this.secondsToReconnect.get().intValue());
               if (!this.autoReconnectEnabled) {
                  autoReconnect.toggle();
               }

               this.waitingForReconnection = true;
            }

            this.logOut("服务器 " + this.serverNotRespondingSecs.get() + " 秒无响应，自动下线.", !this.reconnectAfterNotResponding.get());
         } else {
            if (this.logPortal.get() && this.mc.player.portalProcess != null) {
               if (this.mc.player.portalProcess.isInsidePortalThisTick()) {
                  this.currPortalTicks++;
                  if (this.currPortalTicks > this.portalTicks.get()) {
                     this.logOut("在传送门内停留 " + this.currPortalTicks + " tick，自动下线.", true);
                     return;
                  }
               } else {
                  this.currPortalTicks = 0;
               }
            }

            if (this.logOnY.get() && this.mc.player.getY() < this.yLevel.get().intValue()) {
               this.logOut("Y=" + String.format("%.1f", this.mc.player.getY()) + " 低于设定高度 " + this.yLevel.get() + "，自动下线.", true);
            } else {
               if (this.logHealth.get() && this.healthThreshold.get() > 0) {
                  float health = this.mc.player.getHealth();
                  if (health <= this.healthThreshold.get().intValue()) {
                     this.logOut("生命值 " + String.format("%.1f", health) + " 低于或等于 " + this.healthThreshold.get() + "，自动下线.", true);
                     return;
                  }
               }

               if (this.logTotem.get()) {
                  int totems = this.mc.player.getInventory().countItem(Items.TOTEM_OF_UNDYING)
                     + (this.mc.player.getOffhandItem().getItem() == Items.TOTEM_OF_UNDYING ? 1 : 0);
                  if (totems < this.totemThreshold.get()) {
                     this.logOut("不死图腾 " + totems + " 个少于设定 " + this.totemThreshold.get() + "，自动下线.", true);
                     return;
                  }
               }

               if (this.logArmor.get()) {
                  for (int i = 0; i < 4; i++) {
                     ItemStack armorPiece = this.mc.player.getInventory().getItem(36 + i);
                     if (!this.ignoreElytra.get() || armorPiece.getItem() != Items.ELYTRA) {
                        boolean damaged = RepairLogic.armorTooDamaged(
                           armorPiece.getMaxDamage(), armorPiece.getDamageValue(), armorPiece.isDamageableItem(), this.armorPercent.get().intValue()
                        );
                        if (damaged) {
                           this.logOut("护甲耐久过低，自动下线.", true);
                           return;
                        }
                     }
                  }
               }

               if (this.logPosition.get()) {
                  double dx = this.mc.player.getX() - (this.position.get().getX() + 0.5);
                  double dz = this.mc.player.getZ() - (this.position.get().getZ() + 0.5);
                  double distanceToTarget = Math.sqrt(dx * dx + dz * dz);
                  if (distanceToTarget < this.distance.get().intValue()) {
                     this.logOut("距目标坐标 " + String.format("%.1f", distanceToTarget) + " 格，自动下线.", true);
                  }
               }
            }
         }
      }
   }

   private void logOut(String reason, boolean turnOffReconnect) {
      if (this.mc.player != null) {
         if (turnOffReconnect && Modules.get().get(AutoReconnect.class).isActive()) {
            Modules.get().get(AutoReconnect.class).toggle();
         }

         this.mc.player.connection.handleDisconnect(new ClientboundDisconnectPacket(Component.literal("[FO 自动下线] " + reason)));
      }
   }
}

package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.Rotation;
import com.fo.addon.utils.RotationManager;
import com.fo.addon.utils.SwapBackTracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Send;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.CrystalAura;
import meteordevelopment.meteorclient.utils.entity.EntityUtils;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.Target;
import meteordevelopment.meteorclient.utils.entity.TargetUtils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class FOKillAura extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgTargeting = this.settings.createGroup("目标选择");
   private final SettingGroup sgTiming = this.settings.createGroup("时机控制");
   private final Setting<FOKillAura.Weapon> weapon = this.sgGeneral
      .add(((Builder)((Builder)((Builder)new Builder().name("武器类型")).description("仅在手持指定武器时攻击实体")).defaultValue(FOKillAura.Weapon.Sword)).build());
   private final Setting<FOKillAura.RotationMode> rotation = this.sgGeneral
      .add(((Builder)((Builder)((Builder)new Builder().name("视角旋转")).description("决定何时将视角转向目标")).defaultValue(FOKillAura.RotationMode.OnHit)).build());
   private final Setting<Boolean> autoSwitch = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("自动切换").description("攻击目标时自动切换到选定的武器").defaultValue(true).build());
   private final Setting<Boolean> swapBack = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("切换回来")
            .description("攻击结束后切回原来占用的快捷栏槽位（仅在开启「自动切换」时有效）.")
            .defaultValue(false)
            .visible(this.autoSwitch::get)
            .build()
      );
   private final Setting<Boolean> packetAttack = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("发包攻击").description("更好的模式").defaultValue(false).build());
   private final Setting<Boolean> stopSprint = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("停止疾跑").description("攻击前停止疾跑以保持原版行为").defaultValue(false).build());
   private final Setting<Boolean> onlyOnClick = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("仅在点击时").description("仅在按住鼠标左键时攻击").defaultValue(false).build());
   private final Setting<Boolean> onlyOnLook = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("仅在注视时").description("仅在注视实体时攻击").defaultValue(false).build());
   public final Setting<Boolean> pauseOnCombat = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("暂停Baritone")
            .description("在攻击实体时暂时冻结 Baritone 自动寻路")
            .defaultValue(false)
            .build()
      );
   public final Setting<Set<EntityType<?>>> entities = this.sgTargeting
      .add(
         new meteordevelopment.meteorclient.settings.EntityTypeListSetting.Builder()
            .name("实体类型")
            .description("要攻击的实体类型")
            .onlyAttackable()
            .defaultValue(
               EntityType.PLAYER,
               EntityType.BLAZE,
               EntityType.HUSK,
               EntityType.CAVE_SPIDER,
               EntityType.CREEPER,
               EntityType.DROWNED,
               EntityType.ELDER_GUARDIAN,
               EntityType.ENDER_DRAGON,
               EntityType.ENDERMAN,
               EntityType.ENDERMITE,
               EntityType.EVOKER,
               EntityType.GHAST,
               EntityType.GIANT,
               EntityType.GUARDIAN,
               EntityType.HOGLIN,
               EntityType.ILLUSIONER,
               EntityType.MAGMA_CUBE,
               EntityType.PHANTOM,
               EntityType.PIGLIN,
               EntityType.PIGLIN_BRUTE,
               EntityType.PILLAGER,
               EntityType.RAVAGER,
               EntityType.SHULKER,
               EntityType.SILVERFISH,
               EntityType.SKELETON,
               EntityType.SLIME,
               EntityType.SPIDER,
               EntityType.STRAY,
               EntityType.VEX,
               EntityType.VINDICATOR,
               EntityType.WARDEN,
               EntityType.WITCH,
               EntityType.WITHER,
               EntityType.WITHER_SKELETON,
               EntityType.ZOMBIE,
               EntityType.ZOMBIFIED_PIGLIN,
               EntityType.ZOGLIN,
               EntityType.FIREBALL,
               EntityType.SHULKER_BULLET
            )
            .build()
      );
   private final Setting<SortPriority> priority = this.sgTargeting
      .add(((Builder)((Builder)((Builder)new Builder().name("优先级")).description("范围内目标的筛选方式")).defaultValue(SortPriority.ClosestAngle)).build());
   private final Setting<Integer> maxTargets = this.sgTargeting
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("最大目标数")
            .description("同时锁定的实体数量")
            .defaultValue(1)
            .min(1)
            .sliderRange(1, 5)
            .visible(() -> !this.onlyOnLook.get())
            .build()
      );
   private final Setting<Double> range = this.sgTargeting
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("攻击范围")
            .description("可攻击实体的最大距离")
            .defaultValue(3.1)
            .min(3.0)
            .sliderMax(7.0)
            .build()
      );
   private final Setting<Double> wallsRange = this.sgTargeting
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("穿墙范围")
            .description("可穿墙攻击实体的最大距离")
            .defaultValue(4.5)
            .min(2.0)
            .sliderMax(7.0)
            .build()
      );
   private final Setting<FOKillAura.EntityAge> mobAgeFilter = this.sgTargeting
      .add(((Builder)((Builder)((Builder)new Builder().name("生物年龄过滤")).description("决定要攻击的生物年龄（幼年、成年或全部）")).defaultValue(FOKillAura.EntityAge.Both)).build());
   private final Setting<Boolean> ignoreNamed = this.sgTargeting
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("忽略命名生物").description("是否攻击拥有自定义名称的生物").defaultValue(true).build());
   private final Setting<Boolean> ignorePassive = this.sgTargeting
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("忽略被动生物").description("仅在被动型生物主动攻击你时才进行反击.如猪人、小黑、狼").defaultValue(true).build()
      );
   private final Setting<Boolean> ignoreTamed = this.sgTargeting
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("忽略驯服生物").description("避免攻击你驯服的生物").defaultValue(true).build());
   private final Setting<Boolean> pauseOnLag = this.sgTiming
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("卡顿时暂停").description("服务器卡顿时暂停攻击").defaultValue(true).build());
   private final Setting<Boolean> pauseOnUse = this.sgTiming
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("使用物品时暂停").description("使用物品时不进行攻击").defaultValue(true).build());
   private final Setting<Boolean> pauseOnCA = this.sgTiming
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("水晶光环时暂停").description("水晶光环放置时不进行攻击").defaultValue(true).build());
   private final Setting<Boolean> tpsSync = this.sgTiming
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("TPS同步").description("尝试将攻击延迟与服务器 TPS 同步").defaultValue(true).build());
   private final Setting<Boolean> customDelay = this.sgTiming
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("自定义延迟").description("使用自定义延迟而非原版冷却时间").defaultValue(false).build());
   private final Setting<Integer> hitDelay = this.sgTiming
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("攻击延迟")
            .description("攻击实体的速度（以刻为单位）")
            .defaultValue(13)
            .min(0)
            .sliderMax(60)
            .visible(this.customDelay::get)
            .build()
      );
   private final Setting<Integer> switchDelay = this.sgTiming
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("切换延迟")
            .description("切换快捷栏后等待多少刻才能攻击实体")
            .defaultValue(0)
            .min(0)
            .sliderMax(10)
            .build()
      );
   private final List<Entity> targets = new ArrayList<>();
   private int switchTimer;
   private int hitTimer;
   private boolean wasPathing = false;
   private final SwapBackTracker swapBackTracker = new SwapBackTracker();
   public boolean attacking;

   public FOKillAura() {
      super(AddonTemplate.CATEGORY, "FO 杀戮光环", "超级强力的杀敌光环，自动攻击你周围指定的实体，不卡脚");
   }

   @Override
   public void onActivate() {
      this.swapBackTracker.reset();
   }

   @Override
   public void onDeactivate() {
      this.targets.clear();
      this.restoreSwapBack();
      this.attacking = false;
   }

   @EventHandler
   private void onTick(Pre event) {
      if (this.mc.player.isAlive() && PlayerUtils.getGameMode() != GameType.SPECTATOR) {
         if (!this.pauseOnUse.get() || !this.mc.gameMode.isDestroying() && !this.mc.player.isUsingItem()) {
            if (!this.onlyOnClick.get() || this.mc.options.keyAttack.isDown()) {
               if (!(TickRate.INSTANCE.getTimeSinceLastTick() >= 1.0F) || !this.pauseOnLag.get()) {
                  if (!this.pauseOnCA.get() || !Modules.get().get(CrystalAura.class).isActive() || Modules.get().get(CrystalAura.class).kaTimer <= 0) {
                     if (this.onlyOnLook.get()) {
                        Entity targeted = this.mc.crosshairPickEntity;
                        if (targeted == null) {
                           return;
                        }

                        if (!this.entityCheck(targeted)) {
                           return;
                        }

                        this.targets.clear();
                        this.targets.add(this.mc.crosshairPickEntity);
                     } else {
                        this.targets.clear();
                        TargetUtils.getList(this.targets, this::entityCheck, this.priority.get(), this.maxTargets.get());
                     }

                     if (this.targets.isEmpty()) {
                        this.attacking = false;
                        if (this.wasPathing) {
                           PathManagers.get().resume();
                           this.wasPathing = false;
                        }

                        this.restoreSwapBack();
                     } else {
                        Entity primary = this.targets.getFirst();
                        if (this.autoSwitch.get()) {
                           Predicate<ItemStack> predicate = switch ((FOKillAura.Weapon)this.weapon.get()) {
                              case Sword -> stack -> isSwordItem(stack.getItem());
                              case Axe -> stack -> stack.getItem() instanceof AxeItem;
                              case Mace -> stack -> stack.getItem() instanceof MaceItem;
                              case Trident -> stack -> stack.getItem() instanceof TridentItem;
                              case All -> stack -> stack.getItem() instanceof AxeItem
                                 || isSwordItem(stack.getItem())
                                 || stack.getItem() instanceof MaceItem
                                 || stack.getItem() instanceof TridentItem;
                              default -> o -> true;
                           };
                           FindItemResult weaponResult = InvUtils.findInHotbar(predicate);
                           this.swapBackTracker.recordBeforeSwap(this.mc.player.getInventory().getSelectedSlot());
                           InvUtils.swap(weaponResult.slot(), false);
                        }

                        if (!this.itemInHand()) {
                           this.restoreSwapBack();
                        } else {
                           this.attacking = true;
                           if (this.rotation.get() == FOKillAura.RotationMode.Always) {
                              Rotations.rotate(Rotations.getYaw(primary), Rotations.getPitch(primary, Target.Body));
                           }

                           if (this.pauseOnCombat.get() && PathManagers.get().isPathing() && !this.wasPathing) {
                              PathManagers.get().pause();
                              this.wasPathing = true;
                           }

                           if (this.delayCheck()) {
                              this.targets.forEach(this::attack);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @EventHandler
   private void onSendPacket(Send event) {
      if (event.packet instanceof ServerboundSetCarriedItemPacket) {
         this.switchTimer = this.switchDelay.get();
      }
   }

   private void restoreSwapBack() {
      int slot = this.swapBackTracker.completeSession(this.swapBack.get());
      if (slot != -1) {
         InvUtils.swap(slot, false);
      }
   }

   private boolean entityCheck(Entity entity) {
      if (entity.equals(this.mc.player)) {
         return false;
      }

      if (!(entity instanceof LivingEntity livingEntity && livingEntity.isDeadOrDying()) && entity.isAlive()) {
         AABB hitbox = entity.getBoundingBox();
         if (!PlayerUtils.isWithin(
            Mth.clamp(this.mc.player.getX(), hitbox.minX, hitbox.maxX),
            Mth.clamp(this.mc.player.getY(), hitbox.minY, hitbox.maxY),
            Mth.clamp(this.mc.player.getZ(), hitbox.minZ, hitbox.maxZ),
            this.range.get()
         )) {
            return false;
         }

         if (!this.entities.get().contains(entity.getType())) {
            return false;
         }

         if (this.ignoreNamed.get() && entity.hasCustomName()) {
            return false;
         }

         if (!PlayerUtils.canSeeEntity(entity) && !PlayerUtils.isWithin(entity, this.wallsRange.get())) {
            return false;
         }

         if (this.ignorePassive.get()) {
            if (entity instanceof EnderMan enderman && !enderman.isCreepy()) {
               return false;
            }

            if (entity instanceof ZombifiedPiglin piglin && !piglin.isAggressive()) {
               return false;
            }

            if (entity instanceof Wolf wolf && !wolf.isAggressive()) {
               return false;
            }
         }

         if (entity instanceof Player player) {
            if (player.isCreative()) {
               return false;
            }

            if (!Friends.get().shouldAttack(player)) {
               return false;
            }
         }

         if (entity instanceof Animal animal) {
            return switch ((FOKillAura.EntityAge)this.mobAgeFilter.get()) {
               case Baby -> animal.isBaby();
               case Adult -> !animal.isBaby();
               case Both -> true;
            };
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private boolean delayCheck() {
      if (this.switchTimer > 0) {
         this.switchTimer--;
         return false;
      }

      float delay = this.customDelay.get() ? this.hitDelay.get().intValue() : 0.5F;
      if (this.tpsSync.get()) {
         delay /= TickRate.INSTANCE.getTickRate() / 20.0F;
      }

      if (this.customDelay.get()) {
         if (this.hitTimer < delay) {
            this.hitTimer++;
            return false;
         } else {
            return true;
         }
      } else {
         return this.mc.player.getAttackStrengthScale(delay) >= 1.0F;
      }
   }

   private void attack(Entity target) {
      if (this.stopSprint.get()) {
         if (this.mc.player.isShiftKeyDown()) {
            this.sendReleaseShift();
         }

         if (this.mc.player.isSprinting()) {
            this.mc.getConnection().send(new ServerboundPlayerCommandPacket(this.mc.player, Action.STOP_SPRINTING));
         }
      }

      Vec3 feetPos = target.position();
      Vec3 torsoPos = feetPos.add(0.0, target.getBbHeight() / 2.0F, 0.0);
      Vec3 eyesPos = target.getEyePosition();
      Vec3 hitVec = Stream.of(feetPos, torsoPos, eyesPos).min(Comparator.comparing(pos -> this.mc.player.getEyePosition().distanceToSqr(pos))).orElse(eyesPos);
      Rotation rotation = new Rotation(hitVec).setPriority(10);
      RotationManager.getInstance().register(rotation);
      if (this.packetAttack.get()) {
         this.mc.getConnection().send(ServerboundInteractPacket.createAttackPacket(target, this.mc.player.isShiftKeyDown()));
      } else {
         this.mc.gameMode.attack(this.mc.player, target);
      }

      this.mc.player.swing(InteractionHand.MAIN_HAND);
      this.hitTimer = 0;
      if (this.rotation.get() == FOKillAura.RotationMode.OnHit) {
         RotationManager.getInstance().sync();
      }
   }

   private boolean itemInHand() {
      Item item = this.mc.player.getMainHandItem().getItem();

      return switch ((FOKillAura.Weapon)this.weapon.get()) {
         case Sword -> isSwordItem(item);
         case Axe -> item instanceof AxeItem;
         case Mace -> item instanceof MaceItem;
         case Trident -> item instanceof TridentItem;
         case All -> item instanceof AxeItem || isSwordItem(item) || item instanceof MaceItem || item instanceof TridentItem;
         default -> true;
      };
   }

   private static boolean isSwordItem(Item item) {
      return Set.of(Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.GOLDEN_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD).contains(item);
   }

   private void sendReleaseShift() {
      Input playerInput = new Input(false, false, false, false, false, false, false);
      this.mc.player.connection.send(new ServerboundPlayerInputPacket(playerInput));
   }

   public Entity getTarget() {
      return !this.targets.isEmpty() ? this.targets.getFirst() : null;
   }

   @Override
   public String getInfoString() {
      return !this.targets.isEmpty() ? EntityUtils.getName(this.getTarget()) : null;
   }

   public enum EntityAge {
      Baby("幼年"),
      Adult("成年"),
      Both("全部");

      private final String displayName;

      EntityAge(String displayName) {
         this.displayName = displayName;
      }

      public String getDisplayName() {
         return this.displayName;
      }

      @Override
      public String toString() {
         return this.displayName;
      }
   }

   public enum RotationMode {
      Always("始终旋转"),
      OnHit("攻击时旋转"),
      None("不旋转");

      private final String displayName;

      RotationMode(String displayName) {
         this.displayName = displayName;
      }

      public String getDisplayName() {
         return this.displayName;
      }

      @Override
      public String toString() {
         return this.displayName;
      }
   }

   public enum Weapon {
      Sword("剑"),
      Axe("斧"),
      Mace("锤"),
      Trident("三叉戟"),
      All("全部武器"),
      Any("任意物品");

      private final String displayName;

      Weapon(String displayName) {
         this.displayName = displayName;
      }

      public String getDisplayName() {
         return this.displayName;
      }

      @Override
      public String toString() {
         return this.displayName;
      }
   }
}

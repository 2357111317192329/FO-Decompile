package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.AntiChunkLogic;
import com.fo.addon.utils.DirectionFilter;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.TrashDefaults;
import com.fo.addon.utils.TrashLinkConfig;
import com.fo.addon.utils.TrashLinkSettings;
import com.seedfinding.mcbiome.source.EndBiomeSource;
import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.block.BlockRotation;
import com.seedfinding.mccore.util.data.Pair;
import com.seedfinding.mccore.util.pos.BPos;
import com.seedfinding.mccore.util.pos.CPos;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mcfeature.structure.EndCity;
import com.seedfinding.mcfeature.structure.generator.Generator;
import com.seedfinding.mcfeature.structure.generator.structure.EndCityGenerator;
import com.seedfinding.mcnoise.simplex.SimplexNoiseSampler;
import com.seedfinding.mcseed.lcg.LCG;
import com.seedfinding.mcseed.rand.JRand;
import com.seedfinding.mcterrain.terrain.EndTerrainGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.Rot;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public class ElytraCollector extends Module {
   private static final MCVersion VERSION = MCVersion.v1_21;
   private static final int MIN_USABLE_ELYTRA_DURABILITY = 25;
   private volatile SimplexNoiseSampler islandNoise;
   private volatile BlendedNoise base3dNoise;
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgFlight = this.settings.createGroup("飞行");
   private final SettingGroup sgAntiChunk = this.settings.createGroup("防卡区块");
   private final SettingGroup sgAutoTrash = this.settings.createGroup("自动扔垃圾");
   private final Setting<Boolean> autoTrash = this.sgAutoTrash
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("启用自动扔垃圾")
            .description("联动开启 FO 自动扔垃圾，\n使用下方配置的模式与白/黑名单；\n关闭时不影响 AutoTrash 模块自身状态.")
            .defaultValue(false)
            .build()
      );
   private final TrashLinkSettings trashLinkSettings = new TrashLinkSettings(this.sgAutoTrash, TrashDefaults.toItems(), this.autoTrash::get);
   private final Setting<String> seedSetting = this.sgGeneral
      .add(new Builder().name("世界种子").description("世界种子 (0 = 当前世界).").defaultValue("-7346913998703726680").build());
   private final Setting<Integer> searchRange = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("搜索半径")
            .description("搜索半径，单位方块 (从玩家位置).")
            .defaultValue(5000)
            .range(320, 100000)
            .sliderRange(320, 20000)
            .build()
      );
   private final Setting<Integer> minHeight = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("最低高度")
            .description("飞行中低于此高度时触发爬升.")
            .defaultValue(180)
            .range(100, 300)
            .sliderRange(120, 260)
            .build()
      );
   private final Setting<Integer> maxHeight = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("最高高度")
            .description("飞行中高于此高度时停止爬升、转为平缓下滑 \n(与 min-height 组成滞回区间).")
            .defaultValue(220)
            .range(120, 320)
            .sliderRange(140, 300)
            .build()
      );
   private final Setting<Integer> riseHeight = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("爬升高度")
            .description("起飞后抬头爬升到的目标高度 \n(需高于 max-height).")
            .defaultValue(230)
            .range(200, 320)
            .sliderRange(200, 300)
            .build()
      );
   private final Setting<Double> pitchSpeed = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("俯仰速度")
            .description("飞行 (pitch40) 时上下转动视角 \n(pitch) 的速度 (度/tick).")
            .defaultValue(10.0)
            .min(1.0)
            .sliderMax(45.0)
            .build()
      );
   private final Setting<Double> yawSpeed = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("偏航速度")
            .description("左右转动视角 (yaw) \n及鞘翅缓降的转向速度 (度/tick).")
            .defaultValue(30.0)
            .min(1.0)
            .sliderMax(90.0)
            .build()
      );
   private final Setting<Double> killAuraReach = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("交互判定距离")
            .description("攻击展示框 (item_frame) 的判定距离.")
            .defaultValue(3.0)
            .min(1.0)
            .sliderMax(6.0)
            .build()
      );
   private final Setting<Double> fireworkInterval = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("烟花间隔")
            .description("展开鞘翅后立即使用第一个烟花，\n之后每隔这么多秒再用一个 (秒).")
            .defaultValue(2.0)
            .min(0.5)
            .sliderRange(0.5, 10.0)
            .build()
      );
   private final Setting<Boolean> restoreChestArmor = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("恢复原胸甲")
            .description("模块停止时，若胸甲被模块换成鞘翅，\n则换回开启模块前的胸甲.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> antiChunkClimb = this.sgAntiChunk
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("自动防卡区块")
            .description("面向方向前方未加载区块太近时，强制抬头爬升，\n避免撞进未加载区块被服务端拉回。")
            .defaultValue(true)
            .build()
      );
   private final Setting<Integer> chunkLookahead = this.sgAntiChunk
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("前方检测距离")
            .description("面向方向上前方多少格内出现未加载区块就触发爬升 (格).")
            .defaultValue(32)
            .range(4, 128)
            .sliderRange(4, 128)
            .build()
      );
   private final Setting<Integer> minClimbTicks = this.sgAntiChunk
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("最短爬升时间")
            .description("触发防卡拉升后至少保持这么多 tick，\n防止刚拉升就结束导致一抖一抖。")
            .defaultValue(10)
            .range(0, 100)
            .sliderRange(0, 100)
            .build()
      );
   private final Setting<Integer> resumeMargin = this.sgAntiChunk
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("恢复余量")
            .description("未加载区块距离要大于 前方检测距离+该值，\n且连续 3 tick 满足，才结束拉升。")
            .defaultValue(16)
            .range(0, 64)
            .sliderRange(0, 64)
            .build()
      );
   private final Setting<Boolean> pitchSmooth = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("俯仰平滑")
            .description("爬升/俯冲时按固定角速度平滑过渡，\n不再硬切 37.72/-54.77 \n(Ying 0.7.2 同款手感)。")
            .defaultValue(true)
            .build()
      );
   private final Setting<Double> pitchRotateUp = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("抬头角速度")
            .description("俯仰平滑开启时，爬升抬头速度 (度/tick).")
            .defaultValue(5.45)
            .min(1.0)
            .sliderMax(20.0)
            .build()
      );
   private final Setting<Double> pitchRotateDown = this.sgFlight
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("低头角速度")
            .description("俯仰平滑开启时，俯冲低头速度 (度/tick).")
            .defaultValue(0.9)
            .min(0.5)
            .sliderMax(2.0)
            .build()
      );
   private final Setting<List<String>> blacklist = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.StringListSetting.Builder()
            .name("黑名单")
            .description("黑名单：已经去过的船 (x,z)，\n搜索时会自动跳过. 自动维护.")
            .defaultValue(new ArrayList<>())
            .visible(() -> false)
            .build()
      );
   private final Setting<List<String>> searchResults = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.StringListSetting.Builder()
            .name("搜索结果")
            .description("上次搜索结果列表 \n(x,y,z,朝向)，下一次搜索完成后覆盖.")
            .defaultValue(new ArrayList<>())
            .build()
      );
   private boolean btnSelfSet = false;
   private final Setting<Boolean> btnStart = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("开始采集").description("开始自动采集.").defaultValue(false).onChanged(b -> {
         if (!this.btnSelfSet) {
            if (b) {
               this.start();
            } else {
               this.stopTask("手动停止.");
            }
         }
      }).build());
   private final Setting<Boolean> debugSetting = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("调试日志").description("输出调试日志 (用于校准高度公式).").defaultValue(false).build());
   private final SettingGroup sgStorage = this.settings.createGroup("存储");
   private final Setting<Integer> freeSlotDump = this.sgStorage
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("背包空格阈值")
            .description("背包可用空格 ≤ 此值时，拿到鞘翅后自动去末影箱存鞘翅.")
            .defaultValue(3)
            .range(0, 36)
            .sliderRange(0, 36)
            .build()
      );
   private final Setting<List<String>> supplies = this.sgStorage
      .add(
         new meteordevelopment.meteorclient.settings.StringListSetting.Builder()
            .name("物资列表")
            .description("物资列表，格式: 物品ID;最低值;目标库存 \n(如 minecraft:firework_rocket;\n32;256). 背包物资低于最低值时自动从末影箱补货，\n拿到目标库存为止. 留空 = 不补货.")
            .defaultValue(new ArrayList<>(List.of("minecraft:firework_rocket;4;16", "minecraft:golden_carrot;8;32", "minecraft:totem_of_undying;3;3")))
            .build()
      );
   private final Setting<Boolean> autoTakeBox = this.sgStorage
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("自动拿空盒")
            .description("当需要放置鞘翅到潜影盒但背包没有空盒子时，自动从末影箱获取.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> lowYExit = this.sgStorage
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("低Y退出").description("Y 低于阈值时自动退出游戏 (防虚空掉物).").defaultValue(true).build());
   private final Setting<Integer> lowYThreshold = this.sgStorage
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("低Y阈值")
            .description("低于此 Y 自动退出游戏.")
            .defaultValue(30)
            .range(-64, 100)
            .sliderRange(-64, 64)
            .build()
      );
   private final SettingGroup sgDirection = this.settings.createGroup("搜索方向");
   private final Setting<Boolean> searchNorth = this.sgDirection
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("搜索北方")
            .description("允许搜索以开始搜索时的位置为中心，\n北方（-Z）方向扇区内的末地船.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> searchSouth = this.sgDirection
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("搜索南方")
            .description("允许搜索以开始搜索时的位置为中心，\n南方（+Z）方向扇区内的末地船.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> searchEast = this.sgDirection
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("搜索东方")
            .description("允许搜索以开始搜索时的位置为中心，\n东方（+X）方向扇区内的末地船.")
            .defaultValue(true)
            .build()
      );
   private final Setting<Boolean> searchWest = this.sgDirection
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("搜索西方")
            .description("允许搜索以开始搜索时的位置为中心，\n西方（-X）方向扇区内的末地船.")
            .defaultValue(true)
            .build()
      );
   private ElytraCollector.State state = ElytraCollector.State.IDLE;
   private ElytraCollector.CollectStep collectStep = ElytraCollector.CollectStep.TO_P1;
   private final List<ElytraCollector.ShipTarget> ships = Collections.synchronizedList(new ArrayList<>());
   private int targetIndex = 0;
   private volatile Thread searchThread;
   private volatile boolean searchCancelled = true;
   private volatile int searchGeneration = 0;
   private ElytraCollector.ShipTarget current;
   private ElytraCollector.ShipWaypoints waypoints;
   private int stateTick = 0;
   private int lastGotoTick = 0;
   private long worldSeed = 0L;
   private boolean climbing = false;
   private boolean antiClimbActive = false;
   private int antiClimbTicks = 0;
   private int antiClearStreak = 0;
   private float smoothedPitch = 37.72F;
   private boolean headFound = false;
   private BlockPos exactHead = null;
   private int nearTicks = 0;
   private int scanAttempts = 0;
   private boolean pullUpSuppressed = false;
   private final Set<String> sessionSkip = Collections.synchronizedSet(new HashSet<>());
   private int searchExtends = 0;
   private Direction takeoffFacing = null;
   private int noElytraTicks = 0;
   private boolean frameHadElytra = false;
   private boolean frameAirChecked = false;
   private boolean frameAirEmpty = false;
   private int frameAirScanTicks = 0;
   private boolean pickupSessionDone = false;
   private boolean firstFireworkDone = false;
   private int lastFireworkTick = 0;
   private boolean linkedTrash = false;
   private boolean landingRecover = false;
   private double recoveryTargetY = 0.0;
   private float recoveryYaw = 0.0F;
   private int recoverStageTick = 0;
   private int recoverCount = 0;
   private ElytraCollector.StoragePhase storagePhase = ElytraCollector.StoragePhase.NONE;
   private int storageTick = 0;
   private int pickupWaitStart = -1;
   private BlockPos ecPos;
   private BlockPos boxPos;
   private boolean boxFromInventory = false;
   private int boxInventorySlot = -1;
   private int boxBaseline = 0;
   private int ecBaseline = 0;
   private boolean dumpNeeded = false;
   private boolean resupplyNeeded = false;
   private ElytraCollector.StoragePhase afterClose = ElytraCollector.StoragePhase.NONE;
   private int elytraBeforeFrame = 0;
   private List<BlockPos> placeCandidates = new ArrayList<>();
   private int placeIndex = 0;
   private int lastPlaceClick = -100;
   private int placeClickAttempts = 0;
   private final ArrayDeque<ElytraCollector.MoveOp> moveQueue = new ArrayDeque<>();
   private int moveState = 0;
   private int moveSrc = -1;
   private int moveDst = -1;
   private int pickStep = 0;
   private int pickEcSlot = -1;
   private int pickInvSlot = -1;
   private int fillIndex = -1;
   private int takeRule = 0;
   private int takeSlot = -1;
   private int takeNeed = 0;
   private int takeStuckSlot = -1;
   private int takeStuckTicks = 0;
   private int takeEmptyTicks = 0;
   private final Set<Item> takeFailedItems = new HashSet<>();
   private int fillStuckSlot = -1;
   private int fillStuckTicks = 0;
   private int recoveryAttempts = 0;
   private int openRetry = 0;
   private int boxOpenClickTick = -1;
   private boolean boxPurposeSupply = false;
   private boolean boxPlaceFloorFallback = false;
   private int recoverStage = 0;
   private int ecOpenFailCount = 0;
   private int supplyScanStart = 0;
   private boolean supplyPauseDump = false;
   private boolean resupplyRescan = false;
   private boolean standingMovedOff = false;
   private boolean chestBackupCaptured = false;
   private boolean chestChangedByModule = false;
   private ItemStack preEnableChest = ItemStack.EMPTY;
   private BlockPos takeoffSpotTarget = null;
   private int takeoffPrepPathTicks = 0;
   private int takeoffEquipCooldown = 0;
   private int takeoffEquipAttempts = 0;
   private int takeoffAirTicks = 0;
   private boolean takeoffPrepActive = false;
   private final Set<BlockPos> takeoffFailedSpots = new HashSet<>();
   private int takeoffSpotRetries = 0;
   private boolean takeoffPathSeen = false;
   private int collectEquipCooldown = 0;
   private int flightElytraSwapCooldown = 0;
   private boolean flightElytraWarned = false;
   private final Object debugLock = new Object();

   private static SimplexNoiseSampler createIslandNoise(long worldSeed) {
      JRand rand = new JRand(worldSeed);
      rand.advance(LCG.JAVA.combine(17292L));
      return new SimplexNoiseSampler(rand);
   }

   private void btnOff() {
      this.btnSelfSet = true;
      this.btnStart.set(false);
      this.btnSelfSet = false;
   }

   public ElytraCollector() {
      super(AddonTemplate.CATEGORY, "FO 鞘翅采集", "全自动找末地城鞘翅：种子定位 + \n龙头精确定位 + 高度保持飞行 + 缓降 + \nBaritone 寻路 + 打展示框捡鞘翅.");
   }

   @Override
   public WWidget getWidget(GuiTheme theme) {
      WSection section = theme.section("黑名单", true);
      WButton clear = section.add(theme.button("清除黑名单")).expandX().widget();
      clear.action = () -> {
         synchronized ((List)this.blacklist.get()) {
            this.blacklist.get().clear();
         }

         this.info("黑名单已清空.");
      };
      return section;
   }

   @Override
   public void onActivate() {
      this.chestBackupCaptured = false;
      this.chestChangedByModule = false;
      this.preEnableChest = ItemStack.EMPTY;
      this.captureChestBackup();
      this.takeoffSpotTarget = null;
      this.takeoffFailedSpots.clear();
      this.takeoffSpotRetries = 0;
      this.takeoffPathSeen = false;
      this.takeoffPrepPathTicks = 0;
      this.takeoffEquipCooldown = 0;
      this.takeoffEquipAttempts = 0;
      this.takeoffAirTicks = 0;
      this.takeoffPrepActive = false;
      this.collectEquipCooldown = 0;
      this.flightElytraSwapCooldown = 0;
      this.flightElytraWarned = false;
      if (this.autoTrash.get()) {
         AutoTrash trash = Modules.get().get(AutoTrash.class);
         if (trash != null) {
            TrashLinkConfig config = this.trashLinkSettings.toConfig();
            trash.enableForLink(this, config);
            this.linkedTrash = true;
            this.info(
               "已联动开启 FO 自动扔垃圾（模式: "
                  + config.mode()
                  + "，白名单 "
                  + config.whitelist().size()
                  + " 项，黑名单 "
                  + config.blacklist().size()
                  + " 项）."
            );
         }
      }

      this.antiClimbActive = false;
      this.antiClimbTicks = 0;
      this.antiClearStreak = 0;
      this.smoothedPitch = 37.72F;
      if (this.btnStart.get() && this.state == ElytraCollector.State.IDLE && this.mc.player != null && this.mc.level != null) {
         this.start();
      }
   }

   @Override
   public void onDeactivate() {
      if (this.linkedTrash) {
         AutoTrash trash = Modules.get().get(AutoTrash.class);
         if (trash != null) {
            trash.disableForLink(this);
         }

         this.linkedTrash = false;
      }

      this.searchCancelled = true;
      this.searchGeneration++;
      this.searchThread = null;
      this.state = ElytraCollector.State.IDLE;
      this.ships.clear();
      this.pullUpSuppressed = false;
      this.landingRecover = false;
      this.recoveryYaw = 0.0F;
      this.recoverStageTick = 0;
      this.storagePhase = ElytraCollector.StoragePhase.NONE;
      this.storageTick = 0;
      this.boxInventorySlot = -1;
      this.resetStorageClick();
      this.releaseForward();
      PathManagers.get().stop();
      this.takeoffSpotTarget = null;
      this.takeoffFailedSpots.clear();
      this.takeoffSpotRetries = 0;
      this.takeoffPathSeen = false;
      this.takeoffPrepPathTicks = 0;
      this.takeoffEquipCooldown = 0;
      this.takeoffEquipAttempts = 0;
      this.takeoffAirTicks = 0;
      this.takeoffPrepActive = false;
      this.collectEquipCooldown = 0;
      this.flightElytraSwapCooldown = 0;
      this.flightElytraWarned = false;
      this.restorePreEnableChestIfNeeded();
   }

   private void resetStorageClick() {
      this.moveQueue.clear();
      this.moveState = 0;
      this.moveSrc = -1;
      this.moveDst = -1;
      this.pickStep = 0;
      this.pickEcSlot = -1;
      this.pickInvSlot = -1;
      this.fillIndex = -1;
      this.takeRule = 0;
      this.takeSlot = -1;
      this.takeNeed = 0;
      this.takeStuckSlot = -1;
      this.takeStuckTicks = 0;
      this.takeEmptyTicks = 0;
      this.takeFailedItems.clear();
      this.fillStuckSlot = -1;
      this.fillStuckTicks = 0;
      this.openRetry = 0;
      this.boxPurposeSupply = false;
      this.ecOpenFailCount = 0;
      this.supplyScanStart = 0;
      this.standingMovedOff = false;
   }

   private void start() {
      if (this.mc.player == null || this.mc.level == null) {
         this.btnOff();
      } else if (this.state != ElytraCollector.State.IDLE && this.state != ElytraCollector.State.DONE) {
         this.btnOff();
      } else {
         this.state = ElytraCollector.State.SEARCHING;
         this.searchExtends = 0;
         this.takeoffFacing = null;
         this.landingRecover = false;
         this.recoveryYaw = 0.0F;
         this.recoverStageTick = 0;
         this.storagePhase = ElytraCollector.StoragePhase.NONE;
         this.storageTick = 0;
         this.boxInventorySlot = -1;
         this.takeoffFailedSpots.clear();
         this.takeoffSpotRetries = 0;
         this.takeoffPathSeen = false;
         this.takeoffPrepActive = false;
         this.collectEquipCooldown = 0;
         this.flightElytraSwapCooldown = 0;
         this.flightElytraWarned = false;
         this.info("开始搜索末地城 (范围=" + this.searchRange.get() + " 方块)...");
         if (this.parseSupplies().isEmpty()) {
            this.info("物资列表为空，自动补货已跳过 (如需补货请在存储分组中配置).");
         }

         if (this.debugSetting.get()) {
            this.info("调试日志文件: " + this.debugFilePath().toAbsolutePath());
         }

         this.launchSearch();
      }
   }

   private void launchSearch() {
      this.searchCancelled = false;
      int gen = ++this.searchGeneration;
      Thread t = new Thread(() -> this.searchShips(gen), "ElytraCollector-Search");
      t.setDaemon(true);
      this.searchThread = t;
      t.start();
   }

   private void searchShips(int generation) {
      try {
         if (this.searchCancelled || generation != this.searchGeneration) {
            return;
         }

         this.worldSeed = this.parseSeed(this.seedSetting.get());
         EndCity endCity = new EndCity(VERSION);
         EndCityGenerator generator = new EndCityGenerator(VERSION);
         ChunkRand rand = new ChunkRand();
         EndBiomeSource biomeSource = new EndBiomeSource(VERSION, this.worldSeed);
         this.islandNoise = createIslandNoise(this.worldSeed);
         this.base3dNoise = new BlendedNoise(new LegacyRandomSource(this.worldSeed), 0.25, 0.25, 80.0, 160.0, 4.0);
         EndTerrainGenerator terrainGen = new EndTerrainGenerator(biomeSource);
         int px = (int)Math.floor(this.mc.player.getX());
         int pz = (int)Math.floor(this.mc.player.getZ());
         int spacing = endCity.getSpacing();
         int range = this.searchRange.get() + this.searchExtends * 500;
         int regionRange = range / (spacing * 16) + 1;
         int prx = Math.floorDiv(px >> 4, spacing);
         int prz = Math.floorDiv(pz >> 4, spacing);
         List<ElytraCollector.ShipTarget> found = new ArrayList<>();

         for (int drx = -regionRange; drx <= regionRange; drx++) {
            if (this.searchCancelled || generation != this.searchGeneration) {
               return;
            }

            for (int drz = -regionRange; drz <= regionRange; drz++) {
               int rx = prx + drx;
               int rz = prz + drz;
               CPos city = endCity.getInRegion(this.worldSeed, rx, rz, rand);
               if (city != null && endCity.canSpawn(city, biomeSource) && endCity.canGenerate(city, terrainGen)) {
                  generator.generate(terrainGen, city.getX(), city.getZ(), rand);
                  boolean hasShip = generator.hasShip();
                  if (hasShip) {
                     ElytraCollector.ShipTarget t = this.extractShip(generator, city);
                     if (t != null && !this.isBlacklisted(t.headPos) && !this.sessionSkip.contains(this.blacklistKey(t.headPos))) {
                        found.add(t);
                        if (this.debugSetting.get()) {
                           this.debugLog(
                              "ship city=("
                                 + city.getX()
                                 + ","
                                 + city.getZ()
                                 + ") head=("
                                 + t.headPos.getX()
                                 + ","
                                 + t.headPos.getY()
                                 + ","
                                 + t.headPos.getZ()
                                 + ") facing="
                                 + t.facing
                                 + " E="
                                 + String.format("%.4f", this.endIslandDensity(city.getX() * 16 + 8, city.getZ() * 16 + 8))
                           );
                        }
                     }
                  }

                  generator.reset();
               }
            }
         }

         if (this.searchCancelled || generation != this.searchGeneration) {
            return;
         }

         int before = found.size();
         boolean n = this.searchNorth.get();
         boolean s = this.searchSouth.get();
         boolean e = this.searchEast.get();
         boolean w = this.searchWest.get();
         found.removeIf(tx -> !DirectionFilter.shouldKeep(px, pz, tx.headPos.getX(), tx.headPos.getZ(), n, s, e, w));
         if (before != found.size()) {
            this.info("方向过滤: 候船 " + before + " → 保留 " + found.size() + " (北=" + n + " 南=" + s + " 东=" + e + " 西=" + w + ").");
         }

         found.sort(Comparator.comparingInt(sx -> (sx.headPos.getX() - px) * (sx.headPos.getX() - px) + (sx.headPos.getZ() - pz) * (sx.headPos.getZ() - pz)));
         this.ships.clear();
         this.ships.addAll(found);
         this.targetIndex = 0;
         synchronized ((List)this.searchResults.get()) {
            this.searchResults.get().clear();

            for (ElytraCollector.ShipTarget t : found) {
               this.searchResults.get().add(t.headPos.getX() + "," + t.headPos.getY() + "," + t.headPos.getZ() + "," + t.facing);
            }
         }

         this.info("找到 " + this.ships.size() + " 艘带船末地城 (已排除黑名单, 范围=" + range + ").");
         if (this.ships.isEmpty()) {
            if (this.searchExtends < 10) {
               this.searchExtends++;
               this.info("范围内没有末地船，扩大范围 +" + this.searchExtends * 500 + " 格重新搜索...");
               this.launchSearch();
            } else {
               this.searchExtends = 0;
               this.completeTask("范围内没有末地船，任务完成.");
            }
         } else {
            this.searchExtends = 0;
            if (this.state == ElytraCollector.State.SEARCHING) {
               this.firstFireworkDone = false;
               this.state = ElytraCollector.State.RISING;
               this.stateTick = 0;
            }
         }
      } catch (Exception e) {
         if (!this.searchCancelled && generation == this.searchGeneration) {
            this.error("搜索失败: " + e.getMessage());
            this.state = ElytraCollector.State.IDLE;
            this.btnOff();
         }
      }
   }

   private ElytraCollector.ShipTarget extractShip(EndCityGenerator generator, CPos chunk) {
      try {
         BlockPos itemFrame = null;
         int sternX = 0;
         int sternZ = 0;
         int sternCount = 0;

         for (Pair<Generator.ILootType, BPos> p : generator.getChestsPos()) {
            Generator.ILootType lt = p.getFirst();
            BPos b = p.getSecond();
            if (lt == EndCityGenerator.LootType.SHIP_ELYTRA) {
               itemFrame = new BlockPos(b.getX(), b.getY(), b.getZ());
            } else if (lt == EndCityGenerator.LootType.SHIP_SENTRY_2 || lt == EndCityGenerator.LootType.SHIP_SENTRY_3) {
               sternX += b.getX();
               sternZ += b.getZ();
               sternCount++;
            }
         }

         if (itemFrame != null && sternCount != 0) {
            int dx = sternX / sternCount - itemFrame.getX();
            int dz = sternZ / sternCount - itemFrame.getZ();
            Direction behind = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
            Direction facing = behind.getOpposite();
            BlockPos head = itemFrame.relative(facing, 7).relative(Direction.UP, 3);
            return new ElytraCollector.ShipTarget(chunk, head, facing);
         } else {
            return null;
         }
      } catch (Exception e) {
         return null;
      }
   }

   private void beginFlyToTarget() {
      if (this.targetIndex >= this.ships.size()) {
         this.completeTask("全部末地城已处理，任务完成.");
      } else {
         this.current = this.ships.get(this.targetIndex);
         this.waypoints = ElytraCollector.ShipWaypoints.from(this.current.headPos, this.current.facing);
         this.climbing = false;
         this.antiClimbActive = false;
         this.antiClimbTicks = 0;
         this.antiClearStreak = 0;
         this.smoothedPitch = 37.72F;
         this.headFound = false;
         this.frameAirChecked = false;
         this.frameAirEmpty = false;
         this.frameAirScanTicks = 0;
         this.exactHead = null;
         this.nearTicks = 0;
         this.scanAttempts = 0;
         this.firstFireworkDone = false;
         this.landingRecover = false;
         this.recoverCount = 0;
         this.stateTick = 0;
         this.info("飞向最近未去过的船，朝向=" + directionLabel(this.current.facing));
         this.state = ElytraCollector.State.FLYING;
      }
   }

   @EventHandler
   private void onTick(Pre event) {
      try {
         if (this.mc.player == null || this.mc.level == null) {
            return;
         }

         this.stateTick++;
         if (this.state != ElytraCollector.State.IDLE
            && this.state != ElytraCollector.State.DONE
            && this.lowYExit.get()
            && this.mc.player.getY() < this.lowYThreshold.get().intValue()) {
            this.warning("当前高度低于阈值 " + this.lowYThreshold.get() + "，自动退出游戏.");
            this.emergencyExit("FO 鞘翅采集: Y 低于阈值 " + this.lowYThreshold.get() + "，自动退出游戏保护");
            return;
         }

         if (this.pullUpSuppressed) {
            return;
         }

         if (this.storagePhase != ElytraCollector.StoragePhase.NONE) {
            this.onStorageTick();
            return;
         }

         if (this.state == ElytraCollector.State.IDLE) {
            this.restorePreEnableChestIfNeeded();
         } else if (!this.mc.player.onGround()
            && (this.state == ElytraCollector.State.FLYING
               || this.state == ElytraCollector.State.LANDING
               || (this.state == ElytraCollector.State.RISING && this.landingRecover))) {
            this.maintainFlightElytra();
         }

         switch (this.state) {
            case RISING:
               this.onRising();
               break;
            case FLYING:
               this.onFlying();
               break;
            case LANDING:
               this.onLanding();
               break;
            case COLLECTING:
               this.onCollecting();
         }
      } catch (Throwable t) {
         this.error("任务异常: " + t);
         t.printStackTrace();
         this.stopTask("任务异常，停止任务.");
      }
   }

   private void onRising() {
      if (this.stateTick == 1) {
         this.takeoffSpotTarget = null;
         this.takeoffFailedSpots.clear();
         this.takeoffSpotRetries = 0;
         this.takeoffPathSeen = false;
         this.takeoffPrepPathTicks = 0;
         this.takeoffEquipCooldown = 0;
         this.takeoffEquipAttempts = 0;
         this.takeoffAirTicks = 0;
         this.takeoffPrepActive = false;
         this.flightElytraSwapCooldown = 0;
         this.flightElytraWarned = false;
      }

      if (!this.landingRecover) {
         if (this.mc.player.onGround() && this.stateTick <= 2) {
            this.maybeStartSession();
            if (this.storagePhase != ElytraCollector.StoragePhase.NONE) {
               return;
            }
         }

         if (!this.prepareTakeoff()) {
            this.takeoffAirTicks = 0;
            this.releaseForward();
            return;
         }

         if (this.takeoffAirTicks++ > 400) {
            this.stopTask("起飞超时 (可能没穿鞘翅或没有烟花).");
            this.releaseForward();
            return;
         }
      }

      if (this.landingRecover) {
         this.recoverStageTick++;
         if (this.recoverStage == 0) {
            this.rotateFastTo(this.recoveryYaw, this.mc.player.getXRot());
         } else {
            this.rotateTo(this.yawTowards(this.waypoints.landing), 37.72F);
         }
      } else if (this.takeoffFacing != null) {
         this.faceDirection(this.takeoffFacing);
      }

      if (!this.landingRecover || this.recoverStage != 1) {
         this.mc.player.setXRot(-45.0F);
      }

      this.mc.options.keyUp.setDown(true);
      if (!this.mc.player.isFallFlying()) {
         if (this.mc.player.onGround()) {
            PathManagers.get().stop();
            this.mc.player.jumpFromGround();
         } else if (this.stateTick % 4 == 0) {
            this.mc.player.connection.send(new ServerboundPlayerCommandPacket(this.mc.player, Action.START_FALL_FLYING));
         }
      } else {
         if (!this.firstFireworkDone) {
            this.useFirework();
            this.firstFireworkDone = true;
            this.lastFireworkTick = this.stateTick;
         } else if ((!this.landingRecover || this.recoverStage != 1)
            && this.stateTick - this.lastFireworkTick >= Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0))) {
            this.useFirework();
            this.lastFireworkTick = this.stateTick;
         }

         if (this.landingRecover) {
            BlockPos lp = this.waypoints.landing;
            if (this.recoverStage == 0) {
               if (this.mc.player.getY() >= lp.getY() + 25 || this.recoverStageTick > 600) {
                  this.recoverStage = 1;
                  this.recoverStageTick = 0;
                  this.info("已拉升到降落点上方 25 格，用 pitch40 模式飞向降落点.");
               }
            } else if (this.horizontalDistance(lp) <= 3.0 || this.recoverStageTick > 600) {
               this.releaseForward();
               this.landingRecover = false;
               this.recoverStage = 0;
               this.recoverStageTick = 0;
               this.info("已回到降落点上方，进入缓降.");
               this.state = ElytraCollector.State.LANDING;
               this.stateTick = 0;
            }
         } else if (this.mc.player.getY() >= this.riseHeight.get().intValue()) {
            if (this.ships.isEmpty()) {
               this.mc.player.setXRot(-20.0F);
               this.mc.options.keyUp.setDown(true);
            } else {
               this.releaseForward();
               this.firstFireworkDone = false;
               this.beginFlyToTarget();
            }
         }
      }
   }

   private boolean prepareTakeoff() {
      if (!this.mc.player.onGround()) {
         if (this.takeoffPrepActive || this.takeoffSpotTarget != null) {
            // 还在寻路/准备起飞点途中，Baritone 跳跃导致的离地不能触发起飞.
            return false;
         }

         return this.prepareAirborneElytra();
      }

      Direction dir = this.takeoffDirection();
      BlockPos feet = this.mc.player.blockPosition();
      float takeoffYaw = this.takeoffFacing != null ? yawForDirection(this.takeoffFacing) : this.mc.player.getYRot();
      if (this.isOpenSkyTakeoffSpot(feet, takeoffYaw)) {
         if (this.takeoffSpotTarget != null || PathManagers.get().isPathing()) {
            boolean arrived = this.takeoffSpotTarget != null;
            PathManagers.get().stop();
            this.takeoffSpotTarget = null;
            this.takeoffFailedSpots.clear();
            this.takeoffSpotRetries = 0;
            this.takeoffPathSeen = false;
            this.takeoffPrepPathTicks = 0;
            this.takeoffAirTicks = 0;
            if (arrived) {
               this.info("已到达露天起飞点.");
            }
         }

         // 到达露天起飞点后才换成鞘翅.
         if (!this.isWearingUsableElytra()) {
            this.takeoffPrepActive = true;
            if (this.takeoffEquipCooldown > 0) {
               this.takeoffEquipCooldown--;
               return false;
            }

            int slot = this.findUsableElytraSlot();
            if (slot == -1) {
               this.stopTask("起飞前检查失败: 未找到剩余耐久>=" + MIN_USABLE_ELYTRA_DURABILITY + "的鞘翅，停止任务.");
               return false;
            }

            if (this.takeoffEquipAttempts >= 10) {
               this.stopTask("起飞前装备鞘翅超时，停止任务.");
               return false;
            }

            this.equipElytraFromSlot(slot);
            this.takeoffEquipAttempts++;
            this.takeoffEquipCooldown = 5;
            return false;
         }

         this.takeoffEquipAttempts = 0;
         this.flightElytraWarned = false;
         if (this.takeoffFacing != null) {
            float targetYaw = yawForDirection(this.takeoffFacing);
            float diff = targetYaw - this.mc.player.getYRot();

            while (diff > 180.0F) {
               diff -= 360.0F;
            }

            while (diff < -180.0F) {
               diff += 360.0F;
            }

            if (Math.abs(diff) > 5.0F) {
               this.takeoffPrepActive = true;
               this.faceDirection(this.takeoffFacing);
               return false;
            }
         }

         this.takeoffPrepActive = false;
         return true;
      }

      // 当前点不露天: 先寻路到足够远的露天起飞点，途中不换鞘翅也不起飞.
      this.takeoffPrepActive = true;
      this.takeoffEquipAttempts = 0;
      this.releaseForward();
      if (this.takeoffSpotTarget == null) {
         BlockPos spot = this.findNearbyOpenTakeoffSpot(dir);
         if (spot == null) {
            this.stopTask("附近找不到足够远的露天起飞点，停止任务.");
            return false;
         }

         if (this.takeoffFacing == null) {
            this.takeoffFacing = dir;
         }

         this.takeoffSpotTarget = spot;
         this.takeoffPrepPathTicks = 0;
         this.takeoffPathSeen = false;
         this.info("当前起飞点不露天，寻路前往附近露天点 (" + spot.getX() + "," + spot.getY() + "," + spot.getZ() + ").");
         PathManagers.get().moveTo(spot, false);
         return false;
      }

      this.takeoffPrepPathTicks++;
      if (this.takeoffPrepPathTicks > 600) {
         this.stopTask("前往露天起飞点超时，停止任务.");
         return false;
      }

      if (PathManagers.get().isPathing()) {
         this.takeoffPathSeen = true;
         return false;
      }

      if (this.takeoffPathSeen) {
         this.retryTakeoffSpot("未能到达露天起飞点，改为寻找其他更远的露天点.");
         return false;
      }

      if (this.takeoffPrepPathTicks >= 60 && this.takeoffPrepPathTicks % 20 == 0) {
         if (this.horizontalDistance(this.takeoffSpotTarget) <= 2.0) {
            // Baritone 会把距离目标 1 格内判定为到达；这里避免原地反复重建同一目标.
            this.retryTakeoffSpot("目标点过近，改为寻找更远的露天点.");
         } else {
            PathManagers.get().moveTo(this.takeoffSpotTarget, false);
         }
      }

      return false;
   }

   private boolean prepareAirborneElytra() {
      if (this.isWearingUsableElytra()) {
         this.takeoffEquipAttempts = 0;
         this.flightElytraWarned = false;
         return true;
      }

      if (this.takeoffEquipCooldown > 0) {
         this.takeoffEquipCooldown--;
      } else {
         int slot = this.findUsableElytraSlot();
         if (slot != -1) {
            if (this.takeoffEquipAttempts < 10) {
               this.equipElytraFromSlot(slot);
               this.takeoffEquipAttempts++;
               this.takeoffEquipCooldown = 5;
            } else if (!this.flightElytraWarned) {
               this.warning("空中更换鞘翅失败，继续使用当前鞘翅.");
               this.flightElytraWarned = true;
            }
         } else if (!this.flightElytraWarned) {
            this.warning("空中鞘翅剩余耐久低于 " + MIN_USABLE_ELYTRA_DURABILITY + " 或已损坏，背包没有可用替换鞘翅.");
            this.flightElytraWarned = true;
         }
      }

      return true;
   }

   private void retryTakeoffSpot(String message) {
      if (this.takeoffSpotTarget != null) {
         this.takeoffFailedSpots.add(this.takeoffSpotTarget);
      }

      this.takeoffSpotTarget = null;
      this.takeoffPathSeen = false;
      this.takeoffPrepPathTicks = 0;
      this.takeoffSpotRetries++;
      if (this.takeoffSpotRetries > 3) {
         this.stopTask("前往露天起飞点失败，停止任务.");
      } else {
         this.info(message);
      }
   }

   private Direction takeoffDirection() {
      if (this.takeoffFacing != null) {
         return this.takeoffFacing;
      }

      return this.mc.player != null ? Direction.fromYRot(this.mc.player.getYRot()) : Direction.NORTH;
   }

   private boolean isOpenSkyTakeoffSpot(BlockPos feet, float takeoffYaw) {
      if (this.mc.level == null || feet == null) {
         return false;
      }

      int x = feet.getX();
      int y = feet.getY();
      int z = feet.getZ();
      if (!this.mc.level.isInsideBuildHeight(y) || !this.mc.level.isInsideBuildHeight(y + 1)) {
         return false;
      }

      if (!this.mc.level.hasChunk(x >> 4, z >> 4)) {
         return false;
      }

      // 头顶 1x1 必须全部露天.
      if (this.mc.level.getHeight(Types.MOTION_BLOCKING, x, z) > y + 1) {
         return false;
      }

      // 45 度起飞轨迹: 只检查实际朝向前方、沿对角线上升时身体会接触到的方块 (1 格宽).
      double rad = Math.toRadians(takeoffYaw);
      double dirX = -Math.sin(rad);
      double dirZ = Math.cos(rad);
      double baseX = x + 0.5;
      double baseZ = z + 0.5;
      MutableBlockPos m = new MutableBlockPos();

      for (int d = 1; d <= 5; d++) {
         int fx = (int)Math.floor(baseX + dirX * d);
         int fz = (int)Math.floor(baseZ + dirZ * d);
         if (!this.mc.level.hasChunk(fx >> 4, fz >> 4)) {
            return false;
         }

         for (int up = 0; up <= 1; up++) {
            int wy = y + d + up;
            if (wy > this.mc.level.getMaxY()) {
               continue;
            }

            m.set(fx, wy, fz);
            if (this.mc.level.getBlockState(m).blocksMotion()) {
               return false;
            }
         }
      }

      return true;
   }

   private boolean isStandableOpenSpot(BlockPos feet, Direction dir) {
      if (this.mc.level == null || !this.mc.level.isInsideBuildHeight(feet)) {
         return false;
      }

      BlockState below = this.mc.level.getBlockState(feet.below());
      if (below.isAir() || !below.blocksMotion()) {
         return false;
      }

      return this.isOpenSkyTakeoffSpot(feet, yawForDirection(dir));
   }

   private BlockPos findNearbyOpenTakeoffSpot(Direction dir) {
      if (this.mc.level == null || this.mc.player == null) {
         return null;
      }

      BlockPos origin = this.mc.player.blockPosition();
      // 目标至少离当前位置 3 格，避免 Baritone 把距离 1 格内判定为到达而不实际移动.
      BlockPos spot = this.findNearbyOpenTakeoffSpot(dir, origin, 9.0);
      if (spot == null) {
         spot = this.findNearbyOpenTakeoffSpot(dir, origin, 4.0);
      }

      return spot;
   }

   private BlockPos findNearbyOpenTakeoffSpot(Direction dir, BlockPos origin, double minDistSq) {
      int radius = 24;
      int maxY = this.mc.level.getMaxY();

      for (int r = 1; r <= radius; r++) {
         BlockPos best = null;
         double bestScore = Double.MAX_VALUE;

         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                  continue;
               }

               if (dx * dx + dz * dz > radius * radius || dx * dx + dz * dz < minDistSq) {
                  continue;
               }

               int x = origin.getX() + dx;
               int z = origin.getZ() + dz;
               if (!this.mc.level.hasChunk(x >> 4, z >> 4)) {
                  continue;
               }

               int surfaceY = this.mc.level.getHeight(Types.MOTION_BLOCKING, x, z);
               if (surfaceY <= this.mc.level.getMinY() || surfaceY > maxY) {
                  continue;
               }

               int dy = surfaceY - origin.getY();
               if (Math.abs(dy) > 32) {
                  continue;
               }

               BlockPos candidate = new BlockPos(x, surfaceY, z);
               if (this.takeoffFailedSpots.contains(candidate)) {
                  continue;
               }

               if (!this.isStandableOpenSpot(candidate, dir)) {
                  continue;
               }

               double score = dx * dx + dz * dz + dy * dy * 0.25;
               if (score < bestScore) {
                  bestScore = score;
                  best = candidate;
               }
            }
         }

         if (best != null) {
            return best;
         }
      }

      return null;
   }

   private void onFlying() {
      if (!this.mc.player.isFallFlying()) {
         if (this.mc.player.onGround()) {
            this.firstFireworkDone = false;
            this.takeoffFacing = null;
            this.state = ElytraCollector.State.RISING;
            this.stateTick = 0;
         } else {
            this.mc.player.connection.send(new ServerboundPlayerCommandPacket(this.mc.player, Action.START_FALL_FLYING));
         }
      } else {
         BlockPos lp = this.waypoints.landing;
         if (!this.headFound) {
            if (this.horizontalDistance(lp) < 80.0) {
               this.nearTicks++;
               if (this.nearTicks == 1 && this.debugSetting.get() && !this.cityTerrainHigh()) {
                  this.debugLog("注意: 地形高度判断不足 (船可能在虚空上)，改由龙头扫描确认.");
               }

               if (this.nearTicks % 20 == 0) {
                  boolean loaded = true;

                  for (int dx = -1; dx <= 1 && loaded; dx++) {
                     for (int dz = -1; dz <= 1; dz++) {
                        if (!this.mc.level.hasChunk((this.current.headPos.getX() >> 4) + dx, (this.current.headPos.getZ() >> 4) + dz)) {
                           loaded = false;
                           break;
                        }
                     }
                  }

                  if (loaded) {
                     this.scanAttempts++;
                     ElytraCollector.DragonHead exact = this.findDragonHead(this.current.headPos, 10, 40);
                     if (exact != null) {
                        this.exactHead = exact.pos;
                        this.waypoints = ElytraCollector.ShipWaypoints.from(this.exactHead, this.current.facing);
                        this.headFound = true;
                        this.info("已确认龙头，朝向=" + directionLabel(this.current.facing));
                        if (this.debugSetting.get()) {
                           int realTop = this.mc.level.getHeight(Types.WORLD_SURFACE, this.exactHead.getX(), this.exactHead.getZ());
                           this.debugLog(
                              "head=("
                                 + this.exactHead.getX()
                                 + ","
                                 + this.exactHead.getY()
                                 + ","
                                 + this.exactHead.getZ()
                                 + ") 龙头下地表="
                                 + realTop
                                 + " seedY="
                                 + this.current.headPos.getY()
                           );
                        }
                     } else {
                        this.info("检测龙头第 " + this.scanAttempts + "/7 次未找到");
                     }
                  }
               }

               if (!this.headFound && this.scanAttempts >= 7) {
                  ElytraCollector.DragonHead last = this.findDragonHead(this.current.headPos, 10, 200);
                  if (last == null) {
                     this.warning("检测 7 次且整列无龙头，判定为假城，加入黑名单并重新搜索.");
                     this.addBlacklist(this.current.headPos);
                     this.sessionSkip.add(this.blacklistKey(this.current.headPos));
                     this.ships.clear();
                     this.targetIndex = 0;
                     this.searchExtends = 0;
                     this.takeoffFacing = null;
                     this.firstFireworkDone = false;
                     this.state = ElytraCollector.State.RISING;
                     this.stateTick = 0;
                     this.launchSearch();
                     return;
                  }

                  this.exactHead = last.pos;
                  this.waypoints = ElytraCollector.ShipWaypoints.from(this.exactHead, this.current.facing);
                  this.headFound = true;
                  this.info("整列扫描发现龙头: " + this.exactHead + " 朝向=" + this.current.facing);
               }
            } else {
               this.nearTicks = 0;
            }

            if (this.headFound) {
               this.stateTick = 0;
            }
         }

         if (this.headFound && !this.frameAirChecked) {
            if (this.frameAirScanTicks % 20 == 0) {
               ItemFrame airFrame = this.findFrameAt(this.waypoints.p3);
               if (airFrame != null) {
                  this.frameAirChecked = true;
                  this.frameAirEmpty = airFrame.getItem().getItem() != Items.ELYTRA;
                  if (this.frameAirEmpty) {
                     this.info("展示框里没有鞘翅，不降落：拉升到 max-height 以上后跳过该船.");
                     this.climbing = true;
                  } else {
                     this.info("展示框里有鞘翅，按原计划降落.");
                  }
               }
            }

            this.frameAirScanTicks++;
            if (this.frameAirScanTicks > 120) {
               this.frameAirChecked = true;
               this.frameAirEmpty = true;
               this.info("空中未找到展示框实体，按无鞘翅处理 (跳过该船).");
            }
         }

         float yaw = this.yawTowards(lp);
         double y = this.mc.player.getY();
         if (this.climbing) {
            if (y >= this.maxHeight.get().intValue()) {
               this.climbing = false;
            }
         } else if (y <= this.minHeight.get().intValue()) {
            this.climbing = true;
         }

         if (this.horizontalDistance(lp) > 48.0) {
            this.updateAntiChunkClimb();
         } else {
            this.antiClimbActive = false;
            this.antiClimbTicks = 0;
            this.antiClearStreak = 0;
         }

         float targetPitch = this.climbing ? -54.77F : 37.72F;
         if (this.pitchSmooth.get()) {
            float smoothSpeed = this.climbing ? this.pitchRotateUp.get().floatValue() : this.pitchRotateDown.get().floatValue();
            this.smoothedPitch = AntiChunkLogic.stepToward(this.smoothedPitch, targetPitch, smoothSpeed);
         } else {
            this.smoothedPitch = targetPitch;
         }

         this.rotateTo(yaw, this.smoothedPitch);
         this.mc.options.keyUp.setDown(true);
         if (this.frameAirEmpty) {
            if (!(this.mc.player.getY() < this.maxHeight.get().intValue())) {
               this.leaveShipNow();
               return;
            }

            this.climbing = true;
            if (this.stateTick - this.lastFireworkTick >= Math.max(1L, Math.round(this.fireworkInterval.get() * 20.0))) {
               this.useFirework();
               this.lastFireworkTick = this.stateTick;
            }
         } else if (this.headFound && this.horizontalDistance(lp) <= 3.0) {
            this.state = ElytraCollector.State.LANDING;
            this.stateTick = 0;
         }
      }
   }

   void abortStorageForPullUp() {
      if (this.storagePhase != ElytraCollector.StoragePhase.NONE) {
         if (this.isContainerOpen()) {
            this.mc.player.closeContainer();
         }

         PathManagers.get().stop();
         this.releaseForward();
         this.storagePhase = ElytraCollector.StoragePhase.NONE;
         this.storageTick = 0;
         this.resetStorageClick();
         this.info("危险高度: 中止存储会话，强制拉升.");
      }
   }

   boolean isLandingOrRecovering() {
      return this.state == ElytraCollector.State.LANDING || this.landingRecover;
   }

   boolean isPullUpSuppressed() {
      return this.pullUpSuppressed;
   }

   void setPullUpSuppressed(boolean suppressed) {
      this.pullUpSuppressed = suppressed;
      if (!suppressed) {
         this.releaseForward();
      }
   }

   private void onLanding() {
      BlockPos lp = this.waypoints.landing;
      double hDist = this.horizontalDistance(lp);
      if (!this.landingRecover && !this.mc.player.onGround() && this.mc.player.getY() < lp.getY() - 10) {
         this.recoverCount++;
         if (this.recoverCount > 3) {
            this.stopTask("多次偏离降落点无法降落，停止任务.");
         } else {
            this.landingRecover = true;
            this.recoverStage = 0;
            this.recoverStageTick = 0;
            this.recoveryYaw = this.yawTowards(lp) + 180.0F;
            this.firstFireworkDone = false;
            this.info("低于降落点 10 格，反向拉升 (目标降落点上方 25 格).");
            this.state = ElytraCollector.State.RISING;
            this.stateTick = 0;
         }
      } else if (this.mc.player.onGround()) {
         if (hDist < 3.0) {
            this.releaseForward();
            this.recoverCount = 0;
            this.info("已降落在降落点.");
            this.state = ElytraCollector.State.COLLECTING;
            this.collectStep = ElytraCollector.CollectStep.TO_P1;
            this.stateTick = 0;
            this.beginCollectStep();
         } else {
            if (this.stateTick < 6 || !PathManagers.get().isPathing()) {
               PathManagers.get().moveTo(lp, false);
            }

            if (this.stateTick > 6 && !PathManagers.get().isPathing() && hDist < 2.5) {
               this.releaseForward();
               this.state = ElytraCollector.State.COLLECTING;
               this.collectStep = ElytraCollector.CollectStep.TO_P1;
               this.stateTick = 0;
               this.beginCollectStep();
            }
         }
      } else if (!this.mc.player.isFallFlying()) {
         this.mc.player.connection.send(new ServerboundPlayerCommandPacket(this.mc.player, Action.START_FALL_FLYING));
      } else {
         double ddx = this.mc.player.getX() - (lp.getX() + 0.5);
         double ddy = this.mc.player.getY() - (lp.getY() + 0.5);
         double ddz = this.mc.player.getZ() - (lp.getZ() + 0.5);
         if (ddx * ddx + ddy * ddy + ddz * ddz > 400.0) {
            this.mc.player.setYRot(this.yawTowards(lp));
            this.mc.player.setXRot(55.0F);
            this.mc.options.keyUp.setDown(true);
         } else {
            if (hDist > 3.0) {
               double dy = this.mc.player.getY() - (lp.getY() + 1);
               this.mc.player.setYRot(this.yawTowards(lp));
               this.mc.player.setXRot((float)Math.min(45.0, Math.max(5.0, dy * 0.8)));
               this.mc.options.keyUp.setDown(true);
            } else {
               this.releaseForward();
               this.mc.player.setXRot(0.0F);
               if (this.stateTick % 2 == 0) {
                  this.mc.player.setYRot(this.mc.player.getYRot() + 180.0F);
               }
            }
         }
      }
   }

   private void beginCollectStep() {
      if (this.waypoints == null) {
         this.state = ElytraCollector.State.RISING;
      } else {
         switch (this.collectStep) {
            case TO_P1:
               PathManagers.get().moveTo(this.waypoints.p1, false);
               break;
            case TO_P2:
               PathManagers.get().moveTo(this.waypoints.p2, false);
            case WAIT_SHULKER:
            default:
               break;
            case TO_P3:
               PathManagers.get().moveTo(this.waypoints.p3, false);
               break;
            case HIT_FRAME:
               this.elytraBeforeFrame = this.countElytraMain();
               break;
            case PICK_UP:
               this.pickUpElytra();
               break;
            case EQUIP:
               this.equipElytra();
               break;
            case EXIT_P1:
               PathManagers.get().moveTo(this.waypoints.p1, false);
               break;
            case EXIT_LANDING:
               PathManagers.get().moveTo(this.waypoints.landing.below(4), false);
               break;
            case LEAVE_SHIP:
               PathManagers.get().moveTo(this.waypoints.landing.below(4), false);
         }
      }
   }

   private void onCollecting() {
      switch (this.collectStep) {
         case TO_P1:
            if (this.reached(this.waypoints.p1, 2.5)) {
               this.advance(ElytraCollector.CollectStep.TO_P2);
            }
            break;
         case TO_P2:
            if (this.reached(this.waypoints.p2, 2.5)) {
               this.advance(ElytraCollector.CollectStep.WAIT_SHULKER);
            }
            break;
         case WAIT_SHULKER:
            if (!this.hasShulkerAtGuard()) {
               this.advance(ElytraCollector.CollectStep.TO_P3);
            } else if (this.stateTick - this.lastGotoTick >= 20) {
               PathManagers.get().moveTo(this.waypoints.p2, false);
               this.lastGotoTick = this.stateTick;
            }
            break;
         case TO_P3:
            if (this.reached(this.waypoints.p3, 2.0)) {
               this.advance(ElytraCollector.CollectStep.HIT_FRAME);
            }
            break;
         case HIT_FRAME:
            ItemFrame frame = this.getNearestItemFrame(this.killAuraReach.get() + 2.0);
            if (frame != null && this.stateTick == 1) {
               this.frameHadElytra = frame.getItem().getItem() == Items.ELYTRA;
               if (!this.frameHadElytra) {
                  this.info("展示框里没有鞘翅，直接离开该船.");
                  this.leaveShipNow();
                  return;
               }
            }

            if ((this.stateTick <= 1 || this.stateTick % 20 == 0) && this.noElytraTicks < 3) {
               this.noElytraTicks++;
               this.hitItemFrame();
            }

            if (this.findDroppedElytra() != null || this.countElytraMain() > this.elytraBeforeFrame) {
               this.advance(ElytraCollector.CollectStep.PICK_UP);
            } else if (this.stateTick > 80) {
               this.info("攻击展示框后没有鞘翅掉落，直接离开该船.");
               this.leaveShipNow();
            }
            break;
         case PICK_UP:
            ItemEntity item = this.findDroppedElytra();
            if (item != null) {
               this.walkTowards(item.getX(), item.getZ());
               if (item.distanceToSqr(this.mc.player) < 1.2) {
                  this.mc.options.keyUp.setDown(false);
               }
            } else if (this.countElytraMain() > this.elytraBeforeFrame) {
               this.mc.options.keyUp.setDown(false);
               this.advance(ElytraCollector.CollectStep.EQUIP);
            } else if (this.stateTick > 60) {
               this.info("鞘翅掉落消失未拾取，直接离开该船.");
               this.leaveShipNow();
            }
            break;
         case EQUIP:
            if (this.collectEquipCooldown > 0) {
               this.collectEquipCooldown--;
            }

            if (this.isWearingBestUsableElytra()) {
               if (!this.pickupSessionDone) {
                  this.pickupSessionDone = true;
                  this.maybeStartSession();
                  if (this.storagePhase != ElytraCollector.StoragePhase.NONE) {
                     return;
                  }
               }

               this.advance(ElytraCollector.CollectStep.EXIT_P1);
            } else if (this.collectEquipCooldown == 0) {
               this.equipElytra();
            }
            break;
         case EXIT_P1:
            if (this.reached(this.waypoints.p1, 2.5)) {
               this.advance(ElytraCollector.CollectStep.EXIT_LANDING);
            }
            break;
         case EXIT_LANDING:
            if (this.reached(this.waypoints.landing, 2.5)) {
               this.addBlacklist(this.current.headPos);
               this.info("该船完成，加入黑名单.");
               this.finishShip();
            }
            break;
         case LEAVE_SHIP:
            if (this.reached(this.waypoints.landing.below(4), 2.5)) {
               this.releaseForward();
               this.info("已回到降落点，起飞离开.");
               this.state = ElytraCollector.State.RISING;
               this.stateTick = 0;
            }
      }
   }

   private void advance(ElytraCollector.CollectStep next) {
      this.collectStep = next;
      this.stateTick = 0;
      this.lastGotoTick = 0;
      this.noElytraTicks = 0;
      this.frameHadElytra = false;
      this.pickupSessionDone = false;
      this.collectEquipCooldown = 0;
      this.beginCollectStep();
   }

   private void disconnect(String reason) {
      if (this.mc.player != null && this.mc.player.connection != null) {
         this.mc.player.connection.getConnection().disconnect(Component.literal(reason));
      }
   }

   private void emergencyExit(String reason) {
      this.disconnect(reason);
      this.stopTask(reason);
      if (this.isActive()) {
         this.toggle();
      }
   }

   private void stopTask(String reason) {
      this.info(reason);
      this.searchCancelled = true;
      this.searchGeneration++;
      this.searchThread = null;
      this.storagePhase = ElytraCollector.StoragePhase.NONE;
      this.storageTick = 0;
      this.landingRecover = false;
      this.recoveryYaw = 0.0F;
      this.recoverStageTick = 0;
      this.recoverCount = 0;
      this.recoveryAttempts = 0;
      this.releaseForward();
      this.resetStorageClick();
      if (this.state != ElytraCollector.State.IDLE) {
         this.state = ElytraCollector.State.IDLE;
      }

      PathManagers.get().stop();
      this.takeoffSpotTarget = null;
      this.takeoffFailedSpots.clear();
      this.takeoffSpotRetries = 0;
      this.takeoffPathSeen = false;
      this.takeoffPrepPathTicks = 0;
      this.takeoffEquipCooldown = 0;
      this.takeoffEquipAttempts = 0;
      this.takeoffAirTicks = 0;
      this.takeoffPrepActive = false;
      this.collectEquipCooldown = 0;
      this.flightElytraSwapCooldown = 0;
      this.flightElytraWarned = false;
      this.restorePreEnableChestIfNeeded();
      this.btnOff();
   }

   private void completeTask(String reason) {
      this.stopTask(reason);
   }

   private void finishShip() {
      this.maybeStartSession();
      if (this.storagePhase == ElytraCollector.StoragePhase.NONE) {
         this.relaunchAfterShip();
      }
   }

   private void maybeStartSession() {
      this.dumpNeeded = this.freeSlots() <= this.freeSlotDump.get();
      this.resupplyNeeded = this.anyDeficit();
      if (this.dumpNeeded || this.resupplyNeeded) {
         this.info("存储会话: 存鞘翅=" + this.dumpNeeded + ", 补货=" + this.resupplyNeeded);
         if (this.resupplyNeeded) {
            StringBuilder sb = new StringBuilder("缺少物资: ");

            for (ElytraCollector.SupplyRule r : this.parseSupplies()) {
               int have = this.countItem(r.item);
               if (have < r.min) {
                  sb.append(r.item.getName(r.item.getDefaultInstance()).getString()).append("(").append(have).append("/").append(r.min).append(") ");
               }
            }

            this.info(sb.toString().trim());
         }

         if (this.dumpNeeded && !this.resupplyNeeded) {
            int bpBox = this.findBackpackElytraBox();
            if (bpBox != -1) {
               this.info("存储: 背包有可用潜影盒，直接放盒存鞘翅 (无需末影箱).");
               this.boxInventorySlot = bpBox;
               this.boxFromInventory = true;
               this.pickInvSlot = bpBox;
               this.boxPurposeSupply = false;
               this.ecPos = null;
               this.boxPos = null;
               this.storagePhase = ElytraCollector.StoragePhase.PLACE_BOX;
               this.storageTick = 0;
               this.supplyScanStart = 0;
               this.supplyPauseDump = false;
               this.resupplyRescan = false;
               this.releaseForward();
               PathManagers.get().stop();
               return;
            }
         }

         this.storagePhase = ElytraCollector.StoragePhase.PLACE_EC;
         this.storageTick = 0;
         this.ecPos = null;
         this.boxPos = null;
         this.boxInventorySlot = -1;
         this.boxFromInventory = false;
         this.supplyScanStart = 0;
         this.supplyPauseDump = false;
         this.resupplyRescan = false;
         this.releaseForward();
         PathManagers.get().stop();
      }
   }

   private void relaunchAfterShip() {
      this.ships.clear();
      this.targetIndex = 0;
      this.searchExtends = 0;
      this.takeoffFacing = this.current != null ? this.current.facing : null;
      this.firstFireworkDone = false;
      this.landingRecover = false;
      this.state = ElytraCollector.State.RISING;
      this.stateTick = 0;
      this.launchSearch();
   }

   private void leaveShipNow() {
      this.addBlacklist(this.current.headPos);
      this.info("该船跳过并加入黑名单，重新搜索最近未去过的船.");
      this.ships.clear();
      this.targetIndex = 0;
      this.searchExtends = 0;
      this.takeoffFacing = this.current.facing;
      this.firstFireworkDone = false;
      this.landingRecover = false;
      this.releaseForward();
      this.launchSearch();
      if (this.mc.player.onGround() && this.waypoints != null && this.horizontalDistance(this.waypoints.landing) > 2.5) {
         this.info("已降落：先回降落点修正起飞方向后再离开.");
         this.state = ElytraCollector.State.COLLECTING;
         this.collectStep = ElytraCollector.CollectStep.LEAVE_SHIP;
         this.stateTick = 0;
         this.beginCollectStep();
      } else {
         this.state = ElytraCollector.State.RISING;
         this.stateTick = 0;
      }
   }

   private void onStorageTick() {
      try {
         this.storageTick++;
         if (this.storageTick > 1200) {
            this.stopTask("存储会话超时 (阶段=" + this.storagePhase + ")，停止任务.");
            return;
         }

         this.releaseForward();
         this.execMoves();
         switch (this.storagePhase) {
            case PLACE_EC:
               this.onPlaceEc();
               break;
            case OPEN_EC:
               this.onOpenEc();
               break;
            case PICK_BOX:
               this.onPickBox();
               break;
            case CLOSE_SCREEN:
               this.onCloseScreen();
               break;
            case PLACE_BOX:
               this.onPlaceBox();
               break;
            case OPEN_BOX:
               this.onOpenBox();
               break;
            case FILL_BOX:
               this.onFillBox();
               break;
            case TAKE_SUPPLIES:
               if (this.freeSlots() <= this.freeSlotDump.get() && this.countElytraMain() > 0) {
                  this.supplyPauseDump = true;
                  this.resupplyRescan = true;
                  this.dumpNeeded = true;
                  this.info("补给暂停: 背包剩余 " + this.freeSlots() + " 槽，先回收补给盒、存鞘翅腾背包.");
                  this.storagePhase = ElytraCollector.StoragePhase.MINE_BOX;
                  this.storageTick = 0;
               } else {
                  this.onTakeSupplies();
               }
               break;
            case MINE_BOX:
               this.onMineBox();
               break;
            case MINE_EC:
               this.onMineEc();
         }
      } catch (Throwable t) {
         this.error("存储会话异常: " + t);
         t.printStackTrace();
         this.stopTask("存储会话异常，停止任务.");
      }
   }

   private void onPlaceEc() {
      if (this.storageTick == 1) {
         if (this.ecOpenFailCount == 0) {
            BlockPos existing = this.findNearbyEnderChest(5);
            if (existing != null) {
               this.ecPos = existing;
               this.info("存储: 发现周围已有末影箱 " + existing + "，直接打开.");
               this.storagePhase = ElytraCollector.StoragePhase.OPEN_EC;
               this.storageTick = 0;
               this.openRetry = 0;
               return;
            }
         }

         int ecSlot = this.findItemSlot(Items.ENDER_CHEST);
         if (ecSlot == -1) {
            if (this.dumpNeeded) {
               this.stopTask("背包里没有末影箱，无法存鞘翅，停止任务. 请先准备末影箱.");
            } else {
               this.info("背包里没有末影箱，跳过补货，继续任务.");
               this.storagePhase = ElytraCollector.StoragePhase.NONE;
               this.storageTick = 0;
               this.dumpNeeded = false;
               this.resupplyNeeded = false;
            }

            return;
         }

         this.ecBaseline = this.countItem(Items.ENDER_CHEST);
         this.ensureItemSelected(ecSlot);
         this.placeCandidates = this.findPlaceSpots(null);
         if (this.placeCandidates.isEmpty() && this.waypoints != null && this.waypoints.p2 != null) {
            this.info("附近无空位，改用检测潜影贝的位置 " + this.waypoints.p2 + " 附近放置.");
            this.placeCandidates = this.findPlaceSpotsAt(this.waypoints.p2, null);
         }

         if (this.placeCandidates.isEmpty()) {
            this.stopTask("找不到放置末影箱的位置，停止任务.");
            return;
         }

         this.placeIndex = 0;
         this.lastPlaceClick = -100;
         this.placeClickAttempts = 0;
      }

      if (this.storageTick >= 4 && this.storageTick - this.lastPlaceClick >= 8) {
         if (this.placeIndex >= this.placeCandidates.size()) {
            this.stopTask("末影箱放置失败 (已尝试所有候选位置)，停止任务.");
            return;
         }

         BlockPos spot = this.placeCandidates.get(this.placeIndex);
         if (this.mc.player.distanceToSqr(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5) > 16.0) {
            if (!PathManagers.get().isPathing()) {
               PathManagers.get().moveTo(spot, false);
            }

            return;
         }

         this.lastPlaceClick = this.storageTick;
         this.placeClickAttempts++;
         this.ecPos = spot;
         this.faceBlockForPlace(spot.below(), Direction.UP);
         this.interactAt(spot.below());
         if (this.placeClickAttempts >= 2) {
            this.placeIndex++;
            this.placeClickAttempts = 0;
         }
      }

      if (this.ecPos != null && this.isEnderChestBlock(this.mc.level.getBlockState(this.ecPos))) {
         PathManagers.get().stop();
         this.storagePhase = ElytraCollector.StoragePhase.OPEN_EC;
         this.storageTick = 0;
         this.openRetry = 0;
      } else {
         if (this.storageTick > 80) {
            this.stopTask("末影箱放置失败 (超时)，停止任务.");
         }
      }
   }

   private BlockPos findNearbyEnderChest(int radius) {
      MutableBlockPos m = new MutableBlockPos();
      BlockPos p = this.mc.player.blockPosition();

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            for (int dy = -2; dy <= 2; dy++) {
               m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
               if (this.isEnderChestBlock(this.mc.level.getBlockState(m))) {
                  return m.immutable();
               }
            }
         }
      }

      return null;
   }

   private void onOpenEc() {
      if (this.storageTick == 1) {
         if (this.ecPos == null || !this.isEnderChestBlock(this.mc.level.getBlockState(this.ecPos))) {
            this.info("末影箱不在原位，重新放置.");
            this.storagePhase = ElytraCollector.StoragePhase.PLACE_EC;
            this.storageTick = 0;
            return;
         }

         this.standingMovedOff = false;
      }

      if (!this.standingMovedOff && this.isStandingOnBlock(this.ecPos)) {
         BlockPos off = this.findStandOffSpot(this.ecPos);
         if (off != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(off, false);
            this.info("存储: 玩家站在末影箱上，先走下来再打开.");
         }

         if (this.isStandingOnBlock(this.ecPos)) {
            return;
         }

         this.standingMovedOff = true;
      }

      if (this.openRetry < 5 && this.storageTick == 1 + this.openRetry * 20) {
         Vec3 eye = this.mc.player.getEyePosition();
         Direction face = faceById(FacingLogic.bestFaceIndex(eye.x, eye.y, eye.z, this.ecPos.getX() + 0.5, this.ecPos.getY() + 0.5, this.ecPos.getZ() + 0.5));
         this.faceBlockForPlace(this.ecPos, face);
         this.interactAt(this.ecPos, face);
         this.openRetry++;
      }

      if (this.isContainerOpen()) {
         if (this.storageTick < 3) {
            return;
         }

         this.ecOpenFailCount = 0;
         this.storagePhase = ElytraCollector.StoragePhase.PICK_BOX;
         this.storageTick = 0;
      } else if (this.storageTick > 93) {
         if (this.isStandingOnBlock(this.ecPos)) {
            this.standingMovedOff = false;
            this.storageTick = 0;
            this.info("打开末影箱失败且玩家站在末影箱上，先走下来再重试.");
            return;
         }

         this.warning("打开末影箱失败 (已尝试 5 次)，放置新的末影箱再试.");
         this.ecOpenFailCount++;
         this.storagePhase = ElytraCollector.StoragePhase.PLACE_EC;
         this.storageTick = 0;
         this.ecPos = null;
         this.openRetry = 0;
      }
   }

   private void onPickBox() {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      int rows = this.currentRows();
      if (sh != null && rows > 0) {
         if (this.storageTick >= 3) {
            if (this.pickStep == 1) {
               if (this.moveIdle()) {
                  int emptyScreen = this.firstEmptyPlayerScreenSlot(sh, rows);
                  if (emptyScreen != -1) {
                     this.pickInvSlot = emptyScreen - rows * 9 + 9;
                     this.moveQueue.add(new ElytraCollector.MoveOp(-1, emptyScreen));
                     this.pickStep = 2;
                  } else {
                     this.moveQueue.add(new ElytraCollector.MoveOp(-1, this.pickEcSlot));
                     this.pickStep = 3;
                  }
               }
            } else if (this.pickStep == 2) {
               if (this.moveIdle()) {
                  this.boxInventorySlot = this.pickInvSlot;
                  this.boxFromInventory = false;
                  this.pickStep = 0;
                  this.afterClose = !this.dumpNeeded && !this.resupplyNeeded ? ElytraCollector.StoragePhase.MINE_EC : ElytraCollector.StoragePhase.PLACE_BOX;
                  this.storagePhase = ElytraCollector.StoragePhase.CLOSE_SCREEN;
                  this.storageTick = 0;
               }
            } else if (this.pickStep == 3) {
               if (this.moveIdle()) {
                  this.pickStep = 0;
                  if (this.boxPurposeSupply) {
                     this.stopTask("背包无空位放潜影盒，无法补货，停止任务.");
                  } else {
                     this.stopTask("背包无空位放潜影盒，无法存鞘翅，停止任务.");
                  }
               }
            } else if (this.moveIdle()) {
               if (this.boxInventorySlot != -1) {
                  int screenSlot = this.invSlotToScreen(rows, this.boxInventorySlot);
                  if (this.firstEmptyContainerSlot(sh, rows) == -1) {
                     this.stopTask("末影箱已满，无法归还潜影盒，停止任务.");
                  } else {
                     this.click(ContainerInput.QUICK_MOVE, screenSlot);
                     this.boxInventorySlot = -1;
                  }
               } else {
                  int nonEmpty = 0;
                  StringBuilder items = new StringBuilder();

                  for (int i = 0; i <= this.containerLast(rows); i++) {
                     ItemStack st = sh.getSlot(i).getItem();
                     if (!st.isEmpty()) {
                        nonEmpty++;
                        if (items.length() < 80) {
                           items.append(st.getItem().getName(st.getItem().getDefaultInstance()).getString()).append("(").append(st.getCount()).append(") ");
                        }
                     }
                  }

                  this.info("存储: 末影箱行数=" + rows + " 非空槽=" + nonEmpty + " [" + items + "]");
                  if (this.dumpNeeded) {
                     this.dumpNeeded = this.countElytraMain() > 0;
                  }

                  if (!this.dumpNeeded && !this.resupplyNeeded) {
                     if (this.autoTakeBox.get() && this.findBackpackElytraBox() == -1) {
                        int spare = this.findEcBoxWithSpace(sh, rows);
                        if (spare != -1) {
                           this.info("存储: 预取一个潜影盒进背包备用.");
                           this.pickEcSlot = spare;
                           this.boxPurposeSupply = false;
                           this.pickStep = 1;
                           this.moveQueue.add(new ElytraCollector.MoveOp(spare, -1));
                           return;
                        }
                     }

                     this.storagePhase = ElytraCollector.StoragePhase.MINE_EC;
                     this.storageTick = 0;
                  } else if (this.dumpNeeded) {
                     int bpBox = this.findBackpackElytraBox();
                     if (bpBox != -1) {
                        this.boxInventorySlot = bpBox;
                        this.boxFromInventory = true;
                        this.pickInvSlot = bpBox;
                        this.boxPurposeSupply = false;
                        this.afterClose = ElytraCollector.StoragePhase.PLACE_BOX;
                        this.storagePhase = ElytraCollector.StoragePhase.CLOSE_SCREEN;
                        this.storageTick = 0;
                     } else {
                        int ecBox = this.findEcBoxWithSpace(sh, rows);
                        if (ecBox != -1) {
                           this.pickEcSlot = ecBox;
                           this.boxPurposeSupply = false;
                           this.pickStep = 1;
                           this.moveQueue.add(new ElytraCollector.MoveOp(ecBox, -1));
                        } else {
                           this.info("末影箱与背包均无可用潜影盒 (补给盒已保护)，自动下线.");
                           this.emergencyExit("FO 鞘翅采集: 末影箱与背包均无空潜影盒，自动下线保护");
                        }
                     }
                  } else if (!this.resupplyNeeded) {
                     this.storagePhase = ElytraCollector.StoragePhase.MINE_EC;
                     this.storageTick = 0;
                  } else {
                     if (this.resupplyRescan) {
                        this.resupplyRescan = false;
                        this.supplyScanStart = 0;
                        this.info("存储: 存鞘翅腾出空间，从末影箱开头重新扫描补给.");
                     }

                     if (this.supplyScanStart > this.containerLast(rows)) {
                        if (this.anyDeficit()) {
                           this.stopTask("物资不足 (末影箱内已遍历完所有潜影盒)，停止任务.");
                        } else {
                           this.info("存储: 补货遍历完成.");
                           this.resupplyNeeded = false;
                           this.storagePhase = ElytraCollector.StoragePhase.MINE_EC;
                           this.storageTick = 0;
                        }
                     } else {
                        List<ElytraCollector.SupplyRule> rules = this.parseSupplies();

                        for (int i = this.supplyScanStart; i <= this.containerLast(rows); i++) {
                           ItemStack st = sh.getSlot(i).getItem();
                           if (!st.isEmpty()) {
                              if (!this.isShulkerBox(st)) {
                                 if (!this.takeFailedItems.contains(st.getItem()) && this.needsItem(st.getItem())) {
                                    this.supplyScanStart = i + 1;
                                    this.click(ContainerInput.QUICK_MOVE, i);
                                    this.info("存储: 从末影箱直接拿取散放物资 " + st.getItem().getName(st.getItem().getDefaultInstance()).getString() + ".");
                                 } else {
                                    this.supplyScanStart = i + 1;
                                 }

                                 return;
                              }

                              boolean hasSupply = false;

                              for (ElytraCollector.SupplyRule r : rules) {
                                 if (!this.takeFailedItems.contains(r.item) && this.needsItem(r.item) && this.shulkerItems(st).contains(r.item)) {
                                    hasSupply = true;
                                    break;
                                 }
                              }

                              if (hasSupply) {
                                 this.supplyScanStart = i + 1;
                                 this.pickEcSlot = i;
                                 this.boxPurposeSupply = true;
                                 this.pickStep = 1;
                                 this.moveQueue.add(new ElytraCollector.MoveOp(i, -1));
                                 return;
                              }

                              this.supplyScanStart = i + 1;
                              return;
                           }

                           this.supplyScanStart = i + 1;
                        }

                        this.supplyScanStart = this.containerLast(rows) + 1;
                     }
                  }
               }
            }
         }
      } else {
         this.stopTask("末影箱界面异常，停止任务.");
      }
   }

   private void onCloseScreen() {
      if (this.isContainerOpen()) {
         if (this.storageTick == 1) {
            this.mc.player.closeContainer();
         }

         if (this.storageTick > 40) {
            this.stopTask("关闭容器界面超时，停止任务.");
         }
      } else if (this.storageTick >= 4) {
         this.storagePhase = this.afterClose;
         this.afterClose = ElytraCollector.StoragePhase.NONE;
         this.storageTick = 0;
      }
   }

   private void onPlaceBox() {
      if (this.storageTick == 1) {
         if (this.boxInventorySlot == -1) {
            this.stopTask("潜影盒槽位丢失，停止任务.");
            return;
         }

         this.boxInventorySlot = this.ensureItemSelected(this.boxInventorySlot);
         this.placeCandidates = this.findBoxPlaceSpots(this.ecPos);
         this.boxPlaceFloorFallback = false;
         if (this.placeCandidates.isEmpty()) {
            this.info("附近没有挂放位置 (空气+上方实心)，改用地板放置.");
            this.placeCandidates = this.findBoxFloorSpots(this.ecPos);
            this.boxPlaceFloorFallback = true;
         }

         if (this.placeCandidates.isEmpty()) {
            this.stopTask("找不到放置潜影盒的位置 (需要空气格且上方有方块)，停止任务.");
            return;
         }

         this.placeIndex = 0;
         this.lastPlaceClick = -100;
         this.placeClickAttempts = 0;
      }

      if (this.storageTick >= 4 && this.storageTick - this.lastPlaceClick >= 8) {
         if (this.placeIndex >= this.placeCandidates.size()) {
            if (this.boxPlaceFloorFallback) {
               this.stopTask("潜影盒放置失败 (已尝试所有候选位置)，停止任务.");
               return;
            }

            this.info("挂放位置全部放置失败，改用地板放置.");
            this.placeCandidates = this.findBoxFloorSpots(this.ecPos);
            this.boxPlaceFloorFallback = true;
            this.placeIndex = 0;
            this.placeClickAttempts = 0;
            if (this.placeCandidates.isEmpty()) {
               this.stopTask("潜影盒放置失败 (找不到地板放置位置)，停止任务.");
               return;
            }
         }

         BlockPos spot = this.placeCandidates.get(this.placeIndex);
         if (this.mc.player.distanceToSqr(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5) > 16.0) {
            if (!PathManagers.get().isPathing()) {
               PathManagers.get().moveTo(spot, false);
            }

            return;
         }

         this.lastPlaceClick = this.storageTick;
         this.placeClickAttempts++;
         this.boxPos = spot;
         this.boxBaseline = this.countBoxes();
         if (this.boxPlaceFloorFallback) {
            this.faceBlockForPlace(spot.below(), Direction.UP);
            this.interactAt(spot.below(), Direction.UP);
         } else {
            this.faceBlockForPlace(spot.above(), Direction.DOWN);
            this.interactAt(spot.above(), Direction.DOWN);
         }

         if (this.placeClickAttempts >= 2) {
            this.placeIndex++;
            this.placeClickAttempts = 0;
         }
      }

      if (this.boxPos != null && this.isShulkerBlock(this.mc.level.getBlockState(this.boxPos))) {
         PathManagers.get().stop();
         this.storagePhase = ElytraCollector.StoragePhase.OPEN_BOX;
         this.storageTick = 0;
      } else {
         if (this.storageTick > 160) {
            this.stopTask("潜影盒放置失败 (超时)，停止任务.");
         }
      }
   }

   private void onOpenBox() {
      if (this.storageTick == 1) {
         if (this.boxPos == null || !this.isShulkerBlock(this.mc.level.getBlockState(this.boxPos))) {
            this.warning("潜影盒不在原位，挖掉重来.");
            this.storagePhase = ElytraCollector.StoragePhase.MINE_BOX;
            this.storageTick = 0;
            return;
         }

         this.standingMovedOff = false;
      }

      if (!this.standingMovedOff && this.isStandingOnBlock(this.boxPos)) {
         BlockPos off = this.findStandOffSpot(this.boxPos);
         if (off != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(off, false);
            this.info("存储: 玩家站在潜影盒上，先走下来再打开.");
         }

         if (this.isStandingOnBlock(this.boxPos)) {
            return;
         }

         this.standingMovedOff = true;
      }

      if (this.openRetry < 5 && this.storageTick == 1 + this.openRetry * 20) {
         this.lookAtBoxCenter();
         this.openRetry++;
      }

      if (this.openRetry > 0 && this.boxOpenClickTick == -1 && this.isLookingAtBox()) {
         this.boxOpenClickTick = this.storageTick;
         Utils.rightClick();
      } else if (this.boxOpenClickTick != -1 && !this.isContainerOpen() && this.storageTick - this.boxOpenClickTick > 8) {
         this.boxOpenClickTick = -1;
      }

      if (this.isContainerOpen()) {
         if (this.storageTick < 3) {
            return;
         }

         this.recoveryAttempts = 0;
         this.storagePhase = this.boxPurposeSupply ? ElytraCollector.StoragePhase.TAKE_SUPPLIES : ElytraCollector.StoragePhase.FILL_BOX;
         this.storageTick = 0;
         this.openRetry = 0;
         this.boxOpenClickTick = -1;
      } else if (this.storageTick > 93) {
         if (this.isStandingOnBlock(this.boxPos)) {
            this.standingMovedOff = false;
            this.storageTick = 0;
            this.openRetry = 0;
            this.boxOpenClickTick = -1;
            this.info("打开潜影盒失败且玩家站在潜影盒上，先走下来再重试.");
            return;
         }

         this.warning("打开潜影盒失败 (已尝试 5 次)，挖掉重来.");
         this.storagePhase = ElytraCollector.StoragePhase.MINE_BOX;
         this.storageTick = 0;
         this.openRetry = 0;
         this.boxOpenClickTick = -1;
      }
   }

   private void onFillBox() {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      int rows = this.currentRows();
      if (sh != null && rows > 0) {
         if (this.storageTick >= 3) {
            if (this.moveIdle()) {
               if (this.fillIndex == -1) {
                  this.fillIndex = this.playerFirst(rows);
                  this.info("存储: 开始往潜影盒存鞘翅.");
               }

               if (this.fillStuckSlot >= 0) {
                  if (sh.getSlot(this.fillStuckSlot).getItem().getItem() == Items.ELYTRA) {
                     this.fillStuckTicks++;
                     if (this.fillStuckTicks > 20) {
                        this.fillIndex = -1;
                        this.fillStuckSlot = -1;
                        this.fillStuckTicks = 0;
                        this.info("存储: 潜影盒已满.");
                        this.afterClose = ElytraCollector.StoragePhase.MINE_BOX;
                        this.storagePhase = ElytraCollector.StoragePhase.CLOSE_SCREEN;
                        this.storageTick = 0;
                     }

                     return;
                  }

                  this.fillStuckSlot = -1;
                  this.fillStuckTicks = 0;
               }

               int src = -1;

               for (int s = this.fillIndex; s <= this.playerLast(rows); s++) {
                  ItemStack fillStack = sh.getSlot(s).getItem();
                  if (fillStack.getItem() == Items.ELYTRA && !this.isPreEnableChestStack(fillStack)) {
                     src = s;
                     break;
                  }
               }

               if (src == -1) {
                  this.fillIndex = -1;
                  this.info("存储: 鞘翅已全部存入潜影盒.");
                  this.afterClose = ElytraCollector.StoragePhase.MINE_BOX;
                  this.storagePhase = ElytraCollector.StoragePhase.CLOSE_SCREEN;
                  this.storageTick = 0;
               } else {
                  this.fillIndex = src + 1;
                  this.fillStuckSlot = src;
                  this.fillStuckTicks = 0;
                  this.click(ContainerInput.QUICK_MOVE, src);
               }
            }
         }
      } else if (this.storageTick >= 15) {
         this.recoveryAttempts++;
         if (this.recoveryAttempts > 3) {
            this.stopTask("潜影盒界面连续异常 (已重试 3 次)，停止任务.");
         } else {
            this.warning("潜影盒界面尚未同步，等待后重新打开 (" + this.recoveryAttempts + "/3)...");
            this.storagePhase = ElytraCollector.StoragePhase.OPEN_BOX;
            this.storageTick = 0;
            this.openRetry = 0;
            this.boxOpenClickTick = -1;
         }
      }
   }

   private void onTakeSupplies() {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      int rows = this.currentRows();
      if (sh != null && rows > 0) {
         if (this.storageTick >= 3) {
            if (this.moveIdle()) {
               ElytraCollector.SupplyRule target = null;
               List<ElytraCollector.SupplyRule> rules = this.parseSupplies();

               label99:
               for (ElytraCollector.SupplyRule rule : rules) {
                  if (!this.takeFailedItems.contains(rule.item) && rule.batch - this.countItem(rule.item) > 0) {
                     int c = 0;

                     while (true) {
                        if (c <= this.containerLast(rows)) {
                           ItemStack st = sh.getSlot(c).getItem();
                           if (st.isEmpty() || st.getItem() != rule.item) {
                              c++;
                              continue;
                           }

                           target = rule;
                        }

                        if (target != null) {
                           break label99;
                        }
                        break;
                     }
                  }
               }

               if (target != null) {
                  for (int c = 0; c <= this.containerLast(rows); c++) {
                     ItemStack st = sh.getSlot(c).getItem();
                     if (!st.isEmpty() && st.getItem() == target.item) {
                        if (this.takeStuckSlot == c) {
                           this.takeStuckTicks++;
                           if (this.takeStuckTicks > 30) {
                              this.takeStuckSlot = -1;
                              this.takeStuckTicks = 0;
                              int boxFree = this.firstEmptyContainerSlot(sh, rows);
                              if (boxFree != -1) {
                                 int elytra = this.findUnwornElytraSlot(sh, rows);
                                 if (elytra != -1) {
                                    this.moveQueue.add(new ElytraCollector.MoveOp(elytra, boxFree));
                                    this.info("存储: 背包空间不足，先把鞘翅放入盒子腾出空位.");
                                 } else {
                                    int junk = this.findJunkSlotInPlayer(sh, rows, rules);
                                    if (junk != -1) {
                                       this.moveQueue.add(new ElytraCollector.MoveOp(junk, boxFree));
                                       this.info("存储: 背包已满，先把杂物放入盒子腾出空位.");
                                    } else {
                                       this.takeFailedItems.add(target.item);
                                       this.info("存储: 背包无空位且无杂物可腾，补货 " + target.item.getName(target.item.getDefaultInstance()).getString() + " 跳过.");
                                    }
                                 }
                              } else {
                                 this.takeFailedItems.add(target.item);
                                 this.info("存储: 盒子已满无法腾位，补货 " + target.item.getName(target.item.getDefaultInstance()).getString() + " 跳过.");
                              }
                           }

                           return;
                        }

                        this.takeStuckSlot = c;
                        this.takeStuckTicks = 0;
                        this.click(ContainerInput.QUICK_MOVE, c);
                        return;
                     }
                  }

                  this.takeStuckSlot = -1;
                  this.takeStuckTicks = 0;
               }

               this.takeEmptyTicks++;
               if (this.takeEmptyTicks >= 10) {
                  this.takeEmptyTicks = 0;
                  this.takeStuckSlot = -1;
                  this.takeStuckTicks = 0;
                  this.info("存储: 本盒物资已拿取完毕 (所有能拿且需要的).");
                  this.afterClose = ElytraCollector.StoragePhase.MINE_BOX;
                  this.storagePhase = ElytraCollector.StoragePhase.CLOSE_SCREEN;
                  this.storageTick = 0;
               }
            }
         }
      } else if (this.storageTick >= 15) {
         this.recoveryAttempts++;
         if (this.recoveryAttempts > 3) {
            this.stopTask("潜影盒界面连续异常 (已重试 3 次)，停止任务.");
         } else {
            this.warning("潜影盒界面尚未同步，等待后重新打开 (" + this.recoveryAttempts + "/3)...");
            this.storagePhase = ElytraCollector.StoragePhase.OPEN_BOX;
            this.storageTick = 0;
            this.openRetry = 0;
            this.boxOpenClickTick = -1;
         }
      }
   }

   private void onMineBox() {
      BlockState s = this.mc.level.getBlockState(this.boxPos);
      if (this.isShulkerBlock(s)) {
         if (this.storageTick == 1) {
            this.pickupWaitStart = -1;
            PathManagers.get().stop();
            if (this.findSilkTouchSlot() == -1) {
               this.stopTask("需要精准采集工具才能回收潜影盒，停止任务.");
               return;
            }

            PathManagers.get().mine(s.getBlock());
            this.info("用 baritone (精准采集) 挖掘潜影盒.");
         } else if (this.storageTick > 600) {
            this.stopTask("baritone 挖掘潜影盒超时，停止任务.");
         }
      } else {
         if (this.pickupWaitStart == -1) {
            this.pickupWaitStart = this.storageTick;
            PathManagers.get().stop();
         }

         if (this.countBoxes() >= this.boxBaseline) {
            if (this.pickInvSlot >= 0 && this.pickInvSlot < 36 && this.isShulkerBox(this.mc.player.getInventory().getNonEquipmentItems().get(this.pickInvSlot))
               )
             {
               this.boxInventorySlot = this.pickInvSlot;
            } else {
               this.boxInventorySlot = this.findBackpackShulkerBox();
            }

            if (this.ecPos == null) {
               this.afterStorageSession();
            } else {
               this.storagePhase = !this.dumpNeeded && !this.resupplyNeeded ? ElytraCollector.StoragePhase.MINE_EC : ElytraCollector.StoragePhase.OPEN_EC;
               this.storageTick = 0;
               this.pickupWaitStart = -1;
            }
         } else if (this.storageTick > this.pickupWaitStart + 200) {
            this.warning("潜影盒掉落未拾取，继续任务.");
            this.boxInventorySlot = -1;
            this.boxFromInventory = false;
            if (this.ecPos == null) {
               this.afterStorageSession();
            } else {
               this.storagePhase = !this.dumpNeeded && !this.resupplyNeeded ? ElytraCollector.StoragePhase.MINE_EC : ElytraCollector.StoragePhase.OPEN_EC;
               this.storageTick = 0;
               this.pickupWaitStart = -1;
            }
         } else {
            ItemEntity it = this.findItemEntityNear(this.boxPos, 8.0);
            if (it != null && !PathManagers.get().isPathing()) {
               PathManagers.get().moveTo(it.blockPosition(), false);
            }
         }
      }
   }

   private void onMineEc() {
      BlockState s = this.mc.level.getBlockState(this.ecPos);
      if (this.isEnderChestBlock(s)) {
         if (this.storageTick == 1) {
            this.pickupWaitStart = -1;
            PathManagers.get().stop();
            if (this.findSilkTouchSlot() == -1) {
               this.stopTask("需要精准采集工具才能回收末影箱，停止任务.");
               return;
            }

            PathManagers.get().mine(Blocks.ENDER_CHEST);
            this.info("用 baritone (精准采集) 挖掘末影箱.");
         } else if (this.storageTick > 600) {
            this.stopTask("baritone 挖掘末影箱超时，停止任务.");
         }
      } else {
         if (this.pickupWaitStart == -1) {
            this.pickupWaitStart = this.storageTick;
            PathManagers.get().stop();
         }

         if (this.countItem(Items.ENDER_CHEST) >= this.ecBaseline) {
            this.afterStorageSession();
         } else if (this.storageTick > this.pickupWaitStart + 400) {
            this.warning("末影箱掉落未拾取 (挖末影箱需要精准采集)，继续任务.");
            this.afterStorageSession();
         } else {
            ItemEntity it = this.findItemEntityNear(this.ecPos, 8.0);
            if (it != null && !PathManagers.get().isPathing()) {
               PathManagers.get().moveTo(it.blockPosition(), false);
            }
         }
      }
   }

   private void afterStorageSession() {
      this.storagePhase = ElytraCollector.StoragePhase.NONE;
      this.storageTick = 0;
      this.pickupWaitStart = -1;
      if (this.state == ElytraCollector.State.COLLECTING && this.collectStep == ElytraCollector.CollectStep.EQUIP) {
         this.info("船旁存储会话结束，先走回降落点再起飞.");
         this.advance(ElytraCollector.CollectStep.EXIT_P1);
      } else {
         this.relaunchAfterShip();
      }
   }

   private void click(ContainerInput type, int slotId) {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      if (sh != null) {
         this.mc.gameMode.handleContainerInput(sh.containerId, slotId, 0, type, this.mc.player);
      }
   }

   private void interactAt(BlockPos pos) {
      this.interactAt(pos, Direction.UP);
   }

   private void interactAt(BlockPos pos, Direction face) {
      BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
      this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit);
   }

   private static Direction faceById(int id) {
      return switch (id) {
         case 0 -> Direction.DOWN;
         case 1 -> Direction.UP;
         case 2 -> Direction.NORTH;
         case 3 -> Direction.SOUTH;
         case 4 -> Direction.WEST;
         default -> Direction.EAST;
      };
   }

   private void faceBlockForPlace(BlockPos target, Direction face) {
      double cx = target.getX() + 0.5 + face.getStepX() * 0.5;
      double cy = target.getY() + 0.5 + face.getStepY() * 0.5;
      double cz = target.getZ() + 0.5 + face.getStepZ() * 0.5;
      double dx = cx - this.mc.player.getX();
      double dy = cy - (this.mc.player.getY() + this.mc.player.getEyeHeight());
      double dz = cz - this.mc.player.getZ();
      float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
      this.mc.player.setYRot(yaw);
      this.mc.player.setXRot(pitch);
      this.mc.player.connection.send(new Rot(yaw, pitch, this.mc.player.onGround(), this.mc.player.horizontalCollision));
   }

   private void lookAtBoxCenter() {
      double cx = this.boxPos.getX() + 0.5;
      double cy = this.boxPos.getY() + 0.5;
      double cz = this.boxPos.getZ() + 0.5;
      double dx = cx - this.mc.player.getX();
      double dy = cy - (this.mc.player.getY() + this.mc.player.getEyeHeight());
      double dz = cz - this.mc.player.getZ();
      float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
      this.mc.player.setYRot(yaw);
      this.mc.player.setXRot(pitch);
      this.mc.player.connection.send(new Rot(yaw, pitch, this.mc.player.onGround(), this.mc.player.horizontalCollision));
   }

   private boolean isLookingAtBox() {
      return this.mc.hitResult instanceof BlockHitResult bhr && bhr.getBlockPos().equals(this.boxPos);
   }

   private boolean isStandingOnBlock(BlockPos pos) {
      if (pos == null) {
         return false;
      }

      BlockPos feet = this.mc.player.blockPosition();
      return feet.getX() == pos.getX() && feet.getY() == pos.getY() + 1 && feet.getZ() == pos.getZ();
   }

   private BlockPos findStandOffSpot(BlockPos pos) {
      if (pos == null) {
         return null;
      }

      MutableBlockPos m = new MutableBlockPos();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            if (dx != 0 || dz != 0) {
               m.set(pos.getX() + dx, pos.getY() + 1, pos.getZ() + dz);
               if (this.mc.level.getBlockState(m).canBeReplaced() && !this.mc.level.getBlockState(m.below()).canBeReplaced()) {
                  return m.immutable();
               }
            }
         }
      }

      return null;
   }

   private boolean isContainerOpen() {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      return sh != null && !(sh instanceof InventoryMenu);
   }

   private int currentRows() {
      AbstractContainerMenu sh = this.mc.player.containerMenu;
      if (sh instanceof ChestMenu g) {
         return g.getRowCount();
      } else {
         return sh instanceof ShulkerBoxMenu ? 3 : -1;
      }
   }

   private int containerLast(int rows) {
      return rows * 9 - 1;
   }

   private int playerFirst(int rows) {
      return rows * 9;
   }

   private int playerLast(int rows) {
      return rows * 9 + 35;
   }

   private int mainLast(int rows) {
      return rows * 9 + 26;
   }

   private int hotbarScreen(int rows, int invSlot) {
      return rows * 9 + 27 + invSlot;
   }

   private int ensureItemSelected(int invSlot) {
      if (invSlot <= 8) {
         InvUtils.swap(invSlot, false);
         return invSlot;
      } else {
         InvUtils.move().from(invSlot).toHotbar(0);
         InvUtils.swap(0, false);
         return 0;
      }
   }

   private void execMoves() {
      if (this.moveState == 0) {
         if (!this.moveQueue.isEmpty()) {
            ElytraCollector.MoveOp op = this.moveQueue.poll();
            this.moveSrc = op.source;
            this.moveDst = op.target;
            if (this.moveSrc == -1) {
               this.click(ContainerInput.PICKUP, this.moveDst);
               this.moveState = 2;
            } else {
               this.click(ContainerInput.PICKUP, this.moveSrc);
               this.moveState = this.moveDst == -1 ? 3 : 1;
            }
         }
      } else {
         AbstractContainerMenu sh = this.mc.player.containerMenu;
         if (sh != null) {
            ItemStack cursor = sh.getCarried();
            if (this.moveState == 3) {
               if (!cursor.isEmpty()) {
                  this.moveState = 0;
               }
            } else if (this.moveState == 1) {
               if (!cursor.isEmpty()) {
                  this.click(ContainerInput.PICKUP, this.moveDst);
                  this.moveState = 2;
               }
            } else if (this.moveState == 2 && cursor.isEmpty()) {
               this.moveState = 0;
            }
         }
      }
   }

   private boolean moveIdle() {
      return this.moveState == 0 && this.moveQueue.isEmpty();
   }

   private int invSlotToScreen(int rows, int invSlot) {
      return invSlot <= 8 ? this.hotbarScreen(rows, invSlot) : rows * 9 + (invSlot - 9);
   }

   private int firstEmptyContainerSlot(AbstractContainerMenu sh, int rows) {
      for (int i = 0; i <= this.containerLast(rows); i++) {
         if (sh.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private int firstEmptyPlayerScreenSlot(AbstractContainerMenu sh, int rows) {
      for (int i = this.playerFirst(rows); i <= this.playerLast(rows); i++) {
         if (sh.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private int findMergeSlotInPlayer(AbstractContainerMenu sh, int rows, Item item) {
      for (int i = this.playerFirst(rows); i <= this.playerLast(rows); i++) {
         ItemStack st = sh.getSlot(i).getItem();
         if (st.getItem() == item && st.getCount() < st.getMaxStackSize()) {
            return i;
         }
      }

      return -1;
   }

   private int findEcBoxWithSpace(AbstractContainerMenu sh, int rows) {
      for (int i = 0; i <= this.containerLast(rows); i++) {
         ItemStack st = sh.getSlot(i).getItem();
         if (this.isShulkerBox(st) && this.shulkerUsedSlots(st) < 27) {
            return i;
         }
      }

      return -1;
   }

   private int findBackpackBoxWithSpace() {
      for (int i = 0; i < 36; i++) {
         ItemStack st = this.mc.player.getInventory().getNonEquipmentItems().get(i);
         if (this.isShulkerBox(st) && this.shulkerUsedSlots(st) < 27) {
            return i;
         }
      }

      return -1;
   }

   private int findBackpackElytraBox() {
      int emptyBox = -1;

      for (int i = 0; i < 36; i++) {
         ItemStack st = this.mc.player.getInventory().getNonEquipmentItems().get(i);
         if (this.isShulkerBox(st)) {
            Set<Item> items = this.shulkerItems(st);
            if (items.contains(Items.ELYTRA)) {
               if (this.shulkerUsedSlots(st) < 27) {
                  return i;
               }
            } else if (items.isEmpty() && emptyBox == -1) {
               emptyBox = i;
            }
         }
      }

      return emptyBox;
   }

   private int findUnwornElytraSlot(AbstractContainerMenu sh, int rows) {
      for (int i = this.playerFirst(rows); i <= this.playerLast(rows); i++) {
         ItemStack stack = sh.getSlot(i).getItem();
         if (stack.getItem() == Items.ELYTRA && !this.isPreEnableChestStack(stack)) {
            return i;
         }
      }

      return -1;
   }

   private int findJunkSlotInPlayer(AbstractContainerMenu sh, int rows, List<ElytraCollector.SupplyRule> rules) {
      Set<Item> keep = new HashSet<>();

      for (ElytraCollector.SupplyRule r : rules) {
         keep.add(r.item);
      }

      keep.add(Items.ELYTRA);
      keep.add(Items.ENDER_CHEST);
      int silkSlot = this.findSilkTouchSlot();

      for (int i = this.playerFirst(rows); i <= this.playerLast(rows); i++) {
         ItemStack st = sh.getSlot(i).getItem();
         if (!st.isEmpty()
            && !this.isShulkerBox(st)
            && !keep.contains(st.getItem())
            && !this.isPreEnableChestStack(st)
            && (silkSlot == -1 || i != this.invSlotToScreen(rows, silkSlot))) {
            return i;
         }
      }

      return -1;
   }

   private boolean isShulkerBox(ItemStack stack) {
      return stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock;
   }

   private boolean isShulkerBlock(BlockState state) {
      return state.getBlock() instanceof ShulkerBoxBlock;
   }

   private boolean isEnderChestBlock(BlockState state) {
      return state.getBlock() == Blocks.ENDER_CHEST;
   }

   private int shulkerUsedSlots(ItemStack box) {
      ItemContainerContents container = box.get(DataComponents.CONTAINER);
      return container == null ? 0 : (int)container.nonEmptyItemCopyStream().count();
   }

   private Set<Item> shulkerItems(ItemStack box) {
      Set<Item> out = new HashSet<>();
      ItemContainerContents container = box.get(DataComponents.CONTAINER);
      if (container == null) {
         return out;
      }

      for (ItemStack st : (Iterable<ItemStack>)container.nonEmptyItemCopyStream()::iterator) {
         out.add(st.getItem());
      }

      return out;
   }

   private List<BlockPos> findPlaceSpots(BlockPos exclude) {
      return this.findPlaceSpotsAt(this.mc.player.blockPosition(), exclude);
   }

   private List<BlockPos> findPlaceSpotsAt(BlockPos center, BlockPos exclude) {
      List<BlockPos> out = new ArrayList<>();
      MutableBlockPos m = new MutableBlockPos();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            for (int dy = 0; dy <= 2; dy++) {
               m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
               if (exclude == null
                  || Math.abs(m.getX() - exclude.getX()) > 1
                  || Math.abs(m.getZ() - exclude.getZ()) > 1
                  || Math.abs(m.getY() - exclude.getY()) > 1) {
                  BlockState s = this.mc.level.getBlockState(m);
                  if (s.canBeReplaced() && this.mc.level.getBlockState(m.below()).isRedstoneConductor(this.mc.level, m.below())) {
                     out.add(m.immutable());
                  }
               }
            }
         }
      }

      out.sort(Comparator.comparingDouble(p -> this.mc.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
      return out;
   }

   private List<BlockPos> findBoxPlaceSpots(BlockPos exclude) {
      List<BlockPos> out = new ArrayList<>();
      MutableBlockPos m = new MutableBlockPos();
      BlockPos center = this.mc.player.blockPosition();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            for (int dy = 0; dy <= 2; dy++) {
               m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
               if ((
                     exclude == null
                        || Math.abs(m.getX() - exclude.getX()) > 1
                        || Math.abs(m.getZ() - exclude.getZ()) > 1
                        || Math.abs(m.getY() - exclude.getY()) > 1
                  )
                  && this.mc.level.getBlockState(m).canBeReplaced()
                  && this.mc.level.getBlockState(m.above()).isRedstoneConductor(this.mc.level, m.above())) {
                  out.add(m.immutable());
               }
            }
         }
      }

      out.sort(Comparator.comparingDouble(p -> this.mc.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
      return out;
   }

   private List<BlockPos> findBoxFloorSpots(BlockPos exclude) {
      List<BlockPos> out = new ArrayList<>();
      MutableBlockPos m = new MutableBlockPos();
      BlockPos center = this.mc.player.blockPosition();

      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            for (int dy = 0; dy <= 2; dy++) {
               m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
               if ((
                     exclude == null
                        || Math.abs(m.getX() - exclude.getX()) > 1
                        || Math.abs(m.getZ() - exclude.getZ()) > 1
                        || Math.abs(m.getY() - exclude.getY()) > 1
                  )
                  && this.mc.level.getBlockState(m).canBeReplaced()
                  && this.mc.level.getBlockState(m.below()).isRedstoneConductor(this.mc.level, m.below())
                  && this.mc.level.getBlockState(m.above()).canBeReplaced()) {
                  out.add(m.immutable());
               }
            }
         }
      }

      out.sort(Comparator.comparingDouble(p -> this.mc.player.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)));
      return out;
   }

   private ItemEntity findItemEntityNear(BlockPos pos, double radius) {
      AABB box = new AABB(pos).inflate(radius);
      ItemEntity best = null;
      double bestD = Double.MAX_VALUE;

      for (Entity entity : this.mc.level.getEntities((Entity)null, box, e -> true)) {
         if (entity instanceof ItemEntity item) {
            double d = item.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (d < bestD) {
               bestD = d;
               best = item;
            }
         }
      }

      return best;
   }

   private List<ElytraCollector.SupplyRule> parseSupplies() {
      List<ElytraCollector.SupplyRule> out = new ArrayList<>();

      for (String entry : this.supplies.get()) {
         String[] p = entry.split(";");
         if (p.length < 3) {
            this.warning("物资配置格式错误: " + entry);
         } else {
            Identifier id = Identifier.tryParse(p[0].trim());
            if (id != null && BuiltInRegistries.ITEM.getValue(id) != Items.AIR) {
               try {
                  out.add(new ElytraCollector.SupplyRule(BuiltInRegistries.ITEM.getValue(id), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())));
               } catch (NumberFormatException e) {
                  this.warning("物资数量格式错误: " + entry);
               }
            } else {
               this.warning("未知物品: " + p[0]);
            }
         }
      }

      return out;
   }

   private boolean anyDeficit() {
      for (ElytraCollector.SupplyRule r : this.parseSupplies()) {
         if (this.countItem(r.item) < r.min) {
            return true;
         }
      }

      return false;
   }

   private boolean needsItem(Item item) {
      for (ElytraCollector.SupplyRule r : this.parseSupplies()) {
         if (r.item == item && this.countItem(item) < r.batch) {
            return true;
         }
      }

      return false;
   }

   private int countItem(Item item) {
      int n = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack st = this.mc.player.getInventory().getNonEquipmentItems().get(i);
         if (st.getItem() == item) {
            n += st.getCount();
         }
      }

      return n;
   }

   private int countElytraMain() {
      return this.countItem(Items.ELYTRA);
   }

   private int countBoxes() {
      int n = 0;

      for (int i = 0; i < 36; i++) {
         if (this.isShulkerBox(this.mc.player.getInventory().getNonEquipmentItems().get(i))) {
            n++;
         }
      }

      return n;
   }

   private int findItemSlot(Item item) {
      for (int i = 0; i < 36; i++) {
         if (this.mc.player.getInventory().getNonEquipmentItems().get(i).getItem() == item) {
            return i;
         }
      }

      return -1;
   }

   private int findSilkTouchSlot() {
      Registry<Enchantment> reg = this.mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
      Holder<Enchantment> entry = reg.wrapAsHolder(reg.getValue(Enchantments.SILK_TOUCH));

      for (int i = 0; i < 36; i++) {
         ItemStack st = this.mc.player.getInventory().getNonEquipmentItems().get(i);
         if (EnchantmentHelper.getItemEnchantmentLevel(entry, st) > 0) {
            return i;
         }
      }

      return -1;
   }

   private int findBackpackShulkerBox() {
      for (int i = 0; i < 36; i++) {
         if (this.isShulkerBox(this.mc.player.getInventory().getNonEquipmentItems().get(i))) {
            return i;
         }
      }

      return -1;
   }

   private int freeSlots() {
      int n = 0;

      for (int i = 0; i < 36; i++) {
         if (this.mc.player.getInventory().getNonEquipmentItems().get(i).isEmpty()) {
            n++;
         }
      }

      return n;
   }

   private boolean reached(BlockPos pos, double tolerance) {
      if (this.stateTick < 6) {
         return false;
      }

      if (PathManagers.get().isPathing()) {
         return false;
      }

      double dx = this.mc.player.getX() - (pos.getX() + 0.5);
      double dz = this.mc.player.getZ() - (pos.getZ() + 0.5);
      return dx * dx + dz * dz <= tolerance * tolerance;
   }

   private float endIslandHeightValue(int x, int z) {
      int i = x / 2;
      int j = z / 2;
      int k = x % 2;
      int l = z % 2;
      float f = 100.0F - (float)Math.sqrt((double)x * x + (double)z * z) * 8.0F;
      f = clampIsland(f);

      for (int rx = -12; rx <= 12; rx++) {
         for (int rz = -12; rz <= 12; rz++) {
            long k1 = i + rx;
            long l1 = j + rz;
            if (this.islandNoise != null && k1 * k1 + l1 * l1 > 4096L && this.islandNoise.sample2D(k1, l1) < -0.9F) {
               float f1 = (Math.abs((float)k1) * 3439.0F + Math.abs((float)l1) * 147.0F) % 13.0F + 9.0F;
               float f2 = k - rx * 2;
               float f3 = l - rz * 2;
               float f4 = 100.0F - (float)Math.sqrt(f2 * f2 + f3 * f3) * f1;
               f4 = clampIsland(f4);
               f = Math.max(f, f4);
            }
         }
      }

      return f;
   }

   private static float clampIsland(float value) {
      return value < -100.0F ? -100.0F : Math.min(value, 80.0F);
   }

   private double endIslandDensity(int blockX, int blockZ) {
      return (this.endIslandHeightValue(blockX / 8, blockZ / 8) - 8.0) / 128.0;
   }

   private boolean isEndCityBiome(int chunkX, int chunkZ) {
      int blockX = chunkX * 16 + 8;
      int blockZ = chunkZ * 16 + 8;
      long sx = blockX >> 4;
      long sz = blockZ >> 4;
      return sx * sx + sz * sz <= 4096L ? false : this.endIslandDensity(blockX, blockZ) >= -0.0625;
   }

   private boolean cityTerrainHigh() {
      int chunkX = this.current.chunk.getX();
      int chunkZ = this.current.chunk.getZ();
      ChunkRand r = new ChunkRand();
      r.setSeed(this.worldSeed);
      long a = r.nextLong();
      long b = r.nextLong();
      r.setSeed(chunkX * a ^ chunkZ * b ^ this.worldSeed);
      BlockRotation rotation = BlockRotation.getRandom(r);
      int xOff = 5;
      int zOff = 5;
      if (rotation == BlockRotation.CLOCKWISE_90) {
         xOff = -5;
      } else if (rotation == BlockRotation.CLOCKWISE_180) {
         xOff = -5;
         zOff = -5;
      } else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
         zOff = -5;
      }

      int posX = (chunkX << 4) + 7;
      int posZ = (chunkZ << 4) + 7;
      int[][] cols = new int[][]{{posX, posZ}, {posX, posZ + zOff}, {posX + xOff, posZ}, {posX + xOff, posZ + zOff}};

      for (int[] c : cols) {
         if (!this.mc.level.hasChunk(c[0] >> 4, c[1] >> 4)) {
            return true;
         }
      }

      int h1 = this.mc.level.getHeight(Types.WORLD_SURFACE, cols[0][0], cols[0][1]);
      int h2 = this.mc.level.getHeight(Types.WORLD_SURFACE, cols[1][0], cols[1][1]);
      int h3 = this.mc.level.getHeight(Types.WORLD_SURFACE, cols[2][0], cols[2][1]);
      int h4 = this.mc.level.getHeight(Types.WORLD_SURFACE, cols[3][0], cols[3][1]);
      int min = Math.min(Math.min(h1, h2), Math.min(h3, h4));
      if (this.debugSetting.get()) {
         this.debugLog("city=(" + chunkX + "," + chunkZ + ") rotation=" + rotation + " min=" + min);
         this.debugColumn(posX, posZ, h1);
         this.debugColumn(posX, posZ + zOff, h2);
         this.debugColumn(posX + xOff, posZ, h3);
         this.debugColumn(posX + xOff, posZ + zOff, h4);
      }

      return min >= 60;
   }

   private void debugColumn(int x, int z, int realHeight) {
      float rawF = this.endIslandHeightValue(x / 8, z / 8);
      double e = (rawF - 8.0) / 128.0;
      int vanilla = this.vanillaWorldSurfaceWg(x, z);
      this.debugLog(
         "col(" + x + "," + z + ") real=" + realHeight + " vanilla=" + vanilla + " E=" + String.format("%.4f", e) + " rawF=" + String.format("%.1f", rawF)
      );
   }

   private int vanillaWorldSurfaceWg(int x, int z) {
      if (this.base3dNoise == null) {
         return 0;
      }

      int x0 = Math.floorDiv(x, 4) * 4;
      int z0 = Math.floorDiv(z, 4) * 4;
      double xf = (x - x0) / 4.0;
      double zf = (z - z0) / 4.0;
      double e00 = (this.endIslandHeightValue(x0 / 8, z0 / 8) - 8.0) / 128.0;
      double e10 = (this.endIslandHeightValue((x0 + 4) / 8, z0 / 8) - 8.0) / 128.0;
      double e01 = (this.endIslandHeightValue(x0 / 8, (z0 + 4) / 8) - 8.0) / 128.0;
      double e11 = (this.endIslandHeightValue((x0 + 4) / 8, (z0 + 4) / 8) - 8.0) / 128.0;
      double n00 = this.base3dNoise.compute(new SinglePointContext(x0, 256, z0));
      double n10 = this.base3dNoise.compute(new SinglePointContext(x0 + 4, 256, z0));
      double n01 = this.base3dNoise.compute(new SinglePointContext(x0, 256, z0 + 4));
      double n11 = this.base3dNoise.compute(new SinglePointContext(x0 + 4, 256, z0 + 4));

      for (int cell = 63; cell >= 0; cell--) {
         int yb = cell * 4;
         double b00 = this.base3dNoise.compute(new SinglePointContext(x0, yb, z0));
         double b10 = this.base3dNoise.compute(new SinglePointContext(x0 + 4, yb, z0));
         double b01 = this.base3dNoise.compute(new SinglePointContext(x0, yb, z0 + 4));
         double b11 = this.base3dNoise.compute(new SinglePointContext(x0 + 4, yb, z0 + 4));
         double c000 = endSlide(e00 + b00, yb);
         double c010 = endSlide(e00 + n00, yb + 4);
         double c100 = endSlide(e10 + b10, yb);
         double c110 = endSlide(e10 + n10, yb + 4);
         double c001 = endSlide(e01 + b01, yb);
         double c011 = endSlide(e01 + n01, yb + 4);
         double c101 = endSlide(e11 + b11, yb);
         double c111 = endSlide(e11 + n11, yb + 4);

         for (int y = yb + 3; y >= yb; y--) {
            double yf = (y - yb) / 4.0;
            double x0z0 = c000 + yf * (c010 - c000);
            double x1z0 = c100 + yf * (c110 - c100);
            double x0z1 = c001 + yf * (c011 - c001);
            double x1z1 = c101 + yf * (c111 - c101);
            double z0v = x0z0 + xf * (x1z0 - x0z0);
            double z1v = x0z1 + xf * (x1z1 - x0z1);
            double v = z0v + zf * (z1v - z0v);
            double d = 0.64 * v;
            double c = d < -1.0 ? -1.0 : (d > 1.0 ? 1.0 : d);
            if (c / 2.0 - c * c * c / 24.0 > 0.0) {
               return y + 1;
            }
         }

         n00 = b00;
         n10 = b10;
         n01 = b01;
         n11 = b11;
      }

      return 0;
   }

   private static double endSlide(double f, int y) {
      double top = y <= 56 ? 1.0 : (y >= 312 ? 0.0 : (312.0 - y) / 256.0);
      double middle = -23.4375 + top * (f + 23.4375);
      double bottom = y <= 4 ? 0.0 : (y >= 32 ? 1.0 : (y - 4.0) / 28.0);
      return -0.234375 + bottom * (middle + 0.234375);
   }

   private boolean vanillaCityTerrainOk(int chunkX, int chunkZ) {
      ChunkRand r = new ChunkRand();
      r.setSeed(this.worldSeed);
      long a = r.nextLong();
      long b = r.nextLong();
      r.setSeed(chunkX * a ^ chunkZ * b ^ this.worldSeed);
      BlockRotation rotation = BlockRotation.getRandom(r);
      int xOff = 5;
      int zOff = 5;
      if (rotation == BlockRotation.CLOCKWISE_90) {
         xOff = -5;
      } else if (rotation == BlockRotation.CLOCKWISE_180) {
         xOff = -5;
         zOff = -5;
      } else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
         zOff = -5;
      }

      int posX = (chunkX << 4) + 7;
      int posZ = (chunkZ << 4) + 7;
      int min = this.vanillaWorldSurfaceWg(posX, posZ);
      min = Math.min(min, this.vanillaWorldSurfaceWg(posX, posZ + zOff));
      min = Math.min(min, this.vanillaWorldSurfaceWg(posX + xOff, posZ));
      min = Math.min(min, this.vanillaWorldSurfaceWg(posX + xOff, posZ + zOff));
      if (this.debugSetting.get()) {
         this.debugLog("city=(" + chunkX + "," + chunkZ + ") rotation=" + rotation + " predMin=" + min);
      }

      return min >= 60;
   }

   private Path debugFilePath() {
      return this.mc.gameDirectory.toPath().resolve("elytra-collector-debug.log");
   }

   private void debugLog(String msg) {
      if (this.debugSetting.get()) {
         try {
            String line = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " " + msg + System.lineSeparator();
            synchronized (this.debugLock) {
               Files.writeString(this.debugFilePath(), line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
         } catch (Exception e) {
            this.error("调试日志写入失败: " + e.getMessage());
         }
      }
   }

   private String blacklistKey(BlockPos head) {
      return head.getX() + "," + head.getZ();
   }

   private boolean isBlacklisted(BlockPos head) {
      synchronized ((List)this.blacklist.get()) {
         for (String entry : this.blacklist.get()) {
            String[] parts = entry.split(",");
            if (parts.length >= 2) {
               try {
                  int x = Integer.parseInt(parts[0].trim());
                  int z = Integer.parseInt(parts[1].trim());
                  int dx = x - head.getX();
                  int dz = z - head.getZ();
                  if (dx * dx + dz * dz <= 4) {
                     return true;
                  }
               } catch (NumberFormatException var11) {
               }
            }
         }

         return false;
      }
   }

   private void addBlacklist(BlockPos head) {
      synchronized ((List)this.blacklist.get()) {
         String key = this.blacklistKey(head);
         if (!this.blacklist.get().contains(key)) {
            this.blacklist.get().add(key);
         }
      }
   }

   private void hitItemFrame() {
      ItemFrame frame = this.getNearestItemFrame(this.killAuraReach.get());
      if (frame == null) {
         if (this.waypoints != null) {
            this.faceDirection(this.waypoints.facing);
         }

         frame = this.getNearestItemFrame(this.killAuraReach.get() + 2.0);
      }

      if (frame != null) {
         this.mc.gameMode.attack(this.mc.player, frame);
         this.info("攻击展示框.");
      } else {
         this.info("未找到展示框.");
      }
   }

   private void pickUpElytra() {
      ItemEntity item = this.findDroppedElytra();
      if (item != null) {
         PathManagers.get().moveTo(item.blockPosition(), false);
      }
   }

   private void equipElytra() {
      if (this.collectEquipCooldown > 0) {
         return;
      }

      ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
      int slot = this.findUsableElytraSlot();
      if (slot == -1) {
         return;
      }

      ItemStack candidate = this.mc.player.getInventory().getNonEquipmentItems().get(slot);
      if (!isUsableElytra(chest) || remainingElytraDurability(candidate) > remainingElytraDurability(chest)) {
         this.equipElytraFromSlot(slot);
         this.collectEquipCooldown = 8;
      }
   }

   private void equipElytraFromSlot(int slot) {
      this.equipElytraFromSlot(slot, "已穿上鞘翅.");
   }

   private void equipElytraFromSlot(int slot, String message) {
      if (!this.chestBackupCaptured) {
         this.captureChestBackup();
      }

      ItemStack currentChest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
      if (!this.chestChangedByModule
         && !currentChest.isEmpty()
         && (this.preEnableChest == null || !ItemStack.isSameItemSameComponents(currentChest, this.preEnableChest))) {
         // 首次换上鞘翅前更新备份，避免原胸甲在等待期间磨损/变化导致无法匹配还原.
         this.preEnableChest = currentChest.copy();
      }

      InvUtils.move().from(slot).toArmor(2);
      this.chestChangedByModule = true;
      this.info(message);
   }

   private void maintainFlightElytra() {
      if (this.mc.player == null) {
         return;
      }

      if (this.flightElytraSwapCooldown > 0) {
         this.flightElytraSwapCooldown--;
         return;
      }

      ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
      if (isUsableElytra(chest)) {
         this.flightElytraWarned = false;
         return;
      }

      int slot = this.findUsableElytraSlot();
      if (slot == -1) {
         if (!this.flightElytraWarned) {
            this.warning("鞘翅剩余耐久低于 " + MIN_USABLE_ELYTRA_DURABILITY + " 或已损坏，背包没有可用替换鞘翅.");
            this.flightElytraWarned = true;
         }

         return;
      }

      this.equipElytraFromSlot(slot, "空中更换鞘翅 (剩余耐久不足 " + MIN_USABLE_ELYTRA_DURABILITY + ").");
      this.flightElytraSwapCooldown = 8;
      this.flightElytraWarned = false;
   }

   private void captureChestBackup() {
      if (this.mc.player != null) {
         this.preEnableChest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST).copy();
         this.chestBackupCaptured = true;
      }
   }

   private boolean isPreEnableChestStack(ItemStack stack) {
      return this.preEnableChest != null
         && !this.preEnableChest.isEmpty()
         && stack != null
         && !stack.isEmpty()
         && ItemStack.isSameItemSameComponents(stack, this.preEnableChest);
   }

   private boolean isProtectedPreEnableChest(ItemStack stack) {
      return this.restoreChestArmor.get() && this.chestChangedByModule && this.isPreEnableChestStack(stack);
   }

   private void restorePreEnableChestIfNeeded() {
      if (!this.chestChangedByModule || !this.restoreChestArmor.get()) {
         return;
      }

      if (this.mc.player == null) {
         return;
      }

      if (!this.mc.player.onGround() || this.mc.player.isFallFlying()) {
         return;
      }

      if (!(this.mc.player.containerMenu instanceof InventoryMenu)) {
         return;
      }

      ItemStack saved = this.preEnableChest == null ? ItemStack.EMPTY : this.preEnableChest;
      ItemStack current = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
      if (!saved.isEmpty() && ItemStack.isSameItemSameComponents(current, saved)) {
         this.chestChangedByModule = false;
         return;
      }

      if (saved.isEmpty()) {
         if (current.getItem() == Items.ELYTRA) {
            int empty = this.findEmptyInventorySlot();
            if (empty != -1) {
               InvUtils.move().fromArmor(2).to(empty);
               this.info("已取下模块穿上的鞘翅，恢复原胸甲槽.");
            } else {
               this.warning("背包没有空位，无法取下模块穿上的鞘翅.");
            }
         }

         this.chestChangedByModule = false;
         return;
      }

      int slot = -1;

      for (int i = 0; i < this.mc.player.getInventory().getNonEquipmentItems().size(); i++) {
         ItemStack stack = this.mc.player.getInventory().getNonEquipmentItems().get(i);
         if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, saved)) {
            slot = i;
            break;
         }
      }

      if (slot == -1) {
         this.warning("背包中找不到开启模块前的胸甲，无法恢复.");
         this.chestChangedByModule = false;
         return;
      }

      InvUtils.move().from(slot).toArmor(2);
      this.info("已恢复开启模块前的胸甲.");
      this.chestChangedByModule = false;
   }

   private int findEmptyInventorySlot() {
      for (int i = 0; i < this.mc.player.getInventory().getNonEquipmentItems().size(); i++) {
         if (this.mc.player.getInventory().getNonEquipmentItems().get(i).isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private static int remainingElytraDurability(ItemStack stack) {
      if (stack == null || stack.isEmpty() || stack.getItem() != Items.ELYTRA) {
         return 0;
      }

      return Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
   }

   private static boolean isUsableElytra(ItemStack stack) {
      return stack != null
         && stack.getItem() == Items.ELYTRA
         && remainingElytraDurability(stack) >= MIN_USABLE_ELYTRA_DURABILITY;
   }

   private boolean isWearingUsableElytra() {
      return isUsableElytra(this.mc.player.getItemBySlot(EquipmentSlot.CHEST));
   }

   private boolean isWearingBestUsableElytra() {
      ItemStack chest = this.mc.player.getItemBySlot(EquipmentSlot.CHEST);
      if (!isUsableElytra(chest)) {
         return false;
      }

      int slot = this.findUsableElytraSlot();
      if (slot == -1) {
         return true;
      }

      ItemStack other = this.mc.player.getInventory().getNonEquipmentItems().get(slot);
      return remainingElytraDurability(chest) >= remainingElytraDurability(other);
   }

   private void walkTowards(double x, double z) {
      double dx = x - this.mc.player.getX();
      double dz = z - this.mc.player.getZ();
      this.mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx, dz)));
      this.mc.options.keyUp.setDown(true);
   }

   private void useFirework() {
      FindItemResult fw = InvUtils.findInHotbar(Items.FIREWORK_ROCKET);
      if (!fw.found()) {
         FindItemResult inv = InvUtils.find(Items.FIREWORK_ROCKET);
         if (inv.found()) {
            InvUtils.move().from(inv.slot()).toHotbar(1);
            this.info("物品栏没有烟花，从背包调取放到第 2 个槽位.");
         }
      } else {
         if (fw.isOffhand()) {
            this.mc.gameMode.useItem(this.mc.player, InteractionHand.OFF_HAND);
         } else {
            InvUtils.swap(fw.slot(), true);
            this.mc.gameMode.useItem(this.mc.player, InteractionHand.MAIN_HAND);
            InvUtils.swapBack();
         }
      }
   }

   private void releaseForward() {
      this.mc.options.keyUp.setDown(false);
   }

   private void faceDirection(Direction d) {
      this.rotateFastTo(yawForDirection(d), this.mc.player.getXRot());
   }

   private static float yawForDirection(Direction d) {
      return switch (d) {
         case SOUTH -> 0.0F;
         case WEST -> 90.0F;
         case NORTH -> 180.0F;
         case EAST -> -90.0F;
         default -> 0.0F;
      };
   }

   private float yawTowards(BlockPos pos) {
      double dx = pos.getX() + 0.5 - this.mc.player.getX();
      double dz = pos.getZ() + 0.5 - this.mc.player.getZ();
      return (float)Math.toDegrees(Math.atan2(-dx, dz));
   }

   private double horizontalDistance(BlockPos pos) {
      double dx = pos.getX() + 0.5 - this.mc.player.getX();
      double dz = pos.getZ() + 0.5 - this.mc.player.getZ();
      return Math.sqrt(dx * dx + dz * dz);
   }

   private double distanceToUnloadedAhead() {
      float yaw = this.mc.player.getYRot();
      double rad = Math.toRadians(yaw);
      double dirX = -Math.sin(rad);
      double dirZ = Math.cos(rad);
      double px = this.mc.player.getX();
      double pz = this.mc.player.getZ();
      int max = Math.max(this.chunkLookahead.get() + 32, 192);

      for (int d = 0; d <= max; d++) {
         int bx = (int)Math.floor(px + dirX * d);
         int bz = (int)Math.floor(pz + dirZ * d);
         if (!this.mc.level.hasChunk(bx >> 4, bz >> 4)) {
            return d;
         }
      }

      return -1.0;
   }

   private void updateAntiChunkClimb() {
      if (!this.antiChunkClimb.get()) {
         this.antiClimbActive = false;
         this.antiClimbTicks = 0;
         this.antiClearStreak = 0;
      } else {
         double ahead = this.distanceToUnloadedAhead();
         if (this.antiClimbActive) {
            this.antiClimbTicks++;
            boolean clear = AntiChunkLogic.isClear(ahead, this.chunkLookahead.get(), this.resumeMargin.get());
            this.antiClearStreak = clear ? this.antiClearStreak + 1 : 0;
            this.climbing = true;
            if (AntiChunkLogic.canEndClimb(this.antiClimbTicks, this.antiClearStreak, this.minClimbTicks.get())) {
               this.antiClimbActive = false;
               this.antiClimbTicks = 0;
               this.antiClearStreak = 0;
               this.debugLog("前方区块已加载，结束防卡拉升，恢复 pitch40 飞行.");
            }
         } else if (AntiChunkLogic.shouldTrigger(ahead, this.chunkLookahead.get())) {
            this.antiClimbActive = true;
            this.antiClimbTicks = 0;
            this.antiClearStreak = 0;
            this.climbing = true;
            this.debugLog("前方 " + String.format("%.0f", ahead) + " 格有未加载区块 (阈值 " + this.chunkLookahead.get() + ")，触发拉升.");
         }
      }
   }

   private void rotateTo(float targetYaw, float targetPitch) {
      this.mc.player.setYRot(stepAngle(this.mc.player.getYRot(), targetYaw, this.yawSpeed.get().floatValue()));
      this.mc.player.setXRot(stepAngle(this.mc.player.getXRot(), targetPitch, this.pitchSpeed.get().floatValue()));
   }

   private void rotateFastTo(float targetYaw, float targetPitch) {
      float speed = this.yawSpeed.get().floatValue();
      this.mc.player.setYRot(stepAngle(this.mc.player.getYRot(), targetYaw, speed));
      this.mc.player.setXRot(stepAngle(this.mc.player.getXRot(), targetPitch, speed));
   }

   private static float stepAngle(float current, float target, float speed) {
      float d = target - current;

      while (d > 180.0F) {
         d -= 360.0F;
      }

      while (d < -180.0F) {
         d += 360.0F;
      }

      return Math.abs(d) <= speed ? target : current + Math.signum(d) * speed;
   }

   private static boolean isDragonHead(BlockState state) {
      String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
      return id.equals("dragon_head") || id.equals("dragon_wall_head");
   }

   private ElytraCollector.DragonHead findDragonHead(BlockPos center, int radius, int yRange) {
      MutableBlockPos pos = new MutableBlockPos();

      for (int dx = -radius; dx <= radius; dx++) {
         for (int dz = -radius; dz <= radius; dz++) {
            for (int dy = -yRange; dy <= yRange; dy++) {
               pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
               BlockState s = this.mc.level.getBlockState(pos);
               if (isDragonHead(s)) {
                  Direction facing = s.hasProperty(BlockStateProperties.FACING) ? s.getValue(BlockStateProperties.FACING) : Direction.NORTH;
                  return new ElytraCollector.DragonHead(pos.immutable(), facing);
               }
            }
         }
      }

      return null;
   }

   private ItemFrame getNearestItemFrame(double reach) {
      AABB box = this.mc.player.getBoundingBox().inflate(reach);
      ItemFrame best = null;
      double bestD = Double.MAX_VALUE;

      for (Entity entity : this.mc.level.getEntities(this.mc.player, box, e -> true)) {
         if (entity instanceof ItemFrame frame) {
            double d = frame.distanceToSqr(this.mc.player);
            if (d < bestD) {
               bestD = d;
               best = frame;
            }
         }
      }

      return best;
   }

   private ItemFrame findFrameAt(BlockPos pos) {
      for (Entity entity : this.mc.level.getEntities((Entity)null, new AABB(pos), e -> e instanceof ItemFrame)) {
         if (entity instanceof ItemFrame frame) {
            return frame;
         }
      }

      return null;
   }

   private boolean hasShulkerAtGuard() {
      if (this.waypoints == null) {
         return false;
      }

      AABB box = new AABB(this.waypoints.guard);

      for (Entity entity : this.mc.level.getEntities((Entity)null, box, e -> e.getType() == EntityType.SHULKER)) {
         if (entity.blockPosition().equals(this.waypoints.guard)) {
            return true;
         }
      }

      return false;
   }

   private ItemEntity findDroppedElytra() {
      AABB box = this.mc.player.getBoundingBox().inflate(32.0);
      ItemEntity best = null;
      double bestD = Double.MAX_VALUE;

      for (Entity entity : this.mc.level.getEntities(this.mc.player, box, e -> true)) {
         if (entity instanceof ItemEntity item && item.getItem().getItem() == Items.ELYTRA) {
            double d = item.distanceToSqr(this.mc.player);
            if (d < bestD) {
               bestD = d;
               best = item;
            }
         }
      }

      return best;
   }

   private boolean hasElytraInInventory() {
      return this.findUsableElytraSlot() != -1 || this.findAnyElytraSlot() != -1;
   }

   private boolean hasElytraEquipped() {
      return this.mc.player.getItemBySlot(EquipmentSlot.CHEST).getItem() == Items.ELYTRA;
   }

   private int findAnyElytraSlot() {
      for (int i = 0; i < this.mc.player.getInventory().getNonEquipmentItems().size(); i++) {
         if (this.mc.player.getInventory().getNonEquipmentItems().get(i).getItem() == Items.ELYTRA) {
            return i;
         }
      }

      return -1;
   }

   private int findUsableElytraSlot() {
      int best = -1;
      int bestRemaining = MIN_USABLE_ELYTRA_DURABILITY - 1;

      for (int i = 0; i < this.mc.player.getInventory().getNonEquipmentItems().size(); i++) {
         ItemStack s = this.mc.player.getInventory().getNonEquipmentItems().get(i);
         if (s.getItem() == Items.ELYTRA && !this.isProtectedPreEnableChest(s)) {
            int remaining = remainingElytraDurability(s);
            if (remaining >= MIN_USABLE_ELYTRA_DURABILITY && remaining > bestRemaining) {
               bestRemaining = remaining;
               best = i;
            }
         }
      }

      return best;
   }

   private long parseSeed(String s) {
      if (s != null && !s.equals("0") && !s.isEmpty()) {
         try {
            return Long.parseLong(s);
         } catch (NumberFormatException e) {
            return s.hashCode();
         }
      } else {
         return this.mc.getSingleplayerServer() != null ? this.mc.getSingleplayerServer().overworld().getSeed() : 0L;
      }
   }

   private static String directionLabel(Direction d) {
      return switch (d) {
         case SOUTH -> "南";
         case WEST -> "西";
         case NORTH -> "北";
         case EAST -> "东";
         default -> d.toString();
      };
   }

   private enum CollectStep {
      TO_P1,
      TO_P2,
      WAIT_SHULKER,
      TO_P3,
      HIT_FRAME,
      PICK_UP,
      EQUIP,
      EXIT_P1,
      EXIT_LANDING,
      LEAVE_SHIP;
   }

   private record DragonHead(BlockPos pos, Direction facing) {
   }

   private record MoveOp(int source, int target) {
   }

   private record ShipTarget(CPos chunk, BlockPos headPos, Direction facing) {
   }

   private record ShipWaypoints(BlockPos landing, BlockPos p1, BlockPos p2, BlockPos p3, BlockPos guard, Direction facing) {
      static ElytraCollector.ShipWaypoints from(BlockPos head, Direction facing) {
         return new ElytraCollector.ShipWaypoints(
            waypoint(head, facing, 7, 0, 4),
            waypoint(head, facing, 23, -1, -1),
            waypoint(head, facing, 9, -1, -4),
            waypoint(head, facing, 7, 0, -3),
            waypoint(head, facing, 8, 0, -4),
            facing
         );
      }

      static BlockPos waypoint(BlockPos head, Direction facing, int behind, int left, int dy) {
         return head.relative(facing.getOpposite(), behind).relative(facing.getCounterClockWise(), left).relative(Direction.UP, dy);
      }
   }

   private enum State {
      IDLE,
      SEARCHING,
      RISING,
      FLYING,
      LANDING,
      COLLECTING,
      DONE;
   }

   private enum StoragePhase {
      NONE,
      PLACE_EC,
      OPEN_EC,
      PICK_BOX,
      CLOSE_SCREEN,
      PLACE_BOX,
      OPEN_BOX,
      FILL_BOX,
      TAKE_SUPPLIES,
      MINE_BOX,
      MINE_EC;
   }

   private record SupplyRule(Item item, int min, int batch) {
   }
}

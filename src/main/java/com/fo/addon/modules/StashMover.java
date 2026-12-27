package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoSectionSetting;
import com.fo.addon.utils.PeerMessageLogic;
import com.fo.addon.utils.StashChestSpotLogic;
import com.fo.addon.utils.StashMoveLogic;
import com.fo.addon.utils.StashPearlLogic;
import com.fo.addon.utils.StashStats;
import com.fo.addon.utils.StashStatsSetting;
import com.fo.addon.utils.StringMapSetting;
import com.fo.addon.utils.TeleportFloodDetector;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.SendMovementPacketsEvent.Post;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent.Receive;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.EnumSetting.Builder;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public class StashMover extends Module {
   private final SettingGroup sgGeneral = this.settings.getDefaultGroup();
   private final SettingGroup sgMover = this.settings.createGroup("搬运（双号）");
   private final SettingGroup sgTrio = this.settings.createGroup("三号模式");
   private final SettingGroup sgEnder = this.settings.createGroup("末影箱");
   private final SettingGroup sgPearl = this.settings.createGroup("拉珍珠");
   private final Setting<StashMover.Mode> mode = this.sgGeneral
      .add(((Builder)((Builder)((Builder)new Builder().name("模式")).description("选本号角色：双号走搬运端或拉珍珠端，三号模式三个号各开一个。")).defaultValue(StashMover.Mode.MOVER)).build());
   private final Setting<Boolean> statsSetting = this.sgGeneral
      .add(new StashStatsSetting.Builder().name("本次搬运").description("只统计本次在线：趟数与潜影盒数。关模块不清零，断线清零。").build());
   private final Setting<StashMover.ChatCommand> chatCommand = this.sgGeneral
      .add(
         ((Builder)((Builder)((Builder)new Builder().name("私聊指令")).description("发私信用的服务器指令，按服务器支持选 /m 或 /tell。")).defaultValue(StashMover.ChatCommand.SLASH_M))
            .build()
      );
   private final Setting<Boolean> waitAck = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("等待确认")
            .description("发完「拉我N」等对方回「收到N」。\n对方是不回复的机器人时关掉。")
            .defaultValue(true)
            .build()
      );
   private final Setting<String> ackKeyword = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("确认关键字")
            .description("回复里的确认词（默认「收到」）。带数字校验 N，不带也放行。")
            .defaultValue("收到")
            .build()
      );
   private final Setting<Boolean> secAdvanced = section(this.sgGeneral, "高级");
   private final Setting<Double> openReach = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
            .name("开箱距离")
            .description("眼睛到箱子外框的最大距离。反作弊严格的服保持 2.0。")
            .defaultValue(2.0)
            .min(1.0)
            .sliderMax(4.0)
            .build()
      );
   private final Setting<Boolean> oneTickTransfer = this.sgGeneral
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("1 tick 瞬时存取")
            .description("测试项：开箱后所有点击压到 \n1 tick 完成。默认关，仅验证反作弊用。")
            .defaultValue(false)
            .build()
      );
   private final Setting<Boolean> debug = this.sgGeneral
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("调试输出").description("在聊天栏打印状态机步骤，只在排查问题时开。").defaultValue(false).build());
   private final Setting<Boolean> enderEnabled = this.sgEnder
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("启用末影箱中转")
            .description("先存进末影箱、到存储区再取出，单趟能多搬一批。默认开。")
            .defaultValue(true)
            .build()
      );
   private final Setting<Integer> enderSearchRadius = this.sgEnder
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("末影箱搜索半径")
            .description("自动扫描时在周围多少格找末影箱；填了分区坐标就不看这项。")
            .defaultValue(6)
            .min(2)
            .sliderMax(12)
            .visible(this.enderEnabled::get)
            .build()
      );
   private final Setting<Boolean> secEnderPos = section(this.sgEnder, "坐标", this.enderEnabled::get);
   private final Setting<BlockPos> enderLootChest = this.sgEnder
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("取货区末影箱位置")
            .description("双号：待取货箱区旁边那台。0,0,0 = 自动扫描。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.enderEnabled.get() && this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<BlockPos> enderStoreChest = this.sgEnder
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("存储区末影箱位置")
            .description("双号：存储区旁边那台。0,0,0 = 自动扫描。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.enderEnabled.get() && this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<BlockPos> trioEnderLootChest = this.sgEnder
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("待搬运箱区末影箱位置")
            .description("三号：待搬运箱区旁边那台。0,0,0 = 自动扫描。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.enderEnabled.get() && this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<BlockPos> trioEnderStoreChest = this.sgEnder
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("存储箱区末影箱位置")
            .description("三号：存储箱区旁边那台。0,0,0 = 自动扫描。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.enderEnabled.get() && this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<String> targetPlayer = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("搬运目标玩家")
            .description("拉珍珠搭档的 ID，发给对方「拉我N」并等「收到N」。")
            .defaultValue("")
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<StashMover.ChestMode> chestMode = this.sgMover
      .add(
         ((Builder)((Builder)((Builder)((Builder)new Builder().name("待搬运方式")).description("自动搜索=扫周围箱子；单箱子=只搬目标箱；\n区域框选=搬框内全部。"))
                  .defaultValue(StashMover.ChestMode.SINGLE))
               .visible(() -> this.mode.get() == StashMover.Mode.MOVER))
            .build()
      );
   private final Setting<Boolean> secMoverPos = section(this.sgMover, "坐标", () -> this.mode.get() == StashMover.Mode.MOVER);
   private final Setting<BlockPos> storeChest = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("存储箱位置")
            .description("卸货用的箱子，卸完自杀回重生点。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<BlockPos> pearlChest = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("珍珠箱位置")
            .description("取珍珠的箱子，投完把多余珍珠还回去。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<BlockPos> trapdoor = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("搬运活板门位置")
            .description("珍珠房活板门，正下方 1 格必须是水。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<BlockPos> targetChest = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("目标箱子位置")
            .description("「单箱子」模式要搬的那个箱子。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.SINGLE)
            .build()
      );
   private final Setting<BlockPos> pos1 = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("框选位置1")
            .description("「区域框选」模式长方体的一角。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.RANGE)
            .build()
      );
   private final Setting<BlockPos> pos2 = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("框选位置2")
            .description("「区域框选」模式长方体的另一角。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.RANGE)
            .build()
      );
   private final Setting<Boolean> secMoverParam = section(this.sgMover, "参数");
   private final Setting<Integer> clickDelay = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("箱子点击延迟")
            .description("槽位点击间隔（tick）。发包太快会被踢，默认 1。")
            .defaultValue(1)
            .min(0)
            .sliderMax(10)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<Integer> searchDistance = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("箱子搜索距离")
            .description("「自动搜索」的扫描半径（格），重生点必须在范围内。")
            .defaultValue(10)
            .min(1)
            .sliderMax(20)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER || this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<Integer> dualZoneRadius = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("存储区判定半径")
            .description("判断「在待搬运箱区还是存储区」，只用于自动搜索（格）。")
            .defaultValue(32)
            .min(8)
            .sliderMax(128)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.AUTO)
            .build()
      );
   private final Setting<Boolean> onlyShulker = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("只拿潜影盒")
            .description("只搬潜影盒，其他物品不碰。")
            .defaultValue(false)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER || this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<Boolean> ignoreSingleChest = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("忽略单个箱子")
            .description("「自动搜索」只搬双箱，跳过单箱。")
            .defaultValue(true)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.AUTO)
            .build()
      );
   private final Setting<Boolean> waitForFill = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("等待箱子填充")
            .description("「单箱子」拿空后原地等它补满，不换箱。")
            .defaultValue(true)
            .visible(
               () -> this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.SINGLE
                  || this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole() && this.sourceChestMode.get() == StashMover.ChestMode.SINGLE
            )
            .build()
      );
   private final Setting<Integer> waitTimeout = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("等待超时")
            .description("等补满的最长秒数，超时按搬空处理。")
            .defaultValue(30)
            .min(1)
            .sliderMax(60)
            .visible(
               () -> (
                     this.mode.get() == StashMover.Mode.MOVER && this.chestMode.get() == StashMover.ChestMode.SINGLE
                        || this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole() && this.sourceChestMode.get() == StashMover.ChestMode.SINGLE
                  )
                  && this.waitForFill.get()
            )
            .build()
      );
   private final Setting<Boolean> closeWhenFull = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("箱子满自动关闭")
            .description("存储箱满了自动关模块；关掉则原地等待。")
            .defaultValue(true)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER || this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<Boolean> secMoverRisk = section(this.sgMover, "危险", () -> this.mode.get() == StashMover.Mode.MOVER);
   private final Setting<StashMover.SuicideMode> suicideMode = this.sgMover
      .add(
         ((Builder)((Builder)((Builder)((Builder)new Builder().name("自杀方式")).description("指令=发自杀指令；岩浆=找附近岩浆跳进去。")).defaultValue(StashMover.SuicideMode.COMMAND))
               .visible(() -> this.mode.get() == StashMover.Mode.MOVER))
            .build()
      );
   private final Setting<String> suicideCommand = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("自杀指令")
            .description("自杀用的服务器指令，带不带 / 都行。")
            .defaultValue("/suicide --confirm")
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.suicideMode.get() == StashMover.SuicideMode.COMMAND)
            .build()
      );
   private final Setting<Integer> suicideDelay = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("自杀延时")
            .description("确认腔室有珍珠后再等多少 tick 才自杀\n（1200 tick = 60 秒）。设小了珍珠会消失。")
            .defaultValue(1200)
            .min(0)
            .sliderMax(2000)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<Integer> teleportWaitTimeout = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("等待被拉超时")
            .description("发出「拉我N」后多久没被拉走就重发\n（100 tick = 5 秒，最多 3 次）。")
            .defaultValue(100)
            .min(40)
            .sliderMax(400)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER)
            .build()
      );
   private final Setting<Integer> lavaRadius = this.sgMover
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("岩浆搜索半径")
            .description("找岩浆的最大半径（格）。")
            .defaultValue(100)
            .min(10)
            .sliderMin(10)
            .sliderMax(100)
            .visible(() -> this.mode.get() == StashMover.Mode.MOVER && this.suicideMode.get() == StashMover.SuicideMode.LAVA)
            .build()
      );
   private final Setting<Boolean> secPearlPoint = section(this.sgPearl, "珍珠点录入");
   private final Setting<Map<String, String>> pearlPoints = this.sgPearl
      .add(new StringMapSetting.Builder().name("珍珠点").description("玩家 ID 与活板门坐标。\n告示牌会自动记录，右键录入后再改名。").defaultValue(new LinkedHashMap<>()).build());
   private final Setting<Boolean> setupMode = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("添加珍珠点模式")
            .description("开启后右键活板门记一个珍珠点，记得回来改成玩家 ID。")
            .defaultValue(false)
            .build()
      );
   private final Setting<Boolean> searchSigns = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("智能识别告示牌")
            .description("没记录时扫附近告示牌，写着该玩家名字的牌子正下方就是珍珠点。")
            .defaultValue(true)
            .build()
      );
   private final Setting<Integer> signRadius = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("搜索告示牌半径")
            .description("扫描告示牌的水平半径（格）。")
            .defaultValue(64)
            .min(8)
            .sliderMin(8)
            .sliderMax(128)
            .visible(this.searchSigns::get)
            .build()
      );
   private final Setting<Boolean> secPearlGate = section(this.sgPearl, "请求准入");
   private final Setting<String> keyword = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder().name("拉我关键字").description("收到以它开头的私信才去拉，「拉我3」这种带数字也认。").defaultValue("拉我").build()
      );
   private final Setting<List<String>> pullWhitelist = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.StringListSetting.Builder()
            .name("拉珍珠白名单")
            .description("只接受这些玩家的请求。双号必填，留空等于谁都不拉。")
            .defaultValue(new ArrayList<>())
            .visible(this::isPullerRole)
            .build()
      );
   private final Setting<Integer> pullCooldown = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("拉珍珠冷却")
            .description("拉完一次至少隔多久才接下一次请求\n（40 tick = 2 秒）。")
            .defaultValue(40)
            .min(0)
            .sliderMax(400)
            .visible(this::isPullerRole)
            .build()
      );
   private final Setting<Boolean> distanceCheck = this.sgPearl
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("太远的不拉").description("离珍珠点太远时拒绝请求，并私信告诉对方。").defaultValue(true).build());
   private final Setting<Integer> maxDistance = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("最大距离")
            .description("允许拉珍珠的最大距离（格）。")
            .defaultValue(120)
            .min(10)
            .sliderMin(10)
            .sliderMax(300)
            .visible(this.distanceCheck::get)
            .build()
      );
   private final Setting<Boolean> secPearlWalk = section(this.sgPearl, "赶路");
   private final Setting<Integer> pathTimeout = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("赶路超时")
            .description("去珍珠点最多走多久\n（200 tick = 10 秒），超时放弃。")
            .defaultValue(200)
            .min(20)
            .sliderMin(20)
            .sliderMax(2000)
            .build()
      );
   private final Setting<Boolean> pullerNoDig = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("赶路不挖掘")
            .description("赶路时禁止寻路破坏方块。默认开；路线本来要挖一段才关。")
            .defaultValue(true)
            .visible(this::isPullerRole)
            .build()
      );
   private final Setting<Boolean> returnToStart = this.sgPearl
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("使用后返回出发点").description("拉完自动走回开始时的位置。").defaultValue(true).build());
   private final Setting<Boolean> secPearlAdvanced = section(this.sgPearl, "高级");
   private final Setting<Boolean> customRegex = this.sgPearl
      .add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder().name("自定义私聊正则").description("服务器私信格式不一样时打开，自己填正则。").defaultValue(false).build());
   private final Setting<String> regex = this.sgPearl
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("私聊正则")
            .description("两个捕获组：第 1 组发送者，第 2 组内容。不改就别动。")
            .defaultValue("^\ud83d\udce8\\s+([^➡]+?)\\s+➡\\s+(.+)$")
            .visible(this.customRegex::get)
            .build()
      );
   private final Setting<Boolean> secTrioRole = section(this.sgTrio, "角色", () -> this.mode.get() == StashMover.Mode.TRIO);
   private final Setting<Boolean> onlyMover = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("只开1号搬运端")
            .description("2/3 号交给 ZenithProxy，本号固定当 1 号。")
            .defaultValue(false)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<Boolean> roleMover = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("1号搬运端")
            .description("在两区往返搬货、不自杀。三个角色只能选一个。")
            .defaultValue(true)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && !this.onlyMover.get())
            .onChanged(v -> {
               if (v) {
                  this.onRoleChanged(0);
               }
            })
            .build()
      );
   private final Setting<Boolean> roleSource = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("2号待搬运箱端")
            .description("守在待搬运箱区珍珠房，收到「拉我N」就点活板门。")
            .defaultValue(false)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && !this.onlyMover.get())
            .onChanged(v -> {
               if (v) {
                  this.onRoleChanged(1);
               }
            })
            .build()
      );
   private final Setting<Boolean> roleStore = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
            .name("3号存储箱端")
            .description("守在存储箱区珍珠房，收到「拉我N」就点活板门。")
            .defaultValue(false)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && !this.onlyMover.get())
            .onChanged(v -> {
               if (v) {
                  this.onRoleChanged(2);
               }
            })
            .build()
      );
   private final Setting<Boolean> secTrioPeer = section(this.sgTrio, "配对", () -> this.mode.get() == StashMover.Mode.TRIO);
   private final Setting<String> peerSource = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("2号ID（待搬运箱端）")
            .description("2 号 ID，1 号要回待搬运箱区时发给他。")
            .defaultValue("")
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<String> peerStore = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("3号ID（存储箱端）")
            .description("3 号 ID，1 号要去卸货时发给他。")
            .defaultValue("")
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO)
            .build()
      );
   private final Setting<String> peerMover = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.StringSetting.Builder()
            .name("1号ID（搬运端）")
            .description("只响应这个 ID 的请求，其他人一律不理。")
            .defaultValue("")
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && !this.onlyMover.get() && (this.roleSource.get() || this.roleStore.get()))
            .build()
      );
   private final Setting<Boolean> secTrioPos = section(this.sgTrio, "坐标", () -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole());
   private final Setting<StashMover.ChestMode> sourceChestMode = this.sgTrio
      .add(
         ((Builder)((Builder)((Builder)((Builder)new Builder().name("待搬运方式")).description("待搬运箱区的检索方式（三号模式专用）。")).defaultValue(StashMover.ChestMode.AUTO))
               .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole()))
            .build()
      );
   private final Setting<BlockPos> sourceTarget = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("待搬运箱位置")
            .description("待搬运箱区的基准坐标，用于判区与单箱模式。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<BlockPos> sourcePos1 = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("待搬运框选位置1")
            .description("区域框选的一角。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole() && this.sourceChestMode.get() == StashMover.ChestMode.RANGE)
            .build()
      );
   private final Setting<BlockPos> sourcePos2 = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("待搬运框选位置2")
            .description("区域框选的另一角。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole() && this.sourceChestMode.get() == StashMover.ChestMode.RANGE)
            .build()
      );
   private final Setting<BlockPos> sourceTrapdoor = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("待搬运箱区活板门")
            .description("待搬运箱区活板门，1 号每趟往水柱投一颗珍珠。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<BlockPos> trioStoreChest = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("存储箱位置")
            .description("卸货的箱子（三号模式）。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<BlockPos> storeTrapdoor = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("存储箱区活板门")
            .description("存储箱区活板门，1 号每趟往水柱投一颗珍珠。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<BlockPos> sourcePearlChest = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("待搬运箱区珍珠箱")
            .description("2 号点的珍珠箱。0,0,0 = 用下面的通用珍珠箱。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<BlockPos> storePearlChest = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("存储箱区珍珠箱")
            .description("3 号点的珍珠箱。0,0,0 = 用下面的通用珍珠箱。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<BlockPos> trioPearlChest = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.BlockPosSetting.Builder()
            .name("珍珠箱位置")
            .description("通用珍珠箱，只放了一个箱子时填这里；上面两个填了以分区为准。")
            .defaultValue(new BlockPos(0, 0, 0))
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<Boolean> secTrioParam = section(this.sgTrio, "参数", () -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole());
   private final Setting<Integer> restockThreshold = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("补货阈值")
            .description("手上珍珠少于这个数就去补。")
            .defaultValue(4)
            .min(1)
            .sliderMax(16)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<Integer> restockTarget = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("补货目标")
            .description("精确补到这个数，一颗一颗补。")
            .defaultValue(16)
            .min(1)
            .sliderMax(16)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private final Setting<Integer> startMaxDistance = this.sgTrio
      .add(
         new meteordevelopment.meteorclient.settings.IntSetting.Builder()
            .name("启动最远距离")
            .description("开模块时离最近区超过这个数就报警暂停（格）。")
            .defaultValue(64)
            .min(16)
            .max(512)
            .sliderMax(256)
            .visible(() -> this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole())
            .build()
      );
   private static final int ARRIVE_WAIT_TICKS = 40;
   private static final int PACE_SETTLE_DONE = 10;
   private static final int PACE_STEP = 6;
   private static final int PACE_THROW_DONE = 10;
   private static final int PACE_RESTOCK_DONE = 10;
   private static final int PACE_TRAPDOOR_CLICK = 14;
   private static final double PEARL_NEAR_HORIZONTAL = 2.5;
   private static final double PEARL_NEAR_DY = 2.5;
   private static final int PULLER_GOAL_RANGE = 2;
   private static final int PEARL_CONFIRM_TICKS = 6;
   private static final int PEARL_CONFIRM_TIMEOUT = 100;
   private static final int FRONT_ALIGN_MAX_TRIES = 3;
   private static final int FRONT_ALIGN_TIMEOUT = 240;
   private static final double TRIO_CENTER_DIST = 1.2;
   private static final double FRONT_CELL_TOLERANCE = 0.45;
   private static final Direction[] HORIZONTAL_DIRS = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
   private static final int SIGN_SCAN_UP = 3;
   private static final double PEARL_IN_COLUMN_XZ = 0.55;
   private static final int TRIO_CENTER_STALL_TICKS = 6;
   private static final int TRIO_THROW_TIMEOUT = 40;
   private static final int TRIO_MAX_THROW_RETRIES = 3;
   private static final double TRIO_RETREAT_DISTANCE = 1.0;
   private static final int TRIO_APPROACH_TIMEOUT = 120;
   private static final int TRIO_RETREAT_TIMEOUT = 80;
   private static final int ANTI_STUCK_TRIGGER = 8;
   private static final long ANTI_STUCK_WINDOW_MS = 5000L;
   private static final int ANTI_STUCK_SETTLE_TICKS = 20;
   private static final long ANTI_STUCK_COOLDOWN_MS = 10000L;
   private static final int SKIP_TICKS = 200;
   private static final int FILTERED_WARN_INTERVAL = 600;
   private long tick;
   private int cooldown;
   private StashMover.MoverState moverState = StashMover.MoverState.LOOT;
   private final Set<BlockPos> blacklist = new HashSet<>();
   private final LinkedHashMap<BlockPos, Long> skippedUntil = new LinkedHashMap<>();
   private long lastFilteredWarnTick;
   private final List<BlockPos> chestQueue = new ArrayList<>();
   private int queueIndex;
   private BlockPos openChest;
   private int openAttempts;
   private BlockPos pathTarget;
   private StashMover.PathGoal pathGoal;
   private final Map<BlockPos, StashMover.ChestApproach> chestApproachCache = new HashMap<>();
   private final Set<BlockPos> chestNoSpot = new HashSet<>();
   private final Map<BlockPos, LinkedHashMap<BlockPos, Long>> chestFailedSpots = new HashMap<>();
   private static final long SPOT_RETRY_AFTER_TICKS = 1200L;
   private long lastSpotRotateTick;
   private long storageFullWaitStart;
   private BlockPos storageFullWaitChest;
   private static final long STORAGE_FULL_WAIT_LIMIT = 3600L;
   private BlockPos approachChest;
   private long approachStartTick;
   private static final int APPROACH_TIMEOUT = 600;
   private static final int LOS_LOOKAHEAD = 4;
   private boolean enderPutDone;
   private boolean enderTakeDone;
   private BlockPos enderTarget;
   private BlockPos enderChestCache;
   private long enderChestCacheTick;
   private long enderStateStart;
   private static final int ENDER_STATE_TIMEOUT = 600;
   private static final int ENDER_CLOSE_LIMIT = 3;
   private int enderCloseCount;
   private boolean enderOpenLogged;
   private static final int ENDER_SCAN_TTL = 20;
   private long pathStartTick;
   private long pathToSince;
   private int pathRetries;
   private boolean finalTrip;
   private int pullCount;
   private int expectedN;
   private boolean ackReceived;
   private long lastSendTick;
   private int resendCount;
   private long verifyStartTick;
   private long lastPearlThrowTick;
   private long dualTeleportWaitStart;
   private int dualTeleportResends;
   private long dualArriveWaitStart;
   private long dualSettleStart;
   private int pearlConfirmStreak;
   private long pearlConfirmedTick;
   private long pearlConfirmStart;
   private int pearlConfirmRetries;
   private long refillStartTick;
   private BlockPos cachedLava;
   private long lavaScanTick;
   private int warnCooldown;
   private String stuckReason = "";
   private long nextAlarmTick;
   private boolean forwardHeld;
   private int backoffTicks;
   private boolean sneakHeld;
   private StashMover.TrioState trioState = StashMover.TrioState.SETTLE;
   private int throwSub;
   private int throwRetries;
   private BlockPos throwSafeSpot;
   private int frontAlignTries;
   private long frontWalkStart;
   private BlockPos stepTarget;
   private int stepTicks;
   private int stepStuckTicks;
   private int stepPhase;
   private double stepLastX;
   private double stepLastZ;
   private int stepFailCount;
   private int edgeTicks;
   private int edgeStuckTicks;
   private int edgeCentered;
   private int edgePhase;
   private double edgeLastX;
   private double edgeLastZ;
   private int pearlCountBefore;
   private int restockPhase;
   private int restockPutbackTries;
   private static final double STEP_ARRIVE_EPS = 0.35;
   private Runnable afterMoveAction;
   private final Map<StashMoveLogic.Zone, BlockPos> zoneSafeSpot = new HashMap<>();
   private int restockRetries;
   private long nextPearlCheckTick;
   private StashMoveLogic.Zone trioZone = StashMoveLogic.Zone.UNKNOWN;
   private long teleportWaitStart;
   private Vec3 lastPos;
   private long arriveWaitStart;
   private int trapdoorClickAttempts;
   private int trapdoorRetreats;
   private String lastSideDump = "";
   private long lastHeartbeatTick;
   private long lastHeartbeatPrintTick;
   private String lastHeartbeatSummary = "";
   private final TeleportFloodDetector teleportFlood = new TeleportFloodDetector(5000L, 8);
   private int antiStuckTicks = -1;
   private long antiStuckCooldownUntil;
   private int antiStuckCount;
   private volatile boolean antiStuckPending;
   private int ignoredTeleports;
   private boolean pullActive;
   private BlockPos pullPos;
   private String pullRequester;
   private int pullN = -1;
   private long pullStartTick;
   private int pullPhase;
   private boolean pullClickSent;
   private boolean pullTrapdoorWasOpen;
   private long pullClickStartTick;
   private int pullClickAttempts;
   private BlockPos pullStartPos;
   private long pullReturnStart;
   private long lastPullEndTick = -100000L;
   private int restockStepsLeft;
   private int restockChestSlot;
   private int restockInvSlot;
   private boolean unloadedSomething;
   private long lastProgressTick;
   private static final String[] THROW_SUB_NAMES = new String[]{"开始/检珍珠", "校正站位", "开活板门", "潜行走近", "投掷", "退回安全格", "校验珍珠"};

   private static Setting<Boolean> section(SettingGroup group, String name) {
      return section(group, name, null);
   }

   private static Setting<Boolean> section(SettingGroup group, String name, IVisible visible) {
      return group.add(new FoSectionSetting.Builder().name(name).description("").visible(visible).build());
   }

   public StashMover() {
      super(AddonTemplate.CATEGORY, "FO 自动搬运", "珍珠超穿自动搬运：\n双号搬运/拉珍珠、三号模式（1搬运+2拉珍珠）。\n⚠️ 双号搬运模式的出生点必须设在\n待搬运箱旁边（箱子搜索半径最大 20 格）。");
   }

   @Override
   public void onActivate() {
      this.tick = 0L;
      this.cooldown = 0;
      this.blacklist.clear();
      this.chestApproachCache.clear();
      this.chestNoSpot.clear();
      this.chestFailedSpots.clear();
      this.storageFullWaitStart = 0L;
      this.skippedUntil.clear();
      this.lastFilteredWarnTick = 0L;
      this.chestQueue.clear();
      this.queueIndex = 0;
      this.openChest = null;
      this.openAttempts = 0;
      this.clearPathTarget();
      this.pathStartTick = 0L;
      this.pathRetries = 0;
      this.finalTrip = false;
      this.ackReceived = false;
      this.resendCount = 0;
      this.cachedLava = null;
      this.stuckReason = "";
      this.nextAlarmTick = 0L;
      this.forwardHeld = false;
      this.backoffTicks = 0;
      this.sneakHeld = false;
      this.lastPullEndTick = -100000L;
      this.restockStepsLeft = 0;
      this.pullActive = false;
      this.unloadedSomething = false;
      this.lastProgressTick = 0L;
      this.resetEnderTrip();
      this.invalidateEnderCache();
      this.dualTeleportWaitStart = 0L;
      this.dualTeleportResends = 0;
      this.dualArriveWaitStart = 0L;
      this.dualSettleStart = 0L;
      this.pearlConfirmStreak = 0;
      this.pearlConfirmedTick = 0L;
      this.pearlConfirmStart = 0L;
      this.pearlConfirmRetries = 0;
      this.moverState = StashMover.MoverState.ZONE_CHECK;
      this.trioState = StashMover.TrioState.SETTLE;
      this.trioZone = StashMoveLogic.Zone.UNKNOWN;
      this.throwSub = 0;
      this.throwRetries = 0;
      this.throwSafeSpot = null;
      this.zoneSafeSpot.clear();
      this.restockRetries = 0;
      this.nextPearlCheckTick = 0L;
      this.arriveWaitStart = 0L;
      this.trapdoorClickAttempts = 0;
      this.trapdoorRetreats = 0;
      this.restockPhase = 0;
      this.restockPutbackTries = 0;
      this.lastHeartbeatTick = 0L;
      this.lastHeartbeatPrintTick = 0L;
      this.lastHeartbeatSummary = "";
      this.teleportFlood.clear();
      this.antiStuckTicks = -1;
      this.antiStuckCooldownUntil = 0L;
      this.antiStuckCount = 0;
      this.antiStuckPending = false;
      this.ignoredTeleports = 0;
      this.lastPos = this.mc.player != null ? this.mc.player.position() : null;
      if (this.isTrioMover()) {
         this.trioZone = StashMoveLogic.Zone.UNKNOWN;
         this.trioState = StashMover.TrioState.SETTLE;
      }
   }

   @Override
   public void onDeactivate() {
      this.releaseMovementKeys();
      PathManagers.get().stop();
      PathManagers.get().setAllowBreak(true);
      this.blacklist.clear();
      this.chestApproachCache.clear();
      this.chestNoSpot.clear();
      this.chestFailedSpots.clear();
      this.storageFullWaitStart = 0L;
      this.chestQueue.clear();
      this.pullActive = false;
   }

   @EventHandler
   private void onGameLeft(GameLeftEvent event) {
      StashStats.get().reset();
      this.pullActive = false;
      this.teleportFlood.clear();
   }

   @EventHandler
   private void onPacketReceive(Receive event) {
      if (event.packet instanceof ClientboundPlayerPositionPacket packet) {
         if (this.isMoverRole() || this.isPullerRole()) {
            Set<Relative> relatives = packet.relatives();
            if (relatives.isEmpty()) {
               this.teleportFlood.clear();
               this.ignoredTeleports++;
            } else {
               boolean hasPosition = relatives.contains(Relative.X)
                  || relatives.contains(Relative.Y)
                  || relatives.contains(Relative.Z)
                  || relatives.contains(Relative.DELTA_X)
                  || relatives.contains(Relative.DELTA_Y)
                  || relatives.contains(Relative.DELTA_Z);
               if (hasPosition) {
                  if (this.teleportFlood.record(System.currentTimeMillis())) {
                     this.antiStuckPending = true;
                  }
               }
            }
         }
      }
   }

   private void startAntiStuck() {
      this.antiStuckTicks = 0;
      this.antiStuckCount++;
      this.releaseMovementKeys();
      PathManagers.get().stop();
      this.clearPathTarget();
      this.warning("检测到频繁传送（5 秒内 " + this.teleportFlood.count(System.currentTimeMillis()) + " 次相对校正，已忽略 " + this.ignoredTeleports + " 次整坐标传送），判定卡脚，开始脱困");
      this.info("卡住：请手动检查站位");
      this.ignoredTeleports = 0;
      if (this.debug.get()) {
         this.info(
            "【搬运】第 "
               + this.antiStuckCount
               + " 次，状态="
               + this.trioState
               + "，在水里="
               + (this.mc.player.isInWater() ? "是" : "否")
               + "，碰撞="
               + this.mc.player.horizontalCollision
         );
      }
   }

   private boolean inLegitTeleportPhase() {
      if (this.mode.get() == StashMover.Mode.TRIO) {
         return this.trioState == StashMover.TrioState.WAIT_TELEPORT
            || this.trioState == StashMover.TrioState.ARRIVE_WAIT
            || this.trioState == StashMover.TrioState.THROW;
      } else {
         return this.mode.get() != StashMover.Mode.MOVER
            ? false
            : this.moverState == StashMover.MoverState.WAIT_TELEPORT
               || this.moverState == StashMover.MoverState.ARRIVE_WAIT
               || this.moverState == StashMover.MoverState.THROW;
      }
   }

   private void tickAntiStuck() {
      this.antiStuckTicks++;
      if (this.antiStuckTicks >= 20) {
         BlockPos safe = this.findAntiStuckSpot();
         if (safe != null) {
            this.info("尝试移动到附近的安全位置");
            this.pathTarget = safe;
            this.pathStartTick = this.tick;
            this.pathToSince = this.tick;
            this.pathRetries = 0;
            PathManagers.get().stop();
            PathManagers.get().moveToPrecise(safe);
         } else {
            this.warning("附近 5 格内找不到能站的格子，请手动处理");
         }

         this.antiStuckTicks = -1;
         this.antiStuckCooldownUntil = System.currentTimeMillis() + 10000L;
         this.teleportFlood.clear();
         this.antiStuckPending = false;
         this.cooldown = 6;
      }
   }

   private BlockPos findAntiStuckSpot() {
      BlockPos base = this.mc.player.blockPosition();
      int[] dyOrder = new int[]{0, -1, 1, -2, 2, -3, 3};

      for (int r = 1; r <= 5; r++) {
         for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) == r) {
                  for (int dy : dyOrder) {
                     BlockPos p = base.offset(dx, dy, dz);
                     if (this.isStandable(p)) {
                        return p;
                     }
                  }
               }
            }
         }
      }

      return null;
   }

   @EventHandler
   private void onTick(Pre event) {
      if (this.mc.player != null && this.mc.level != null) {
         this.tick++;
         this.lastPos = this.lastPos == null ? this.mc.player.position() : this.lastPos;
         if (this.containerOpen()) {
            this.openAttempts = 0;
         }

         if (this.backoffTicks > 0) {
            this.mc.options.keyDown.setDown(true);
            this.backoffTicks--;
            if (this.backoffTicks <= 0) {
               this.mc.options.keyDown.setDown(false);
            }
         }

         if (this.antiStuckTicks >= 0) {
            this.tickAntiStuck();
         } else {
            if (this.antiStuckPending) {
               this.antiStuckPending = false;
               long now = System.currentTimeMillis();
               if (this.tick >= 100L && now >= this.antiStuckCooldownUntil) {
                  boolean inWater = this.mc.player != null && this.mc.player.isInWater();
                  if (!inWater && !this.inLegitTeleportPhase()) {
                     this.startAntiStuck();
                     return;
                  }

                  this.teleportFlood.clear();
                  if (this.debug.get()) {
                     this.info("【防卡】忽略一次（" + (inWater ? "在水里" : "传送/投掷阶段") + "）");
                  }
               }
            }

            if (this.cooldown > 0) {
               this.cooldown--;
            } else {
               if (PathManagers.get().isPathing()
                  && this.lastPos != null
                  && !StashMoveLogic.isStalled(this.lastPos.x, this.lastPos.z, this.mc.player.getX(), this.mc.player.getZ(), 0.05)) {
                  this.progress();
               }

               try {
                  if (this.isMoverRole()) {
                     if (this.mode.get() == StashMover.Mode.TRIO) {
                        this.tickTrioMover();
                     } else {
                        this.tickDualMover();
                     }
                  } else if (this.isPullerRole()) {
                     this.tickPuller();
                  }
               } catch (Exception e) {
                  if (this.debug.get()) {
                     this.error("自动搬运出错: " + e);
                  }
               } finally {
                  if (this.lastPos != null) {
                     this.lastPos = this.mc.player.position();
                  }
               }
            }
         }
      }
   }

   private void onRoleChanged(int which) {
      if (which != 0 && this.roleMover != null) {
         this.roleMover.set(false);
      }

      if (which != 1 && this.roleSource != null) {
         this.roleSource.set(false);
      }

      if (which != 2 && this.roleStore != null) {
         this.roleStore.set(false);
      }
   }

   private boolean isMoverRole() {
      if (this.mode.get() == StashMover.Mode.MOVER) {
         return true;
      } else {
         return this.mode.get() != StashMover.Mode.TRIO ? false : this.onlyMover.get() || this.roleMover.get();
      }
   }

   private boolean isTrioMover() {
      return this.mode.get() == StashMover.Mode.TRIO && this.isMoverRole();
   }

   private boolean isPullerRole() {
      return this.mode.get() == StashMover.Mode.PEARL
         ? true
         : this.mode.get() == StashMover.Mode.TRIO && !this.onlyMover.get() && (this.roleSource.get() || this.roleStore.get());
   }

   private void tickDualMover() {
      if (this.moverState != StashMover.MoverState.STUCK && this.tick - this.lastProgressTick > 2400L) {
         this.enterStuck("长时间没有进展（2 分钟无有效动作）");
      } else {
         switch (this.moverState) {
            case ZONE_CHECK:
               this.dualZoneCheck();
               break;
            case LOOT:
               this.dualLoot();
               break;
            case ENDER_PUT:
               this.dualEnderPut();
               break;
            case SEND:
               this.dualSend();
               break;
            case WAIT_ACK:
               this.dualWaitAck();
               break;
            case WAIT_TELEPORT:
               this.dualWaitTeleport();
               break;
            case ARRIVE_WAIT:
               this.dualArriveWait();
               break;
            case SETTLE:
               this.dualSettle();
               break;
            case UNLOAD:
               this.dualUnload();
               break;
            case ENDER_TAKE:
               this.dualEnderTake();
               break;
            case TAKE_PEARL:
               this.dualTakePearl();
               break;
            case THROW:
               this.dualThrow();
               break;
            case PUT_BACK:
               this.dualPutBack();
               break;
            case CONFIRM_PEARL:
               this.dualConfirmPearl();
               break;
            case SUICIDE_PREP:
               this.dualSuicidePrep();
               break;
            case SUICIDE_LAVA:
               this.dualSuicideLava();
               break;
            case DEAD_WAIT:
               this.dualDeadWait();
               break;
            case REFILL:
               this.dualRefill();
               break;
            case STUCK:
               this.tickStuck();
         }
      }
   }

   private void dualZoneCheck() {
      BlockPos store = this.storeChest.get();
      if (store.equals(BlockPos.ZERO)) {
         this.enterStuck("请先设置存储箱位置");
      } else {
         BlockPos source = this.dualSourceAnchor();
         StashMoveLogic.Zone zone;
         if (source != null) {
            zone = StashMoveLogic.nearerZone(
               this.mc.player.getX(), this.mc.player.getZ(), source.getX() + 0.5, source.getZ() + 0.5, store.getX() + 0.5, store.getZ() + 0.5
            );
            this.debugMsg("[双号][判区] 双锚点取近：离源区 " + this.distText(source) + "，离存储区 " + this.distText(store));
         } else {
            double d = this.nearestStoreAnchorDistanceXZ();
            zone = StashMoveLogic.storeZoneByDistance(d, this.dualZoneRadius.get().intValue());
            this.debugMsg("[双号][判区] 自动搜索按半径兜底：离存储侧最近 " + (d == Double.MAX_VALUE ? "未配置锚点" : numberText(d) + " 格") + "，判定半径 " + this.dualZoneRadius.get() + " 格");
         }

         if (zone == StashMoveLogic.Zone.STORE) {
            this.info("判定在存储区：先卸货、补回程票，再自杀回待搬运箱区");
            this.dualArriveWaitStart = this.tick;
            this.dualSettleStart = 0L;
            this.moverState = StashMover.MoverState.ARRIVE_WAIT;
            this.cooldown = 6;
         } else {
            this.debugMsg("[双号][判区] 判定在待搬运箱区，开始取货");
            this.moverState = StashMover.MoverState.LOOT;
            this.cooldown = 0;
         }

         this.progress();
      }
   }

   private BlockPos dualSourceAnchor() {
      switch ((StashMover.ChestMode)this.chestMode.get()) {
         case SINGLE:
            BlockPos t = this.targetChest.get();
            return t.equals(BlockPos.ZERO) ? null : t;
         case RANGE:
            BlockPos a = this.pos1.get();
            BlockPos b = this.pos2.get();
            if (!a.equals(BlockPos.ZERO) && !b.equals(BlockPos.ZERO)) {
               return new BlockPos((a.getX() + b.getX()) / 2, (a.getY() + b.getY()) / 2, (a.getZ() + b.getZ()) / 2);
            }

            return null;
         default:
            return null;
      }
   }

   private double nearestStoreAnchorDistanceXZ() {
      double best = Double.MAX_VALUE;

      for (BlockPos p : new BlockPos[]{this.storeChest.get(), this.pearlChest.get(), this.trapdoor.get()}) {
         if (p != null && !p.equals(BlockPos.ZERO)) {
            double d = Math.hypot(this.mc.player.getX() - (p.getX() + 0.5), this.mc.player.getZ() - (p.getZ() + 0.5));
            if (d < best) {
               best = d;
            }
         }
      }

      return best;
   }

   private String distText(BlockPos p) {
      return numberText(Math.hypot(this.mc.player.getX() - (p.getX() + 0.5), this.mc.player.getZ() - (p.getZ() + 0.5))) + " 格";
   }

   private static String numberText(double d) {
      return String.format(Locale.ROOT, "%.0f", d);
   }

   private void dualLoot() {
      if (this.inventoryFull()) {
         if (!this.tryEnterEnderPut(() -> this.moverState = StashMover.MoverState.ENDER_PUT)) {
            this.closeScreen();
            this.moverState = StashMover.MoverState.SEND;
         }
      } else if (this.containerOpen()) {
         StashMoveLogic.TakeOutcome outcome = this.takeFromContainer();
         if (outcome != StashMoveLogic.TakeOutcome.TAKEN) {
            this.closeScreen();
            if (outcome == StashMoveLogic.TakeOutcome.NO_MATCH) {
               this.skipChest(this.openChest);
               this.openChest = null;
               this.cooldown = 6;
            } else if (this.chestMode.get() == StashMover.ChestMode.SINGLE && this.waitForFill.get() && !this.finalTrip) {
               this.refillStartTick = this.tick;
               this.moverState = StashMover.MoverState.REFILL;
               this.info("待搬运箱已空，等待刷新…");
            } else {
               this.blacklistChest(this.openChest);
               this.openChest = null;
            }
         }
      } else if (this.inventoryFull()) {
         if (!this.tryEnterEnderPut(() -> this.moverState = StashMover.MoverState.ENDER_PUT)) {
            this.moverState = StashMover.MoverState.SEND;
         }
      } else {
         BlockPos chest = this.nextLootChest();
         if (chest == null) {
            if (this.filteredCount() > 0) {
               this.warnFiltered();
            } else {
               this.warnThrottled("箱子搜索半径内没有待搬运箱，请检查重生点是否在箱子旁边");
            }
         } else if (this.goOpenChest(chest)) {
            ;
         }
      }
   }

   private void dualEnderPut() {
      if (!this.enderPutTick()) {
         this.moverState = StashMover.MoverState.LOOT;
         this.cooldown = 6;
         this.debugMsg("[末影箱] 存货结束，回取货");
      }
   }

   private void dualEnderTake() {
      if (!this.enderTakeTick()) {
         this.moverState = StashMover.MoverState.UNLOAD;
         this.cooldown = 6;
         this.debugMsg("[末影箱] 取货结束，回卸货");
      }
   }

   private void dualSend() {
      if (this.targetPlayer.get().isBlank()) {
         this.enterStuck("请先填写搬运目标玩家 ID");
      } else {
         this.sendPullRequest(this.targetPlayer.get());
         if (this.waitAck.get()) {
            this.moverState = StashMover.MoverState.WAIT_ACK;
         } else {
            this.startTeleportWait();
         }
      }
   }

   private void resendPullRequest(String target) {
      if (target != null && !target.isBlank() && this.mc.player != null) {
         this.sendPrivate(target, PeerMessageLogic.buildRequest(this.keyword.get(), this.expectedN));
         this.debugMsg("原样重发「" + this.keyword.get() + this.expectedN + "」给 " + target);
         this.progress();
      }
   }

   private void startTeleportWait() {
      this.releaseMovementKeys();
      PathManagers.get().stop();
      this.clearPathTarget();
      this.closeScreen();
      this.dualTeleportWaitStart = this.tick;
      this.dualTeleportResends = 0;
      this.moverState = StashMover.MoverState.WAIT_TELEPORT;
      this.progress();
      this.debugMsg("[双号][拉我] 已发出请求，原地等被拉走（" + this.teleportWaitTimeout.get() + " tick 没走就重发）");
   }

   private void dualWaitAck() {
      if (this.dualTeleportJumpedNow()) {
         this.onDualArrived();
      } else if (this.ackReceived) {
         this.startTeleportWait();
      } else {
         if (this.tick - this.lastSendTick > 300L) {
            if (this.resendCount < 3) {
               this.resendCount++;
               this.sendPullRequest(this.targetPlayer.get());
               this.debugMsg("等确认超时，第 " + this.resendCount + " 次重发「拉我N」");
            } else {
               this.enterStuck("等待搭档确认超时（已重发 3 次）");
            }
         }
      }
   }

   private boolean dualTeleportJumpedNow() {
      if (this.lastPos != null && this.mc.player != null) {
         Vec3 now = this.mc.player.position();
         return StashMoveLogic.teleportJumped(this.lastPos.x, this.lastPos.z, now.x, now.z, 32.0);
      } else {
         return false;
      }
   }

   private void onDualArrived() {
      this.closeScreen();
      this.releaseMovementKeys();
      PathManagers.get().stop();
      this.clearPathTarget();
      this.blacklist.clear();
      this.chestApproachCache.clear();
      this.chestNoSpot.clear();
      this.chestFailedSpots.clear();
      this.storageFullWaitStart = 0L;
      this.skippedUntil.clear();
      this.chestQueue.clear();
      this.queueIndex = 0;
      this.openChest = null;
      this.openAttempts = 0;
      this.trapdoorClickAttempts = 0;
      this.throwSub = 0;
      this.throwRetries = 0;
      this.dualArriveWaitStart = this.tick;
      this.dualSettleStart = 0L;
      this.moverState = StashMover.MoverState.ARRIVE_WAIT;
      this.info("已到达存储区，先等 2 秒让区块加载");
      this.progress();
   }

   private void dualWaitTeleport() {
      this.releaseMovementKeys();
      if (PathManagers.get().isPathing()) {
         PathManagers.get().stop();
      }

      if (this.dualTeleportJumpedNow()) {
         this.onDualArrived();
      } else {
         if (this.tick - this.dualTeleportWaitStart > this.teleportWaitTimeout.get().intValue()) {
            if (this.dualTeleportResends < 3) {
               this.dualTeleportResends++;
               this.dualTeleportWaitStart = this.tick;
               this.warning("还没被拉过去（" + this.teleportWaitTimeout.get() + " tick 超时），第 " + this.dualTeleportResends + " 次重发「拉我" + this.expectedN + "」");
               this.resendPullRequest(this.targetPlayer.get());
            } else {
               this.enterStuck("等待被拉走超时（已重发 3 次）：检查搭档是否在线、珍珠点是否填对、腔室里有没有你的珍珠");
            }
         }
      }
   }

   private void dualArriveWait() {
      this.releaseMovementKeys();
      if (PathManagers.get().isPathing()) {
         PathManagers.get().stop();
      }

      long waited = this.tick - this.dualArriveWaitStart;
      if (waited < 40L) {
         if (this.debug.get() && waited % 20L == 0L) {
            this.debugMsg("[双号][到达] 等待加载 " + waited / 20L + "/2 秒");
         }
      } else {
         this.dualSettleStart = this.tick;
         this.moverState = StashMover.MoverState.SETTLE;
         this.cooldown = 6;
         this.debugMsg("[双号][到达] 加载完成，开始脱离气泡柱");
      }
   }

   private void dualSettle() {
      BlockPos stand = this.trapdoor.get();
      if (stand.equals(BlockPos.ZERO)) {
         this.enterStuck("请先设置搬运活板门位置");
      } else {
         BlockPos feet = this.mc.player.blockPosition();
         boolean inColumn = this.mc.player.isInWater() || feet.equals(stand);
         if (!inColumn) {
            this.debugMsg("[双号][脱离] 已离开气泡柱，去卸货");
            this.dualSettleStart = 0L;
            this.moverState = StashMover.MoverState.UNLOAD;
            this.cooldown = 10;
         } else {
            if (this.dualSettleStart == 0L) {
               this.dualSettleStart = this.tick;
            }

            if (this.tick - this.dualSettleStart > 300L) {
               this.enterStuck("被拉过来后卡在气泡柱里出不来（检查活板门能不能从里面点开）");
            } else if (this.settlePosition(stand)) {
               this.debugMsg("[双号][脱离] 已离开气泡柱，去卸货");
               this.dualSettleStart = 0L;
               this.moverState = StashMover.MoverState.UNLOAD;
               this.cooldown = 10;
            }
         }
      }
   }

   private void dualTakePearl() {
      if (this.ownPearlInColumn(this.trapdoor.get().below(1))) {
         this.closeScreen();
         this.moverState = StashMover.MoverState.PUT_BACK;
      } else if (this.countPearls() > 0) {
         this.closeScreen();
         this.moverState = StashMover.MoverState.THROW;
      } else {
         BlockPos chestPos = this.pearlChest.get();
         if (chestPos.equals(BlockPos.ZERO)) {
            this.enterStuck("请先设置珍珠箱位置");
         } else if (this.containerOpen()) {
            int slot = this.findPearlSlotInContainer();
            if (slot < 0) {
               this.closeScreen();
               this.enterStuck("珍珠箱里没有珍珠");
            } else {
               this.clickSlot(slot, ContainerInput.QUICK_MOVE);
               this.cooldown = Math.max(1, this.clickDelay.get());
            }
         } else if (this.goOpenChest(chestPos)) {
            ;
         }
      }
   }

   private void dualThrow() {
      BlockPos stand = this.trapdoor.get();
      if (stand.equals(BlockPos.ZERO)) {
         this.enterStuck("请先设置搬运活板门位置");
      } else {
         StashMover.ThrowSeq r = this.tickThrowSequence(stand, () -> {
            this.releaseSneak();
            this.startPearlConfirm("投掷完成");
         });
         if (r == StashMover.ThrowSeq.NO_PEARL) {
            this.moverState = StashMover.MoverState.TAKE_PEARL;
         }
      }
   }

   private void dualPutBack() {
      if (this.countPearls() == 0) {
         this.closeScreen();
         this.afterPutBack();
      } else if (this.containerOpen()) {
         if (this.containerIsFull()) {
            this.closeScreen();
            this.afterPutBack();
         } else {
            int slot = this.findPearlSlotInInventory();
            if (slot < 0) {
               this.closeScreen();
               this.afterPutBack();
            } else {
               this.clickSlot(slot, ContainerInput.QUICK_MOVE);
               this.cooldown = Math.max(1, this.clickDelay.get());
            }
         }
      } else {
         BlockPos chestPos = this.pearlChest.get();
         if (chestPos.equals(BlockPos.ZERO)) {
            this.enterStuck("请先设置珍珠箱位置");
         } else if (this.goOpenChest(chestPos)) {
            ;
         }
      }
   }

   private void afterPutBack() {
      if (this.pearlConfirmedTick > 0L) {
         this.moverState = StashMover.MoverState.SUICIDE_PREP;
         this.cooldown = 20;
      } else {
         this.startPearlConfirm("余量已还，回程票未确认");
      }
   }

   private void startPearlConfirm(String reason) {
      this.closeScreen();
      this.pearlConfirmStreak = 0;
      this.pearlConfirmStart = this.tick;
      this.moverState = StashMover.MoverState.CONFIRM_PEARL;
      this.cooldown = 6;
      this.debugMsg("[双号][回程票] " + reason + "，开始确认腔室里的珍珠");
   }

   private void dualConfirmPearl() {
      BlockPos stand = this.trapdoor.get();
      if (stand.equals(BlockPos.ZERO)) {
         this.enterStuck("请先设置搬运活板门位置");
      } else if (this.ownPearlInColumn(stand.below(1))) {
         this.pearlConfirmStreak++;
         if (StashMoveLogic.pearlConfirmed(this.pearlConfirmStreak, 6)) {
            this.pearlConfirmedTick = this.tick;
            int delay = this.suicideDelay.get();
            this.info("回程票已确认（腔室里检测到自己的珍珠），" + delay / 20 + " 秒后自杀");
            if (this.countPearls() > 0) {
               this.moverState = StashMover.MoverState.PUT_BACK;
               this.cooldown = 6;
            } else {
               this.moverState = StashMover.MoverState.SUICIDE_PREP;
               this.cooldown = 20;
            }
         }
      } else {
         this.pearlConfirmStreak = 0;
         if (this.tick - this.pearlConfirmStart > 100L) {
            this.pearlConfirmRetries++;
            if (this.pearlConfirmRetries > 3) {
               this.enterStuck("投出去的珍珠一直不在腔室里（已重投 " + (this.pearlConfirmRetries - 1) + " 次），请手动检查活板门/水柱结构");
               return;
            }

            this.warning("腔室里没检测到自己的珍珠，先补一颗再重投（第 " + this.pearlConfirmRetries + " 次）");
            this.throwSub = 0;
            this.throwRetries = 0;
            this.moverState = StashMover.MoverState.TAKE_PEARL;
            this.cooldown = 6;
         }
      }
   }

   private void dualUnload() {
      BlockPos store = this.storeChest.get();
      if (store.equals(BlockPos.ZERO)) {
         this.enterStuck("请先设置存储箱位置");
      } else if (!this.containerOpen()) {
         if (!this.hasItemsToUnload()) {
            this.finishDualUnload();
         } else if (this.goOpenChest(store)) {
            ;
         }
      } else if (this.containerIsFull()) {
         if (!this.waitStorageDrain(store)) {
            this.storageFullWaitStart = 0L;
            this.closeScreen();
            if (this.closeWhenFull.get()) {
               this.info("存储箱已满超过 180 秒，自动关闭模块");
               this.toggle();
            } else {
               this.enterStuck("存储箱超过 180 秒仍满，请检查漏斗");
            }
         }
      } else {
         this.storageFullWaitStart = 0L;
         if (this.oneTickTransfer.get()) {
            if (!this.unloadAllInOneTick()) {
               this.closeScreen();
               this.finishDualUnload();
            }
         } else {
            int slot = this.findInventorySlotToUnload();
            if (slot < 0) {
               this.closeScreen();
               this.finishDualUnload();
            } else {
               this.unloadedSomething = true;
               this.clickSlot(slot, ContainerInput.QUICK_MOVE);
               this.cooldown = Math.max(1, this.clickDelay.get());
               this.progress();
            }
         }
      }
   }

   private void finishDualUnload() {
      if (!this.tryEnterEnderTake(() -> this.moverState = StashMover.MoverState.ENDER_TAKE)) {
         this.onUnloadDone();
      }
   }

   private void onUnloadDone() {
      if (this.unloadedSomething) {
         StashStats.get().addTrip();
      }

      this.unloadedSomething = false;
      if (this.enderPutDone && !this.enderTakeDone) {
         this.warning("本趟末影箱里的货没取出来（存储区附近没找到末影箱？可填「存储区末影箱位置」坐标指定），会留到下一趟");
      }

      this.resetEnderTrip();
      this.invalidateEnderCache();
      if (this.finalTrip) {
         this.info("最后一趟运输完成（" + StashStats.get().displayText() + "），关闭模块");
         this.toggle();
      } else {
         this.info("本趟卸货完成：本次共 " + StashStats.get().displayText());
         this.pearlConfirmedTick = 0L;
         this.pearlConfirmStreak = 0;
         this.pearlConfirmRetries = 0;
         this.throwSub = 0;
         this.throwRetries = 0;
         this.moverState = StashMover.MoverState.TAKE_PEARL;
         this.cooldown = 10;
         this.debugMsg("[双号][卸货] 完成，去珍珠箱取珍珠充回程票");
      }
   }

   private void dualSuicidePrep() {
      if (this.pearlConfirmedTick <= 0L) {
         this.warning("还没确认腔室里有自己的珍珠（回程票没生效），先不自杀，回去重投");
         this.pearlConfirmStart = this.tick;
         this.pearlConfirmStreak = 0;
         this.moverState = StashMover.MoverState.CONFIRM_PEARL;
      } else {
         int delay = this.suicideDelay.get();
         if (!StashMoveLogic.canSuicide(this.tick, this.pearlConfirmedTick, delay)) {
            long waited = this.tick - this.pearlConfirmedTick;
            if (this.debug.get() && waited % 100L == 0L) {
               this.info("【搬运】回程票确认后等待 " + waited / 20L + "/" + delay / 20 + " 秒");
            }
         } else {
            this.closeScreen();
            if (this.suicideMode.get() == StashMover.SuicideMode.COMMAND) {
               this.runSuicideCommand();
               this.moverState = StashMover.MoverState.DEAD_WAIT;
               this.cooldown = 40;
            } else {
               this.moverState = StashMover.MoverState.SUICIDE_LAVA;
            }
         }
      }
   }

   private void dualSuicideLava() {
      if (this.mc.player.isDeadOrDying()) {
         this.moverState = StashMover.MoverState.DEAD_WAIT;
      } else {
         if (this.cachedLava == null || this.tick - this.lavaScanTick > 200L) {
            this.lavaScanTick = this.tick;
            this.cachedLava = this.findNearestLava(this.mc.player.blockPosition(), this.lavaRadius.get());
            if (this.cachedLava == null) {
               this.warning("附近没有找到岩浆，改用指令自杀");
               this.releaseForward();
               this.runSuicideCommand();
               this.moverState = StashMover.MoverState.DEAD_WAIT;
               this.cooldown = 40;
               return;
            }
         }

         double distSq = this.mc.player.blockPosition().distSqr(this.cachedLava);
         if (distSq <= 16.0) {
            this.faceBlock(this.cachedLava);
            this.forwardHeld = true;
            this.mc.options.keyUp.setDown(true);
         } else {
            if (!PathManagers.get().isPathing()) {
               PathManagers.get().moveTo(this.cachedLava, true);
            }
         }
      }
   }

   private void dualDeadWait() {
      if (this.mc.player.isDeadOrDying()) {
         this.mc.player.respawn();
         this.releaseForward();
         this.pearlConfirmedTick = 0L;
         this.pearlConfirmStreak = 0;
         this.pearlConfirmRetries = 0;
         this.lastPearlThrowTick = 0L;
         this.clearPathTarget();
         this.moverState = StashMover.MoverState.LOOT;
         this.cooldown = 40;
         this.debugMsg("[双号][重生] 已重生，等区块加载后继续取货");
      }
   }

   private void dualRefill() {
      BlockPos chestPos = this.targetChest.get();
      if (chestPos.equals(BlockPos.ZERO)) {
         this.enterStuck("单箱子模式请先设置目标箱子位置");
      } else if (!(this.mc.level.getBlockState(chestPos).getBlock() instanceof ChestBlock)) {
         this.enterStuck("目标箱子不存在");
      } else if (!this.containerOpen()) {
         if (this.goOpenChest(chestPos)) {
            ;
         }
      } else if (!this.containerEmpty()) {
         this.closeScreen();
         this.info("箱子有物品了，继续搬运");
         this.moverState = StashMover.MoverState.LOOT;
      } else if ((this.tick - this.refillStartTick) / 20L >= this.waitTimeout.get().intValue()) {
         this.closeScreen();
         if (this.inventoryEmpty()) {
            this.info("背包已空，关闭模块");
            this.toggle();
         } else {
            this.finalTrip = true;
            this.moverState = StashMover.MoverState.SEND;
         }
      } else {
         this.progress();
         this.closeScreen();
         this.cooldown = 20;
      }
   }

   private void tickStuck() {
      if (this.tick >= this.nextAlarmTick) {
         this.warning("自动搬运卡住：" + this.stuckReason + "（已暂停，等手动处理）");
         this.nextAlarmTick = this.tick + 200L;
      }
   }

   private void tickTrioMover() {
      if (this.trioZone == StashMoveLogic.Zone.UNKNOWN) {
         double near = this.nearestZoneDistanceXZ();
         if (near == Double.MAX_VALUE) {
            this.enterStuck("请先设置「待搬运箱位置」与「存储箱位置」");
            return;
         }

         int limit = this.startMaxDistance.get();
         if (near > limit) {
            this.enterStuck("离两个区都太远（最近 " + Math.round(near) + " 格，上限 " + limit + " 格），请先走到 2 号点或 3 号点再开模块");
            return;
         }

         this.trioZone = this.initialZone();
         if (this.trioZone == StashMoveLogic.Zone.UNKNOWN) {
            this.enterStuck("请先设置「待搬运箱位置」与「存储箱位置」");
            return;
         }

         if (this.debug.get()) {
            this.info("【搬运】判定在" + this.zoneName() + "（离最近区锚点 " + Math.round(near) + " 格），本区珍珠箱" + (this.zonePearlChest().equals(BlockPos.ZERO) ? "未配置" : "已配置"));
         }

         this.trioState = StashMover.TrioState.SETTLE;
         this.lastProgressTick = this.tick;
         this.cooldown = 6;
      }

      if (this.trioState != StashMover.TrioState.STUCK && this.tick - this.lastProgressTick > 2400L) {
         this.enterStuck("长时间没有进展（2 分钟无有效动作）");
      } else {
         this.trioHeartbeat();
         if ((this.trioState == StashMover.TrioState.LOOT || this.trioState == StashMover.TrioState.UNLOAD) && this.tick >= this.nextPearlCheckTick) {
            this.nextPearlCheckTick = this.tick + 100L;
            if (!this.ownPearlInColumn(this.trioTrapdoor().below(1))) {
               this.closeScreen();
               this.releaseMovementKeys();
               this.info("检测到本区珍珠消失（可能踩到气泡柱），重新投掷");
               this.setThrowSub(0, "珍珠没了");
               this.throwRetries = 0;
               this.setTrioState(StashMover.TrioState.THROW, "本区珍珠消失了");
               return;
            }
         }

         if ((this.trioState == StashMover.TrioState.LOOT || this.trioState == StashMover.TrioState.UNLOAD)
            && this.lastPos != null
            && StashMoveLogic.teleportJumped(this.lastPos.x, this.lastPos.z, this.mc.player.getX(), this.mc.player.getZ(), 32.0)) {
            this.enterStuck("检测到意外传送（可能踩到气泡柱），请手动检查");
         } else {
            switch (this.trioState) {
               case ARRIVE_WAIT:
                  this.trioArriveWait();
                  break;
               case SETTLE:
                  this.trioSettle();
                  break;
               case RESTOCK:
                  this.trioRestock();
                  break;
               case THROW:
                  this.trioThrow();
                  break;
               case LOOT:
                  this.trioLoot();
                  break;
               case ENDER_PUT:
                  this.trioEnderPut();
                  break;
               case UNLOAD:
                  this.trioUnload();
                  break;
               case ENDER_TAKE:
                  this.trioEnderTake();
                  break;
               case SEND:
                  this.trioSend();
                  break;
               case WAIT_TELEPORT:
                  this.trioWaitTeleport();
                  break;
               case STUCK:
                  this.tickStuck();
                  break;
               case REFILL:
                  this.trioRefill();
            }
         }
      }
   }

   private void trioArriveWait() {
      this.releaseMovementKeys();
      if (PathManagers.get().isPathing()) {
         PathManagers.get().stop();
      }

      long waited = this.tick - this.arriveWaitStart;
      if (this.debug.get() && waited % 20L == 0L) {
         this.info("【三号】等待加载 " + waited / 20L + "/2 秒");
      }

      if (waited >= 40L) {
         this.setTrioState(StashMover.TrioState.SETTLE, "等待结束，开始脱离");
         this.cooldown = 6;
      }
   }

   private void trioLoot() {
      if (this.inventoryFull()) {
         if (!this.tryEnterEnderPut(() -> this.setTrioState(StashMover.TrioState.ENDER_PUT, "背包满，先存末影箱"))) {
            this.closeScreen();
            this.debugMsg("[取货] 背包已满，结束取货");
            this.setTrioState(StashMover.TrioState.SEND, "背包已满，取货结束");
         }
      } else if (this.containerOpen()) {
         StashMoveLogic.TakeOutcome outcome = this.takeFromContainer();
         if (outcome != StashMoveLogic.TakeOutcome.TAKEN) {
            this.closeScreen();
            if (outcome == StashMoveLogic.TakeOutcome.NO_MATCH) {
               this.skipChest(this.openChest);
               this.openChest = null;
               this.trapdoorClickAttempts = 0;
               this.cooldown = 6;
            } else if (this.mode.get() == StashMover.Mode.TRIO
               && this.sourceChestMode.get() == StashMover.ChestMode.SINGLE
               && this.waitForFill.get()
               && this.openChest.equals(this.sourceTarget.get())) {
               this.closeScreen();
               this.refillStartTick = this.tick;
               this.blacklist.remove(this.openChest);
               this.openChest = null;
               this.info("待搬运箱已空，等待刷新…");
               this.setTrioState(StashMover.TrioState.REFILL, "待搬运箱已空，等待刷新");
            } else {
               this.debugMsg("[取货] 这个箱子取完了，拉黑并找下一个");
               this.blacklistChest(this.openChest);
               this.openChest = null;
               this.trapdoorClickAttempts = 0;
               this.cooldown = 6;
            }
         }
      } else {
         BlockPos chest = this.nextLootChest();
         if (chest == null) {
            if (this.filteredCount() > 0) {
               this.warnFiltered();
               this.progress();
            } else if (this.mode.get() == StashMover.Mode.TRIO
               && this.sourceChestMode.get() == StashMover.ChestMode.SINGLE
               && this.waitForFill.get()
               && !this.sourceTarget.get().equals(BlockPos.ZERO)) {
               this.refillStartTick = this.tick;
               this.blacklist.remove(this.sourceTarget.get());
               this.info("待搬运箱已空，等待刷新…");
               this.setTrioState(StashMover.TrioState.REFILL, "待搬运箱已空，等待刷新");
            } else {
               this.enterStuck("待搬运箱区已搬空（没有可搬的箱子了）");
            }
         } else if (this.goOpenChest(chest)) {
            ;
         }
      }
   }

   private void trioUnload() {
      BlockPos store = this.trioStoreChest.get();
      if (store.equals(BlockPos.ZERO)) {
         this.enterStuck("三号模式请先设置存储箱位置");
      } else if (!this.containerOpen()) {
         if (!this.hasItemsToUnload()) {
            this.finishTrioUnload();
         } else if (!(this.mc.level.getBlockState(store).getBlock() instanceof ChestBlock)) {
            this.enterStuck("存储箱不存在");
         } else if (this.goOpenChest(store)) {
            ;
         }
      } else if (this.containerIsFull()) {
         if (!this.waitStorageDrain(store)) {
            this.storageFullWaitStart = 0L;
            this.closeScreen();
            this.enterStuck("存储箱超过 180 秒仍满，请检查漏斗");
         }
      } else {
         this.storageFullWaitStart = 0L;
         if (this.oneTickTransfer.get()) {
            if (!this.unloadAllInOneTick()) {
               this.closeScreen();
               this.finishTrioUnload();
            }
         } else {
            int slot = this.findInventorySlotToUnload();
            if (slot < 0) {
               this.closeScreen();
               this.finishTrioUnload();
            } else {
               this.unloadedSomething = true;
               this.clickSlot(slot, ContainerInput.QUICK_MOVE);
               this.cooldown = Math.max(1, this.clickDelay.get());
               this.progress();
            }
         }
      }
   }

   private void trioEnderPut() {
      if (!this.enderPutTick()) {
         this.setTrioState(StashMover.TrioState.LOOT, "末影箱存货完成，继续取货");
         this.cooldown = 6;
      }
   }

   private void trioEnderTake() {
      if (!this.enderTakeTick()) {
         this.setTrioState(StashMover.TrioState.UNLOAD, "末影箱取货完成，继续卸货");
         this.cooldown = 6;
      }
   }

   private void trioRefill() {
      BlockPos chestPos = this.sourceTarget.get();
      if (chestPos.equals(BlockPos.ZERO)) {
         this.enterStuck("单箱子模式请先设置待搬运箱位置");
      } else if (!(this.mc.level.getBlockState(chestPos).getBlock() instanceof ChestBlock)) {
         this.enterStuck("待搬运箱不存在");
      } else if (!this.containerOpen()) {
         if (this.goOpenChest(chestPos)) {
            ;
         }
      } else if (!this.containerEmpty()) {
         this.closeScreen();
         this.blacklist.remove(chestPos);
         this.info("箱子有物品了，继续搬运");
         this.setTrioState(StashMover.TrioState.LOOT, "待搬运箱已刷新，继续取货");
      } else if ((this.tick - this.refillStartTick) / 20L >= this.waitTimeout.get().intValue()) {
         this.closeScreen();
         if (this.inventoryEmpty()) {
            this.info("背包已空，关闭模块");
            this.toggle();
         } else {
            this.setTrioState(StashMover.TrioState.SEND, "等待超时，先送已有的货");
         }
      } else {
         this.progress();
         this.closeScreen();
         this.cooldown = 20;
      }
   }

   private void finishTrioUnload() {
      if (!this.tryEnterEnderTake(() -> this.setTrioState(StashMover.TrioState.ENDER_TAKE, "存货完成，去末影箱取货"))) {
         if (this.unloadedSomething) {
            StashStats.get().addTrip();
         }

         this.unloadedSomething = false;
         this.info("本趟卸货完成：本次共 " + StashStats.get().displayText());
         if (this.enderPutDone && !this.enderTakeDone) {
            this.warning("本趟末影箱里的货没取出来（存储区附近没找到末影箱？可填「存储箱区末影箱位置」坐标指定），会留到下一趟");
         }

         this.resetEnderTrip();
         this.invalidateEnderCache();
         this.setTrioState(StashMover.TrioState.SEND, "存货完成");
      }
   }

   private void trioRestock() {
      BlockPos chestPos = this.zonePearlChest();
      if (chestPos != null && !chestPos.equals(BlockPos.ZERO)) {
         int have = this.countPearls();
         int target = Math.max(this.restockTarget.get(), this.restockThreshold.get());
         int need = StashPearlLogic.missingToTarget(have, this.restockThreshold.get(), target);
         if (need == 0 && this.restockPhase == 0) {
            this.debugMsg("【搬运】珍珠 " + have + " 颗已够（阈值 " + this.restockThreshold.get() + "），不用补");
            this.setTrioState(StashMover.TrioState.THROW, "珍珠数量已够");
            this.cooldown = 10;
         } else {
            double distSq = this.mc.player.blockPosition().distSqr(chestPos);
            if (!this.containerOpen()) {
               if (this.restockPhase != 0) {
                  this.warning("补货途中界面被关掉了，重置补货步骤（若少了珍珠请检查）");
                  this.restockPhase = 0;
                  this.restockPutbackTries = 0;
               }

               if (this.mc.screen != null) {
                  this.closeScreen();
                  this.cooldown = 5;
               } else if (!this.goOpenChest(chestPos)) {
                  if (this.debug.get() && this.tick % 40L == 0L) {
                     this.info("【搬运】走近珍珠箱（" + String.format(Locale.ROOT, "%.0f", Math.sqrt(distSq)) + " 格外）");
                  }
               }
            } else {
               switch (this.restockPhase) {
                  case 0:
                     this.restockStepsLeft = need;
                     this.restockChestSlot = this.findPearlSlotInContainer();
                     this.restockInvSlot = this.findPearlSlotInInventory();
                     this.debugMsg("【搬运】开始补货：差 " + need + " 颗，箱内槽位=" + this.restockChestSlot + " 背包槽位=" + this.restockInvSlot);
                     if (this.restockChestSlot < 0) {
                        AbstractContainerMenu handler = this.containerHandler();
                        this.debugMsg(
                           "【搬运】界面="
                              + (handler == null ? "null" : handler.getClass().getSimpleName())
                              + " 槽位="
                              + (handler == null ? 0 : handler.slots.size())
                              + " 找到珍珠槽位="
                              + this.restockChestSlot
                        );
                        this.closeScreen();
                        this.restockStepsLeft = 0;
                        if (this.restockRetries < 2) {
                           this.restockRetries++;
                           this.debugMsg("珍珠箱里没读到珍珠，第 " + this.restockRetries + " 次重开确认");
                           this.cooldown = 20;
                           return;
                        }

                        this.restockRetries = 0;
                        if (have > 0) {
                           this.info("珍珠箱里没有珍珠了，先用剩余 " + have + " 颗");
                           this.setTrioState(StashMover.TrioState.THROW, "珍珠箱空了，用剩余珍珠");
                           this.cooldown = 10;
                        } else {
                           this.enterStuck("珍珠箱里没有珍珠");
                        }

                        return;
                     }

                     this.restockRetries = 0;
                     if (this.restockInvSlot < 0) {
                        this.restockInvSlot = this.findEmptyInventorySlot();
                     }

                     if (this.restockInvSlot < 0) {
                        this.closeScreen();
                        this.enterStuck("背包没有空位放珍珠");
                        return;
                     }

                     this.clickSlot(this.restockChestSlot, ContainerInput.PICKUP);
                     this.restockPhase = 1;
                     this.restockPutbackTries = 0;
                     this.cooldown = Math.max(1, this.clickDelay.get());
                     this.progress();
                     break;
                  case 1:
                     if (this.restockStepsLeft > 0 && this.cursorPearlCount() > 0) {
                        this.clickSlot(this.restockInvSlot, ContainerInput.PICKUP, 1);
                        this.restockStepsLeft--;
                        this.cooldown = Math.max(1, this.clickDelay.get());
                        this.progress();
                        return;
                     }

                     this.restockPhase = 2;
                     this.cooldown = 2;
                     break;
                  case 2:
                     if (this.cursorEmpty()) {
                        this.restockPhase = 3;
                        this.cooldown = 2;
                        return;
                     }

                     int putback = this.putbackSlot();
                     if (putback >= 0) {
                        this.clickSlot(putback, ContainerInput.PICKUP);
                     }

                     this.restockPutbackTries++;
                     this.cooldown = Math.max(1, this.clickDelay.get());
                     this.progress();
                     if (this.restockPutbackTries > 4) {
                        this.warning("珍珠放不回箱子，改塞进背包空格");
                        int inv = this.findEmptyInventorySlot();
                        if (inv >= 0) {
                           this.clickSlot(inv, ContainerInput.PICKUP);
                        }
                     }
                     break;
                  case 3:
                     if (!this.cursorEmpty()) {
                        this.restockPhase = 2;
                        this.cooldown = 2;
                        return;
                     }

                     this.closeScreen();
                     this.restockPhase = 0;
                     this.restockPutbackTries = 0;
                     this.debugMsg("【搬运】补货完成，现在有 " + this.countPearls() + " 颗");
                     this.setTrioState(StashMover.TrioState.THROW, "补货完成");
                     this.cooldown = 10;
               }
            }
         }
      } else {
         this.enterStuck("请设置" + this.zoneName() + "的珍珠箱位置（或「通用珍珠箱」）");
      }
   }

   private String zoneName() {
      return this.trioZone == StashMoveLogic.Zone.SOURCE ? "待搬运箱区" : (this.trioZone == StashMoveLogic.Zone.STORE ? "存储箱区" : "未知区域");
   }

   private BlockPos zonePearlChest() {
      BlockPos own = this.trioZone == StashMoveLogic.Zone.SOURCE ? this.sourcePearlChest.get() : this.storePearlChest.get();
      BlockPos common = this.trioPearlChest.get();
      boolean ownSet = own != null && !own.equals(BlockPos.ZERO);
      boolean commonSet = common != null && !common.equals(BlockPos.ZERO);

      return switch (StashMoveLogic.pickPearlChestSlot(ownSet, commonSet)) {
         case 0 -> own;
         case 1 -> common;
         default -> BlockPos.ZERO;
      };
   }

   private BlockPos trioTrapdoor() {
      return this.trioZone == StashMoveLogic.Zone.SOURCE ? this.sourceTrapdoor.get() : this.storeTrapdoor.get();
   }

   private void turnTo(float yaw, float pitch) {
      if (this.mc.player != null) {
         this.mc.player.setYRot(yaw);
         this.mc.player.setXRot(pitch);
      }
   }

   private void lookAt(Vec3 target) {
      if (this.mc.player != null) {
         float[] yp = FacingLogic.yawPitchTo(target.x, target.y, target.z, this.mc.player.getX(), this.mc.player.getEyePosition().y, this.mc.player.getZ());
         this.turnTo(yp[0], yp[1]);
      }
   }

   private float pitchTo(Vec3 target) {
      return FacingLogic.yawPitchTo(target.x, target.y, target.z, this.mc.player.getX(), this.mc.player.getEyePosition().y, this.mc.player.getZ())[1];
   }

   private Vec3 columnAimPoint(BlockPos water) {
      if (this.mc.level == null) {
         return Vec3.atCenterOf(water);
      }

      BlockPos p = water;

      for (int i = 0; i < 64; i++) {
         BlockState st = this.mc.level.getBlockState(p);
         boolean waterLike = !st.getFluidState().isEmpty() || st.is(Blocks.BUBBLE_COLUMN);
         if (!waterLike) {
            break;
         }

         p = p.below();
      }

      return Vec3.atCenterOf(p);
   }

   private void realClick(BlockPos pos) {
      if (pos != null) {
         this.lookAt(Vec3.atCenterOf(pos));
         this.afterMoveAction = () -> {
            if (this.mc.player != null && this.mc.gameMode != null) {
               BlockPos partner = this.chestPartner(pos);
               if (this.mc.player.pick(this.openReach.get() + 1.5, 1.0F, false) instanceof BlockHitResult hit && isSameChest(hit.getBlockPos(), pos, partner)) {
                  this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit);
               } else if (this.mc.hitResult instanceof BlockHitResult hit && isSameChest(hit.getBlockPos(), pos, partner)) {
                  this.mc.gameMode.useItemOn(this.mc.player, InteractionHand.MAIN_HAND, hit);
               } else {
                  BlockClicker.clickBlockNoRotate(pos, InteractionHand.MAIN_HAND);
               }
            }
         };
      }
   }

   private static boolean isSameChest(BlockPos hit, BlockPos target, BlockPos partner) {
      return hit != null && (hit.equals(target) || partner != null && hit.equals(partner));
   }

   private BlockPos chestPartner(BlockPos pos) {
      if (pos != null && this.mc.level != null) {
         BlockState state = this.mc.level.getBlockState(pos);
         if (!(state.getBlock() instanceof ChestBlock)) {
            return null;
         }

         ChestType type = state.getValue(ChestBlock.TYPE);
         if (type == ChestType.SINGLE) {
            return null;
         }

         Direction facing = state.getValue(ChestBlock.FACING);
         int[] off = StashMoveLogic.chestOtherHalfOffset(type == ChestType.LEFT, facing.getStepX(), facing.getStepZ());
         return pos.offset(off[0], 0, off[1]);
      } else {
         return null;
      }
   }

   private boolean isStoreSideChest(BlockPos pos) {
      return pos == null ? false : StashMoveLogic.isProtectedChest(pos.getX(), pos.getY(), pos.getZ(), this.protectedChestAnchors());
   }

   private List<int[]> protectedChestAnchors() {
      List<int[]> out = new ArrayList<>(12);
      this.addProtectedAnchor(out, this.storeChest.get());
      this.addProtectedAnchor(out, this.pearlChest.get());
      this.addProtectedAnchor(out, this.trioStoreChest.get());
      this.addProtectedAnchor(out, this.trioPearlChest.get());
      this.addProtectedAnchor(out, this.sourcePearlChest.get());
      this.addProtectedAnchor(out, this.storePearlChest.get());
      return out;
   }

   private void addProtectedAnchor(List<int[]> out, BlockPos anchor) {
      if (anchor != null && !anchor.equals(BlockPos.ZERO)) {
         out.add(new int[]{anchor.getX(), anchor.getY(), anchor.getZ()});
         BlockPos partner = this.chestPartner(anchor);
         if (partner != null) {
            out.add(new int[]{partner.getX(), partner.getY(), partner.getZ()});
         }
      }
   }

   @EventHandler
   private void onMovementPost(Post event) {
      if (this.afterMoveAction != null) {
         Runnable action = this.afterMoveAction;
         this.afterMoveAction = null;
         action.run();
      }
   }

   private void faceColumn() {
      this.faceColumnAt(this.trioTrapdoor());
   }

   private void faceColumnAt(BlockPos td) {
      if (this.mc.player != null) {
         if (td != null && !td.equals(BlockPos.ZERO)) {
            this.lookAt(Vec3.atCenterOf(td.below(1)));
         }
      }
   }

   private void trioSettle() {
      BlockPos stand = this.trioTrapdoor();
      if (stand != null && !stand.equals(BlockPos.ZERO)) {
         this.faceColumn();
         Vec3 t = Vec3.atCenterOf(stand);
         double dist = Math.hypot(t.x - this.mc.player.getX(), t.z - this.mc.player.getZ());
         if (dist > 8.0) {
            this.setTrioState(StashMover.TrioState.RESTOCK, "离柱子 " + Math.round(dist) + " 格，先去补珍珠");
            this.cooldown = 10;
         } else {
            if (this.settlePosition(stand)) {
               this.debugMsg("[脱离] 已站到柱子旁");
               this.setTrioState(StashMover.TrioState.RESTOCK, "已站到柱子旁，本区珍珠箱" + (this.zonePearlChest().equals(BlockPos.ZERO) ? "未配置" : "已配置"));
               this.cooldown = 10;
            }
         }
      } else {
         this.enterStuck("请先设置" + this.zoneName() + "的活板门位置");
      }
   }

   private Direction signThrowSide(BlockPos trapdoor) {
      if (this.mc.level == null) {
         return null;
      }

      for (int dy = 1; dy <= 3; dy++) {
         Direction face = this.signFaceAt(trapdoor.above(dy));
         if (face != null) {
            return face;
         }
      }

      for (int dy = 1; dy <= 3; dy++) {
         BlockPos base = trapdoor.above(dy);

         for (Direction h : HORIZONTAL_DIRS) {
            Direction face = this.signFaceAt(base.relative(h));
            if (face != null) {
               return face;
            }
         }
      }

      return null;
   }

   private Direction signFaceAt(BlockPos p) {
      BlockState st = this.mc.level.getBlockState(p);
      if (st.getBlock() instanceof SignBlock sign) {
         Direction face = Direction.fromYRot(sign.getYRotationDegrees(st));
         return face.getAxis().isHorizontal() ? face : null;
      } else {
         return null;
      }
   }

   private Direction throwFrontSide(BlockPos trapdoor) {
      if (this.mc.level != null && trapdoor != null) {
         BlockState st = this.mc.level.getBlockState(trapdoor);
         boolean hasDoor = st.getBlock() instanceof TrapDoorBlock;
         StashMoveLogic.BoxSide sign = boxSideOf(this.signThrowSide(trapdoor));
         StashMoveLogic.BoxSide facing = hasDoor ? boxSideOf(st.getValue(TrapDoorBlock.FACING)) : StashMoveLogic.BoxSide.UNKNOWN;
         StashMoveLogic.BoxSide panel = hasDoor ? boxSideOf(this.openLidSide(trapdoor)) : StashMoveLogic.BoxSide.UNKNOWN;
         StashMoveLogic.BoxSide picked = StashMoveLogic.pickThrowSide(sign, facing, panel);
         String dump = (hasDoor ? "" : "[无活板门] ") + "告示牌=" + boxSideName(sign) + " 门FACING=" + boxSideName(facing) + " 门板=" + boxSideName(panel);
         if (!dump.equals(this.lastSideDump)) {
            this.lastSideDump = dump;
            if (picked == StashMoveLogic.BoxSide.UNKNOWN) {
               this.debugMsg("[朝向] " + dump + " → 读不出投掷侧（门开后会重试）");
            } else {
               this.debugMsg("[朝向] " + dump + " → 站 " + boxSideName(picked) + " 侧");
            }
         }

         return directionOf(picked);
      } else {
         return null;
      }
   }

   private static StashMoveLogic.BoxSide boxSideOf(Direction d) {
      if (d == null) {
         return StashMoveLogic.BoxSide.UNKNOWN;
      }

      return switch (d) {
         case EAST -> StashMoveLogic.BoxSide.EAST;
         case WEST -> StashMoveLogic.BoxSide.WEST;
         case SOUTH -> StashMoveLogic.BoxSide.SOUTH;
         case NORTH -> StashMoveLogic.BoxSide.NORTH;
         default -> StashMoveLogic.BoxSide.UNKNOWN;
      };
   }

   private static Direction directionOf(StashMoveLogic.BoxSide s) {
      if (s == null) {
         return null;
      }

      return switch (s) {
         case EAST -> Direction.EAST;
         case WEST -> Direction.WEST;
         case SOUTH -> Direction.SOUTH;
         case NORTH -> Direction.NORTH;
         default -> null;
      };
   }

   private static String boxSideName(StashMoveLogic.BoxSide s) {
      return s == null ? "?" : s.name();
   }

   private Direction openLidSide(BlockPos trapdoor) {
      BlockState st = this.mc.level.getBlockState(trapdoor);
      if (!(st.getBlock() instanceof TrapDoorBlock)) {
         return null;
      }

      if (!st.getValue(TrapDoorBlock.OPEN)) {
         return null;
      }

      VoxelShape shape = st.getCollisionShape(this.mc.level, trapdoor);
      if (shape.isEmpty()) {
         return null;
      }

      AABB b = shape.bounds();

      return switch (StashMoveLogic.thinPanelSide(b.minX, b.minZ, b.maxX, b.maxZ)) {
         case EAST -> Direction.EAST;
         case WEST -> Direction.WEST;
         case SOUTH -> Direction.SOUTH;
         case NORTH -> Direction.NORTH;
         default -> null;
      };
   }

   private BlockPos throwStandSpot(BlockPos trapdoor, StashMover.SettlePurpose purpose) {
      if (this.mc.level != null && this.mc.player != null) {
         BlockPos water = trapdoor.below(1);
         Direction front = this.throwFrontSide(trapdoor);
         if (front == null) {
            return purpose == StashMover.SettlePurpose.THROW ? null : this.pearlStandSpot(trapdoor);
         } else {
            BlockPos frontSpot = this.frontStandSpot(trapdoor, water, front);
            if (frontSpot != null) {
               return frontSpot;
            } else {
               return purpose == StashMover.SettlePurpose.THROW ? null : this.pearlStandSpot(trapdoor);
            }
         }
      } else {
         return null;
      }
   }

   private BlockPos frontStandSpot(BlockPos trapdoor, BlockPos water, Direction front) {
      for (int level = 0; level <= 1; level++) {
         BlockPos p = new BlockPos(trapdoor.getX() + front.getStepX(), trapdoor.getY() + level, trapdoor.getZ() + front.getStepZ());
         if (!p.equals(water) && this.isStandable(p)) {
            return p;
         }
      }

      return null;
   }

   private int stepToward(BlockPos target, int maxTicks) {
      return this.stepToward(target, maxTicks, null);
   }

   private int stepToward(BlockPos target, int maxTicks, BooleanSupplier arriveCheck) {
      if (target != null && this.mc.player != null) {
         Vec3 c = Vec3.atCenterOf(target);
         double dist = Math.hypot(c.x - this.mc.player.getX(), c.z - this.mc.player.getZ());
         boolean onTarget = arriveCheck == null || arriveCheck.getAsBoolean();
         if (StashMoveLogic.needsForwardNudge(dist, onTarget, 0.35)) {
            if (this.debug.get() && this.tick % 20L == 0L) {
               this.info("【搬运】距离到位但还没站正，继续微调（距格心 " + String.format(Locale.ROOT, "%.2f", dist) + " 格）");
            }
         } else if (dist <= 0.35) {
            this.releaseStepKeys();
            return 1;
         }

         if (!target.equals(this.stepTarget)) {
            this.stepTarget = target;
            this.stepTicks = 0;
            this.stepStuckTicks = 0;
            this.stepPhase = 0;
            this.stepLastX = this.mc.player.getX();
            this.stepLastZ = this.mc.player.getZ();
         }

         float yaw = (float)(Math.toDegrees(Math.atan2(c.z - this.mc.player.getZ(), c.x - this.mc.player.getX())) - 90.0);
         this.mc.player.setYRot(yaw);
         this.turnTo(yaw, this.mc.player.getXRot());
         boolean moved = !StashMoveLogic.isStalled(this.stepLastX, this.stepLastZ, this.mc.player.getX(), this.mc.player.getZ(), 0.02);
         this.stepLastX = this.mc.player.getX();
         this.stepLastZ = this.mc.player.getZ();
         this.stepStuckTicks = moved ? 0 : this.stepStuckTicks + 1;
         this.stepTicks++;
         if (this.stepStuckTicks >= 8) {
            this.mc.options.keyUp.setDown(false);
            this.forwardHeld = false;
            this.mc.options.keyJump.setDown(true);
            if (this.stepStuckTicks >= 16) {
               this.releaseStepKeys();
               return 2;
            } else {
               return 0;
            }
         } else {
            if (this.stepTicks > maxTicks) {
               this.releaseStepKeys();
               return 2;
            }

            boolean press;
            if (this.mc.player.isInWater()) {
               press = true;
               this.mc.options.keyJump.setDown(true);
            } else {
               this.stepPhase = (this.stepPhase + 1) % 4;
               press = this.stepPhase < 2;
               if (this.mc.options != null) {
                  this.mc.options.keyJump.setDown(false);
               }
            }

            this.mc.options.keyUp.setDown(press);
            this.forwardHeld = press;
            return 0;
         }
      } else {
         return 2;
      }
   }

   private void releaseStepKeys() {
      if (this.mc.options != null) {
         this.mc.options.keyUp.setDown(false);
         this.mc.options.keyJump.setDown(false);
      }

      this.forwardHeld = false;
      this.stepTarget = null;
      this.stepTicks = 0;
      this.stepStuckTicks = 0;
      this.stepPhase = 0;
   }

   private boolean settlePosition(BlockPos trapdoorPos) {
      return this.settlePosition(trapdoorPos, StashMover.SettlePurpose.ESCAPE);
   }

   private boolean settlePosition(BlockPos trapdoorPos, StashMover.SettlePurpose purpose) {
      if (this.mc.player == null) {
         return false;
      }

      BlockPos spot = this.throwStandSpot(trapdoorPos, purpose);
      if (spot == null) {
         this.dumpStandSpotFailure(trapdoorPos);
         if (purpose == StashMover.SettlePurpose.THROW) {
            this.debugMsg("【搬运】正前方站不了或读不出门板朝向，拒绝侧站投掷");
         } else {
            this.enterStuck("柱子周围找不到能站的实心格，请手动确认活板门坐标");
         }

         return false;
      } else {
         BlockPos feet = this.mc.player.blockPosition();
         boolean onOrInColumn = feet.equals(trapdoorPos) || feet.equals(trapdoorPos.above()) || this.mc.player.isInWater();
         if (onOrInColumn && !this.trapdoorIsOpenOrAbsent(trapdoorPos)) {
            this.debugMsg("【搬运】人在柱子里/门边上，先打开活板门");
            this.realClick(trapdoorPos);
            this.cooldown = 10;
            return false;
         }

         Vec3 t = Vec3.atCenterOf(trapdoorPos);
         double toTrapdoor = Math.hypot(t.x - this.mc.player.getX(), t.z - this.mc.player.getZ());
         if (toTrapdoor > 6.0) {
            this.walkToPrecise(spot);
            if (this.debug.get() && this.tick % 40L == 0L) {
               this.info("【搬运】距柱子 " + String.format(Locale.ROOT, "%.1f", toTrapdoor) + " 格，用寻路过去");
            }

            return false;
         } else {
            int r = this.stepToward(spot, 200, purpose == StashMover.SettlePurpose.THROW ? () -> this.standsOnFrontSide(trapdoorPos) : null);
            if (r == 1) {
               this.throwSafeSpot = this.mc.player.blockPosition();
               this.stepFailCount = 0;
               return true;
            }

            if (r == 2) {
               this.stepFailCount++;
               if (this.stepFailCount >= 5) {
                  this.stepFailCount = 0;
                  this.dumpStandSpotFailure(trapdoorPos);
                  this.enterStuck("走不到柱子旁（被挡住了？）");
               } else {
                  this.warnThrottled("走到柱子旁站位失败，重试中（第 " + this.stepFailCount + " 次）");
               }
            }

            return false;
         }
      }
   }

   private boolean standsOnFrontSide(BlockPos trapdoor) {
      if (this.mc.player == null) {
         return false;
      }

      Direction front = this.throwFrontSide(trapdoor);
      if (front == null) {
         return false;
      }

      double dx = this.mc.player.getX() - (trapdoor.getX() + 0.5);
      double dz = this.mc.player.getZ() - (trapdoor.getZ() + 0.5);
      return StashMoveLogic.onFrontSide(dx, dz, front.getStepX(), front.getStepZ(), 0.45);
   }

   private int sneakStepToEdge(BlockPos trapdoor, int maxTicks) {
      BlockPos water = trapdoor.below(1);
      if (!this.standsOnFrontSide(trapdoor)) {
         return 3;
      } else {
         this.sneakForThrow();
         Vec3 aim = this.columnAimPoint(water);
         float yaw = (float)(Math.toDegrees(Math.atan2(aim.z - this.mc.player.getZ(), aim.x - this.mc.player.getX())) - 90.0);
         this.mc.player.setYRot(yaw);
         this.turnTo(yaw, this.pitchTo(aim));
         if (this.mc.player.isInWater()) {
            this.mc.options.keyUp.setDown(false);
            this.forwardHeld = false;
            return 2;
         } else {
            this.edgeTicks++;
            boolean moved = !StashMoveLogic.isStalled(this.edgeLastX, this.edgeLastZ, this.mc.player.getX(), this.mc.player.getZ(), 0.02);
            this.edgeLastX = this.mc.player.getX();
            this.edgeLastZ = this.mc.player.getZ();
            double hd = Math.hypot(aim.x - this.mc.player.getX(), aim.z - this.mc.player.getZ());
            this.edgeStuckTicks = moved ? 0 : this.edgeStuckTicks + 1;
            this.edgeCentered = StashMoveLogic.nextCenterStreak(this.edgeCentered, moved, hd, 1.2);
            if (StashMoveLogic.readyToThrow(this.edgeCentered, 6)) {
               this.mc.options.keyUp.setDown(false);
               this.forwardHeld = false;
               this.edgeTicks = 0;
               this.edgeStuckTicks = 0;
               this.edgeCentered = 0;
               return 1;
            } else if (this.edgeTicks > maxTicks) {
               this.mc.options.keyUp.setDown(false);
               this.forwardHeld = false;
               this.edgeTicks = 0;
               this.edgeStuckTicks = 0;
               this.edgeCentered = 0;
               return hd < 1.3 ? 1 : 2;
            } else {
               this.edgePhase = (this.edgePhase + 1) % 4;
               boolean press = this.edgePhase < 2;
               this.mc.options.keyUp.setDown(press);
               this.forwardHeld = press;
               return 0;
            }
         }
      }
   }

   private void trioThrow() {
      BlockPos stand = this.trioTrapdoor();
      if (stand != null && !stand.equals(BlockPos.ZERO)) {
         StashMover.ThrowSeq r = this.tickThrowSequence(stand, this::finishTrioThrow);
         if (r == StashMover.ThrowSeq.NO_PEARL) {
            this.restockPhase = 0;
            this.setTrioState(StashMover.TrioState.RESTOCK, "没有末影珍珠了，先回珍珠箱补货");
         }
      } else {
         this.enterStuck("请先设置" + this.zoneName() + "的活板门位置");
      }
   }

   private StashMover.ThrowSeq tickThrowSequence(BlockPos stand, Runnable onSuccess) {
      BlockPos water = stand.below(1);
      if (this.throwSub != 4) {
         this.faceColumnAt(stand);
      }

      switch (this.throwSub) {
         case 0:
            if (this.ownPearlInColumn(water)) {
               this.debugMsg("[投掷] 气泡柱里已有自己的珍珠，跳过投掷");
               onSuccess.run();
               return StashMover.ThrowSeq.DONE;
            }

            this.throwRetries = 0;
            this.frontAlignTries = 0;
            this.frontWalkStart = 0L;
            this.setThrowSub(1, "柱里没珍珠，准备投一颗（先脱离气泡柱再开活板门）");
            break;
         case 1:
            if (this.settlePosition(stand)) {
               this.debugMsg("[投掷] 站位已确认");
               this.setThrowSub(2, "脱离完成，开始检查活板门");
               this.cooldown = 6;
            }
            break;
         case 2:
            if (this.trapdoorIsOpenOrAbsent(stand)) {
               if (this.trapdoorClickAttempts > 0) {
                  this.debugMsg("[活板门] 已确认打开（点了 " + this.trapdoorClickAttempts + " 次）");
               }

               this.trapdoorClickAttempts = 0;
               this.trapdoorRetreats = 0;
               if (!this.settlePosition(stand, StashMover.SettlePurpose.THROW)) {
                  if (this.frontWalkStart == 0L) {
                     this.frontWalkStart = this.tick;
                  } else if (this.tick - this.frontWalkStart > 240L) {
                     this.frontAlignTries++;
                     this.frontWalkStart = this.tick;
                     PathManagers.get().stop();
                     if (this.frontAlignTries > 3) {
                        Direction frontNow = this.throwFrontSide(stand);
                        this.enterStuck(
                           frontNow == null ? "活板门已开，但告示牌/朝向/门板三处都读不出投掷侧，拒绝投掷" : "投掷侧（" + frontNow.getSerializedName() + " 侧）那一格站不了，已重走 3 次；本模块只在正对面投掷，不会退到侧面"
                        );
                        return StashMover.ThrowSeq.FAILED;
                     }

                     this.warnThrottled("还没站到活板门正前方，重走（第 " + this.frontAlignTries + " 次）");
                  }

                  return StashMover.ThrowSeq.RUNNING;
               }

               this.frontAlignTries = 0;
               this.frontWalkStart = 0L;
               this.debugMsg("[投掷] 已站到活板门正前方");
               this.setThrowSub(3, "已站到正前方，潜行贴到边缘");
               this.edgeTicks = 0;
               this.edgeStuckTicks = 0;
               this.edgeCentered = 0;
               this.edgePhase = 0;
               this.edgeLastX = this.mc.player.getX();
               this.edgeLastZ = this.mc.player.getZ();
               this.cooldown = 6;
               return StashMover.ThrowSeq.RUNNING;
            }

            if (this.trapdoorClickAttempts >= 6) {
               if (this.trapdoorRetreats < 2) {
                  this.trapdoorRetreats++;
                  this.trapdoorClickAttempts = 0;
                  this.info("活板门连点 6 次没开，先退开重来（第 " + this.trapdoorRetreats + " 轮）");
                  this.backoffTicks = 25;
                  this.setThrowSub(1, "退开换角度重开活板门");
                  this.cooldown = 30;
                  return StashMover.ThrowSeq.RUNNING;
               }

               this.enterStuck(
                  "连续 "
                     + 6 * (this.trapdoorRetreats + 1)
                     + " 次都打不开活板门（眼睛距="
                     + String.format(Locale.ROOT, "%.2f", this.mc.player.getEyePosition().distanceTo(Vec3.atCenterOf(stand)))
                     + "，请手动确认活板门是否填对、有没有被方块挡住）"
               );
               return StashMover.ThrowSeq.FAILED;
            }

            if (!this.approachForOpen(stand)) {
               this.debugMsg("[活板门] 离得还远，先走近");
               return StashMover.ThrowSeq.RUNNING;
            }

            this.trapdoorClickAttempts++;
            this.debugMsg("[活板门] 关着 → 点击打开（第 " + this.trapdoorClickAttempts + " 次）");
            this.realClick(stand);
            this.cooldown = 14;
            break;
         case 3:
            int r = this.sneakStepToEdge(stand, 120);
            if (r == 1) {
               this.setThrowSub(4, "已到柱子边缘，低头投掷");
               this.cooldown = 6;
            } else if (r == 2) {
               this.debugMsg("[贴边] 踩进气泡柱了，先退开重来");
               this.setThrowSub(5, "贴边时踩进水里");
               this.cooldown = 6;
            } else if (r == 3) {
               this.debugMsg("[贴边] 人不在活板门正前方，退回重新站位");
               this.setThrowSub(2, "不在正前方，重新站位");
               this.cooldown = 6;
            }
            break;
         case 4:
            int slot = this.findPearlHotbarSlot();
            if (slot < 0) {
               int inv = this.findPearlIndexMainInventory();
               if (inv >= 0) {
                  InvUtils.move().from(inv).toHotbar(this.mc.player.getInventory().getSelectedSlot());
                  this.cooldown = 6;
                  return StashMover.ThrowSeq.RUNNING;
               }

               return StashMover.ThrowSeq.NO_PEARL;
            }

            this.sneakForThrow();
            this.pearlCountBefore = this.countPearls();
            this.debugMsg("[投掷] 按住 Shift 投出（快捷栏槽位 " + slot + "，现有珍珠 " + this.pearlCountBefore + "）");
            this.doThrowPearl(slot, this.columnAimPoint(water));
            this.backoffTicks = 80;
            this.setThrowSub(5, "已投出，准备后退");
            this.cooldown = 6;
            break;
         case 5:
            if (this.backOffToSafe(water)) {
               this.setThrowSub(6, "已退到安全距离");
               this.verifyStartTick = this.tick;
               this.cooldown = 6;
            }
            break;
         case 6:
            boolean thrown = this.countPearls() < this.pearlCountBefore;
            if (thrown) {
               this.lastPearlThrowTick = this.tick;
               boolean inColumn = this.ownPearlInColumn(water);
               if (inColumn) {
                  this.debugMsg("[校验] 投掷成功：珍珠数 " + this.pearlCountBefore + " → " + this.countPearls() + "，柱内也已检测到");
               } else {
                  this.warning("珍珠已投出（数量 " + this.pearlCountBefore + " → " + this.countPearls() + "），但柱内暂未检测到，若下趟回不来请检查落点");
               }

               onSuccess.run();
               return StashMover.ThrowSeq.DONE;
            }

            if (this.tick - this.verifyStartTick > 40L) {
               this.throwRetries++;
               if (this.throwRetries >= 3) {
                  this.enterStuck("投掷珍珠 3 次都没确认投出（珍珠数没变）");
               } else {
                  this.debugMsg("[校验] 珍珠数没变，第 " + this.throwRetries + " 次重投");
                  this.frontAlignTries = 0;
                  this.frontWalkStart = 0L;
                  this.setThrowSub(2, "校验失败，重开活板门重投");
                  this.cooldown = 6;
               }
            }
      }

      return StashMover.ThrowSeq.RUNNING;
   }

   private void finishTrioThrow() {
      this.releaseSneak();
      this.releaseForward();
      this.throwSub = 0;
      this.throwRetries = 0;
      this.trapdoorClickAttempts = 0;
      boolean toStore = this.trioZone == StashMoveLogic.Zone.STORE;
      this.setTrioState(toStore ? StashMover.TrioState.UNLOAD : StashMover.TrioState.LOOT, toStore ? "回程票已就位，开始存货" : "回程票已就位，开始取货");
      this.cooldown = 10;
      this.progress();
   }

   private boolean trapdoorIsOpenOrAbsent(BlockPos pos) {
      BlockState state = this.mc.level.getBlockState(pos);
      return !(state.getBlock() instanceof TrapDoorBlock) ? true : state.getValue(TrapDoorBlock.OPEN);
   }

   private boolean backOffToSafe(BlockPos water) {
      this.sneakForThrow();
      Vec3 center = Vec3.atCenterOf(water);
      double dist = Math.hypot(center.x - this.mc.player.getX(), center.z - this.mc.player.getZ());
      if (StashMoveLogic.needMoreBackoff(dist, 1.0)) {
         if (this.backoffTicks <= 0) {
            this.backoffTicks = 20;
            this.progress();
         }

         if (this.mc.player.isInWater()) {
            this.mc.options.keyJump.setDown(true);
         }

         return false;
      } else {
         if (this.mc.options != null) {
            this.mc.options.keyDown.setDown(false);
            this.mc.options.keyJump.setDown(false);
         }

         this.backoffTicks = 0;
         if (this.throwSafeSpot == null) {
            return true;
         }

         if (this.mc.player.blockPosition().distSqr(this.throwSafeSpot) <= 4.0) {
            return true;
         }

         if (!PathManagers.get().isPathing()) {
            PathManagers.get().moveToPrecise(this.throwSafeSpot);
         }

         return false;
      }
   }

   private void trioSend() {
      if (!this.ownPearlInColumn(this.trioTrapdoor().below(1))) {
         this.info("发私信前发现本区珍珠不在了，回去重投");
         this.setThrowSub(0, "珍珠不在了");
         this.throwRetries = 0;
         this.setTrioState(StashMover.TrioState.THROW, "发私信前发现珍珠没了");
      } else {
         String target = this.trioZone == StashMoveLogic.Zone.SOURCE ? this.peerStore.get().trim() : this.peerSource.get().trim();
         if (target.isEmpty()) {
            this.enterStuck(this.trioZone == StashMoveLogic.Zone.SOURCE ? "请填写 3号ID（存储箱端）" : "请填写 2号ID（待搬运箱端）");
         } else {
            this.debugMsg("[私信] 向 " + target + " 发「拉我」");
            this.sendPullRequest(target);
            this.teleportWaitStart = this.tick;
            this.setTrioState(StashMover.TrioState.WAIT_TELEPORT, "已发拉我，等待被拉走");
         }
      }
   }

   private void trioWaitTeleport() {
      Vec3 now = this.mc.player.position();
      if (this.lastPos != null && StashMoveLogic.teleportJumped(this.lastPos.x, this.lastPos.z, now.x, now.z, 32.0)) {
         this.trioZone = this.trioZone == StashMoveLogic.Zone.SOURCE ? StashMoveLogic.Zone.STORE : StashMoveLogic.Zone.SOURCE;
         this.blacklist.clear();
         this.chestApproachCache.clear();
         this.chestNoSpot.clear();
         this.chestFailedSpots.clear();
         this.storageFullWaitStart = 0L;
         this.skippedUntil.clear();
         this.chestQueue.clear();
         this.queueIndex = 0;
         this.throwSub = 0;
         this.throwRetries = 0;
         this.trapdoorClickAttempts = 0;
         this.throwSafeSpot = null;
         this.arriveWaitStart = this.tick;
         this.setTrioState(StashMover.TrioState.ARRIVE_WAIT, "已到达" + this.zoneName());
         this.releaseMovementKeys();
         PathManagers.get().stop();
         this.info("已到达" + this.zoneName() + "，等 2 秒让区块加载");
         this.progress();
      } else {
         if (this.tick - this.teleportWaitStart > 300L) {
            if (this.resendCount < 3) {
               int next = this.resendCount + 1;
               String target = this.trioZone == StashMoveLogic.Zone.SOURCE ? this.peerStore.get().trim() : this.peerSource.get().trim();
               this.sendPullRequest(target);
               this.resendCount = next;
               this.debugMsg("等待被拉走超时，重发第 " + this.resendCount + " 次");
               this.teleportWaitStart = this.tick;
            } else {
               this.enterStuck("等待被拉走超时（已重发 3 次）");
            }
         }
      }
   }

   private double nearestZoneDistanceXZ() {
      if (this.mc.player == null) {
         return Double.MAX_VALUE;
      }

      BlockPos s = this.sourceTarget.get();
      BlockPos t = this.trioStoreChest.get();
      boolean hasS = s != null && !s.equals(BlockPos.ZERO);
      boolean hasT = t != null && !t.equals(BlockPos.ZERO);
      return StashMoveLogic.nearestZoneDistance(
         this.mc.player.getX(),
         this.mc.player.getZ(),
         hasS ? s.getX() + 0.5 : 0.0,
         hasS ? s.getZ() + 0.5 : 0.0,
         hasS,
         hasT ? t.getX() + 0.5 : 0.0,
         hasT ? t.getZ() + 0.5 : 0.0,
         hasT
      );
   }

   private StashMoveLogic.Zone initialZone() {
      BlockPos source = this.sourceTarget.get();
      BlockPos store = this.trioStoreChest.get();
      double sx = source.equals(BlockPos.ZERO) ? Double.NaN : source.getX();
      double sz = source.equals(BlockPos.ZERO) ? Double.NaN : source.getZ();
      double tx = store.equals(BlockPos.ZERO) ? Double.NaN : store.getX();
      double tz = store.equals(BlockPos.ZERO) ? Double.NaN : store.getZ();
      return StashMoveLogic.nearerZone(this.mc.player.getX(), this.mc.player.getZ(), sx, sz, tx, tz);
   }

   private boolean nearPullPoint(BlockPos pos) {
      BlockPos p = this.mc.player.blockPosition();
      return StashPearlLogic.nearPearlPoint(p.getX() - pos.getX(), p.getY() - pos.getY(), p.getZ() - pos.getZ(), 2.5, 2.5);
   }

   private void pathToPullTarget(BlockPos pos) {
      PathManagers.get().setAllowBreak(!this.pullerNoDig.get());
      PathManagers.get().moveToNear(pos, 2);
   }

   private void tickPuller() {
      if (this.pullActive && this.pullPos != null) {
         if (this.pullPhase == 0) {
            if (this.tick - this.pullStartTick > this.pathTimeout.get().intValue()) {
               this.warning("拉珍珠赶路超时，已放弃");
               this.resetPull();
            } else if (!this.nearPullPoint(this.pullPos)) {
               if (!PathManagers.get().isPathing()) {
                  this.pathToPullTarget(this.pullPos);
               }
            } else {
               boolean isTrapdoor = this.mc.level.getBlockState(this.pullPos).getBlock() instanceof TrapDoorBlock;
               if (!this.pullClickSent) {
                  this.pullClickSent = true;
                  this.pullClickAttempts = 1;
                  this.pullTrapdoorWasOpen = isTrapdoor && this.trapdoorIsOpenOrAbsent(this.pullPos);
                  this.pullClickStartTick = this.tick;
                  this.realClick(this.pullPos);
               } else {
                  boolean flipped = isTrapdoor && this.trapdoorIsOpenOrAbsent(this.pullPos) != this.pullTrapdoorWasOpen;
                  if (flipped) {
                     this.finishPullClick();
                  } else if (this.tick - this.pullClickStartTick > 10L) {
                     if (this.pullClickAttempts < 3) {
                        this.pullClickAttempts++;
                        this.pullTrapdoorWasOpen = isTrapdoor && this.trapdoorIsOpenOrAbsent(this.pullPos);
                        this.pullClickStartTick = this.tick;
                        this.debugMsg("[拉珍珠] 活板门没翻转，重试第 " + (this.pullClickAttempts - 1) + " 次");
                        this.realClick(this.pullPos);
                     } else {
                        this.finishPullClick();
                     }
                  }
               }
            }
         } else if (!this.returnToStart.get() || this.pullStartPos == null) {
            this.resetPull();
         } else if (this.nearPullPoint(this.pullStartPos)) {
            this.resetPull();
         } else if (this.tick - this.pullReturnStart > this.pathTimeout.get().intValue()) {
            this.resetPull();
         } else {
            if (!PathManagers.get().isPathing()) {
               this.pathToPullTarget(this.pullStartPos);
            }
         }
      }
   }

   private void finishPullClick() {
      String ack = this.pullN >= 0 ? this.ackKeyword.get() + this.pullN : this.ackKeyword.get();
      this.sendPrivate(this.pullRequester, ack);
      this.info("已拉 " + this.pullRequester + " 的珍珠");
      this.pullPhase = 1;
      this.pullReturnStart = this.tick;
   }

   private void resetPull() {
      this.pullActive = false;
      this.pullPos = null;
      this.pullRequester = null;
      this.pullN = -1;
      this.pullPhase = 0;
      this.pullClickSent = false;
      this.pullClickAttempts = 0;
      this.lastPullEndTick = this.tick;
      PathManagers.get().setAllowBreak(true);
   }

   @EventHandler
   private void onReceiveMessage(ReceiveMessageEvent event) {
      if (this.mc.player != null && this.mc.level != null) {
         Pattern pattern = PeerMessageLogic.compileRegex(this.customRegex.get() ? this.regex.get() : "^\ud83d\udce8\\s+([^➡]+?)\\s+➡\\s+(.+)$");
         PeerMessageLogic.Parsed parsed = PeerMessageLogic.parsePrivate(event.getMessage().getString(), pattern);
         if (parsed != null) {
            if (this.isPullerRole()) {
               this.handlePullRequest(parsed);
            }

            if (this.isMoverRole()) {
               this.handleAck(parsed);
            }
         }
      }
   }

   private void handlePullRequest(PeerMessageLogic.Parsed parsed) {
      PeerMessageLogic.Match req = PeerMessageLogic.matchRequestKeyword(parsed.content(), this.keyword.get());
      if (req.matched()) {
         String expected = this.mode.get() == StashMover.Mode.TRIO ? this.peerMover.get().trim() : "";
         List<String> white = this.pullWhitelist.get();
         boolean whiteFilled = white != null && !white.isEmpty();
         if (!PeerMessageLogic.pullGateOpen(this.mode.get() == StashMover.Mode.TRIO, !expected.isEmpty(), whiteFilled)) {
            this.warnThrottled(this.mode.get() == StashMover.Mode.TRIO ? "拉珍珠端未指定「1 号搬运端」，已忽略拉珍珠请求" : "双号拉珍珠端未填「拉珍珠白名单」，已拒绝所有拉珍珠请求");
         } else if (!PeerMessageLogic.requesterAllowed(parsed.sender(), expected, white)) {
            this.debugMsg("忽略不在白名单/非预期搭档的拉珍珠请求：" + parsed.sender());
         } else if (!PeerMessageLogic.pullCooldownElapsed(this.pullActive, this.tick, this.lastPullEndTick, this.pullCooldown.get())) {
            this.info(this.pullActive ? "当前已有珍珠在拉中，忽略 " + parsed.sender() + " 的请求" : "拉珍珠冷却中，忽略 " + parsed.sender() + " 的请求");
         } else {
            BlockPos point = this.resolvePearlPoint(parsed.sender());
            if (point == null) {
               this.sendPrivate(parsed.sender(), "没找到你的珍珠啊 " + parsed.sender());
            } else {
               double dist = Math.sqrt(this.mc.player.blockPosition().distSqr(point));
               if (this.distanceCheck.get() && dist > this.maxDistance.get().intValue()) {
                  this.sendPrivate(parsed.sender(), "我现在离你的珍珠太远，距离 " + (int)dist + " 格");
               } else {
                  this.pullActive = true;
                  this.pullPos = point;
                  this.pullRequester = parsed.sender();
                  this.pullN = req.number();
                  this.pullStartTick = this.tick;
                  this.pullPhase = 0;
                  this.pullClickSent = false;
                  this.pullClickAttempts = 0;
                  this.pullStartPos = this.mc.player.blockPosition();
                  this.info("收到 " + parsed.sender() + " 的拉珍珠请求，出发");
               }
            }
         }
      }
   }

   private void handleAck(PeerMessageLogic.Parsed parsed) {
      if (this.ackKeyword.get().isBlank() || parsed.content().contains(this.ackKeyword.get().trim())) {
         PeerMessageLogic.Match ack = PeerMessageLogic.matchKeyword(parsed.content(), this.ackKeyword.get());
         if (ack.matched()) {
            String expected = this.expectedPartnerId();
            if (!expected.isEmpty() && parsed.sender().equalsIgnoreCase(expected)) {
               if (PeerMessageLogic.ackAccepts(ack, this.expectedN)) {
                  this.ackReceived = true;
                  this.debugMsg("收到确认消息：" + parsed.sender());
               }
            }
         }
      }
   }

   private String expectedPartnerId() {
      if (this.mode.get() == StashMover.Mode.MOVER) {
         return this.targetPlayer.get().trim();
      } else if (this.mode.get() == StashMover.Mode.TRIO) {
         return this.trioZone == StashMoveLogic.Zone.SOURCE ? this.peerStore.get().trim() : this.peerSource.get().trim();
      } else {
         return "";
      }
   }

   private BlockPos resolvePearlPoint(String sender) {
      String key = sender.toLowerCase(Locale.ROOT);

      for (Entry<String, String> e : this.pearlPoints.get().entrySet()) {
         if (e.getKey().toLowerCase(Locale.ROOT).equals(key)) {
            int[] xyz = StashPearlLogic.parsePos(e.getValue());
            if (xyz != null) {
               return new BlockPos(xyz[0], xyz[1], xyz[2]);
            }
         }
      }

      if (!this.searchSigns.get()) {
         return null;
      }

      BlockPos found = this.scanSignFor(sender);
      if (found != null) {
         this.pearlPoints.get().put(sender, StashPearlLogic.formatPos(found.getX(), found.getY(), found.getZ()));
         this.info("已通过告示牌记录 " + sender + " 的珍珠点");
      }

      return found;
   }

   private BlockPos scanSignFor(String username) {
      if (this.mc.level == null) {
         return null;
      }

      String key = username.toLowerCase(Locale.ROOT);
      BlockPos center = this.mc.player.blockPosition();
      int r = this.signRadius.get();

      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            for (int dy = -4; dy <= 4; dy++) {
               BlockPos p = center.offset(dx, dy, dz);
               if (this.mc.level.getBlockEntity(p) instanceof SignBlockEntity sign) {
                  for (Component line : sign.getFrontText().getMessages(false)) {
                     if (line.getString().toLowerCase(Locale.ROOT).contains(key)) {
                        this.info("找到包含名字的告示牌");
                        return p.below();
                     }
                  }
               }
            }
         }
      }

      return null;
   }

   @EventHandler
   private void onInteractBlock(InteractBlockEvent event) {
      if (this.isPullerRole() && this.setupMode.get() && this.mc.level != null) {
         BlockPos pos = event.result.getBlockPos();
         if (this.mc.level.getBlockState(pos).getBlock() instanceof TrapDoorBlock) {
            event.setCancelled(true);
            String name = "新珍珠点" + this.pearlPoints.get().size();
            this.pearlPoints.get().put(name, StashPearlLogic.formatPos(pos.getX(), pos.getY(), pos.getZ()));
            this.info("已记录珍珠点「" + name + "」，请在设置里把它改成玩家 ID");
         }
      }
   }

   private void sendPullRequest(String target) {
      this.expectedN = ++this.pullCount;
      this.ackReceived = false;
      this.resendCount = 0;
      this.lastSendTick = this.tick;
      this.sendPrivate(target, PeerMessageLogic.buildRequest(this.keyword.get(), this.expectedN));
      this.debugMsg("已发送「" + this.keyword.get() + this.expectedN + "」给 " + target);
      this.progress();
   }

   private void progress() {
      this.lastProgressTick = this.tick;
   }

   private void sendPrivate(String target, String text) {
      if (target != null && !target.isBlank() && this.mc.player != null) {
         String body = this.chatCommand.get() == StashMover.ChatCommand.SLASH_M ? "m " + target + " " + text : "tell " + target + " " + text;
         this.mc.player.connection.sendCommand(body);
      }
   }

   private void runSuicideCommand() {
      String cmd = this.suicideCommand.get().trim();
      if (!cmd.isEmpty()) {
         if (cmd.startsWith("/")) {
            this.mc.player.connection.sendCommand(cmd.substring(1));
         } else {
            this.mc.player.connection.sendChat(cmd);
         }
      }
   }

   private void doThrowPearl(int hotbarSlot, Vec3 aim) {
      this.closeScreen();
      this.mc.player.getInventory().setSelectedSlot(hotbarSlot);
      double hd = Math.hypot(aim.x - this.mc.player.getX(), aim.z - this.mc.player.getZ());
      float[] yp;
      if (hd <= 0.5) {
         yp = new float[]{this.mc.player.getYRot(), 90.0F};
      } else {
         yp = FacingLogic.yawPitchTo(aim.x, aim.y, aim.z, this.mc.player.getX(), this.mc.player.getEyePosition().y, this.mc.player.getZ());
      }

      this.turnTo(yp[0], yp[1]);
      this.afterMoveAction = () -> {
         if (this.mc.player != null) {
            this.mc.gameMode.useItem(this.mc.player, InteractionHand.MAIN_HAND);
         }
      };
      this.cooldown = 3;
      this.progress();
   }

   private BlockPos pearlStandSpot(BlockPos trapdoorPos) {
      if (this.mc.level != null && trapdoorPos != null) {
         BlockPos playerPos = this.mc.player.blockPosition();
         BlockPos water = trapdoorPos.below(1);

         for (int r = 1; r <= 4; r++) {
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;

            for (int dx = -r; dx <= r; dx++) {
               for (int dz = -r; dz <= r; dz++) {
                  if (Math.max(Math.abs(dx), Math.abs(dz)) == r) {
                     for (int dy = -2; dy <= 3; dy++) {
                        BlockPos p = trapdoorPos.offset(dx, dy, dz);
                        if (!p.equals(trapdoorPos) && !p.equals(water) && this.isStandable(p)) {
                           double d = p.distSqr(playerPos);
                           if (d < bestD) {
                              bestD = d;
                              best = p;
                           }
                        }
                     }
                  }
               }
            }

            if (best != null) {
               this.zoneSafeSpot.put(this.trioZone, best);
               return best;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private boolean isStandable(BlockPos p) {
      if (!this.mc.level.getBlockState(p).getCollisionShape(this.mc.level, p).isEmpty()) {
         return false;
      }

      if (!this.mc.level.getBlockState(p.above()).getCollisionShape(this.mc.level, p.above()).isEmpty()) {
         return false;
      }

      BlockState below = this.mc.level.getBlockState(p.below());
      return below.getCollisionShape(this.mc.level, p.below()).isEmpty() ? false : below.getFluidState().isEmpty();
   }

   private void dumpStandSpotFailure(BlockPos trapdoorPos) {
      if (this.debug.get() && this.mc.level != null && this.mc.player != null) {
         BlockPos feet = this.mc.player.blockPosition();
         BlockPos water = trapdoorPos.below(1);
         Direction lid = this.openLidSide(trapdoorPos);
         Direction sign = this.signThrowSide(trapdoorPos);
         Direction front = this.throwFrontSide(trapdoorPos);
         this.debugMsg(
            "[脱困] 找不到可站格｜自身="
               + this.blockName(feet)
               + " 脚下="
               + this.blockName(feet.below())
               + " 水中="
               + this.mc.player.isInWater()
               + "｜活板门打开="
               + this.trapdoorIsOpenOrAbsent(trapdoorPos)
               + " 门板="
               + (lid == null ? "不可判" : lid.getSerializedName())
               + " 告示牌="
               + (sign == null ? "1~3 格内没找到" : sign.getSerializedName())
               + " 投掷侧="
               + (front == null ? "不可判" : front.getSerializedName())
               + " 水格="
               + this.blockName(water)
         );
      }
   }

   private String blockName(BlockPos p) {
      return this.mc.level == null ? "?" : BuiltInRegistries.BLOCK.getKey(this.mc.level.getBlockState(p).getBlock()).getPath();
   }

   private void sneakForThrow() {
      if (this.mc.options != null) {
         this.mc.options.keyShift.setDown(true);
         this.sneakHeld = true;
      }
   }

   private void releaseSneak() {
      if (this.sneakHeld && this.mc.options != null) {
         this.mc.options.keyShift.setDown(false);
      }

      this.sneakHeld = false;
   }

   private boolean ownPearlInColumn(BlockPos water) {
      if (this.mc.level != null && this.mc.player != null) {
         for (Entity e : this.mc.level.entitiesForRendering()) {
            if (e instanceof ThrownEnderpearl pearl) {
               Entity owner = pearl.getOwner();
               boolean mine = owner == this.mc.player || owner != null && owner.getUUID().equals(this.mc.player.getUUID());
               if (mine
                  && StashMoveLogic.pearlInColumn(pearl.getX(), pearl.getZ(), water.getX(), water.getZ(), 0.55)
                  && pearl.getY() >= water.getY() - 8.0
                  && pearl.getY() <= water.getY() + 1.6) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private AbstractContainerMenu containerHandler() {
      if (this.mc.player == null) {
         return null;
      } else {
         AbstractContainerMenu handler = this.mc.player.containerMenu;
         if (handler != null && handler != this.mc.player.inventoryMenu) {
            return StashMoveLogic.isSupportedContainer(handler instanceof ChestMenu, handler instanceof ShulkerBoxMenu) ? handler : null;
         } else {
            return null;
         }
      }
   }

   private boolean containerOpen() {
      return this.containerHandler() != null;
   }

   private void closeScreen() {
      if (this.mc.player != null && this.mc.screen != null) {
         this.mc.player.closeContainer();
      }
   }

   private boolean cursorEmpty() {
      if (this.mc.player == null) {
         return true;
      }

      AbstractContainerMenu h = this.mc.player.containerMenu;
      return h == null || h.getCarried().isEmpty();
   }

   private int cursorPearlCount() {
      if (this.mc.player == null) {
         return 0;
      }

      AbstractContainerMenu h = this.mc.player.containerMenu;
      if (h == null) {
         return 0;
      }

      ItemStack st = h.getCarried();
      return st.is(Items.ENDER_PEARL) ? st.getCount() : 0;
   }

   private int putbackSlot() {
      AbstractContainerMenu h = this.containerHandler();
      if (h == null) {
         return -1;
      }

      if (this.restockChestSlot >= 0 && this.restockChestSlot < h.slots.size()) {
         ItemStack st = h.getSlot(this.restockChestSlot).getItem();
         if (st.isEmpty() || st.is(Items.ENDER_PEARL)) {
            return this.restockChestSlot;
         }
      }

      int size = h.slots.size();

      for (int i = 0; i < size - 36; i++) {
         if (h.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private void clickSlot(int slot, ContainerInput type) {
      this.clickSlot(slot, type, 0);
   }

   private void clickSlot(int slot, ContainerInput type, int button) {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler != null) {
         this.mc.gameMode.handleContainerInput(handler.containerId, slot, button, type, this.mc.player);
      }
   }

   private StashMoveLogic.TakeOutcome takeFromContainer() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return StashMoveLogic.TakeOutcome.EMPTY;
      }

      if (this.oneTickTransfer.get()) {
         return this.takeAllInOneTick();
      }

      int size = handler.slots.size();
      boolean anyItem = false;

      for (int i = 0; i < size - 36; i++) {
         ItemStack stack = handler.getSlot(i).getItem();
         if (!stack.isEmpty()) {
            anyItem = true;
            if (!this.onlyShulker.get() || StashPearlLogic.isShulkerBoxId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
               this.clickSlot(i, ContainerInput.QUICK_MOVE);
               if (StashPearlLogic.isShulkerBoxId(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
                  StashStats.get().addShulkers(stack.getCount());
               }

               this.cooldown = Math.max(1, this.clickDelay.get());
               this.progress();
               return StashMoveLogic.takeOutcome(anyItem, true);
            }
         }
      }

      return StashMoveLogic.takeOutcome(anyItem, false);
   }

   private boolean inventoryFull() {
      Inventory inv = this.mc.player.getInventory();

      for (int i = 0; i < 36; i++) {
         if (inv.getItem(i).isEmpty()) {
            return false;
         }
      }

      return true;
   }

   private boolean inventoryEmpty() {
      Inventory inv = this.mc.player.getInventory();

      for (int i = 0; i < 36; i++) {
         if (!inv.getItem(i).isEmpty()) {
            return false;
         }
      }

      return true;
   }

   private boolean containerIsFull() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return false;
      }

      int size = handler.slots.size();

      for (int i = 0; i < size - 36; i++) {
         if (handler.getSlot(i).getItem().isEmpty()) {
            return false;
         }
      }

      return true;
   }

   private boolean containerEmpty() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return false;
      }

      int size = handler.slots.size();

      for (int i = 0; i < size - 36; i++) {
         if (!handler.getSlot(i).getItem().isEmpty()) {
            return false;
         }
      }

      return true;
   }

   private StashMoveLogic.TakeOutcome takeAllInOneTick() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return StashMoveLogic.TakeOutcome.EMPTY;
      }

      int size = handler.slots.size();
      boolean anyItem = false;
      boolean clicked = false;

      for (int i = 0; i < size - 36; i++) {
         ItemStack stack = handler.getSlot(i).getItem();
         if (!stack.isEmpty()) {
            anyItem = true;
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (!this.onlyShulker.get() || StashPearlLogic.isShulkerBoxId(itemId)) {
               if (StashPearlLogic.isShulkerBoxId(itemId)) {
                  StashStats.get().addShulkers(stack.getCount());
               }

               this.clickSlot(i, ContainerInput.QUICK_MOVE);
               clicked = true;
            }
         }
      }

      if (clicked) {
         this.cooldown = 2;
         this.progress();
      }

      return StashMoveLogic.takeOutcome(anyItem, clicked);
   }

   private boolean unloadAllInOneTick() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return false;
      }

      int size = handler.slots.size();
      boolean clicked = false;

      for (int i = size - 36; i < size; i++) {
         if (this.isUnloadCandidate(handler.getSlot(i).getItem())) {
            this.clickSlot(i, ContainerInput.QUICK_MOVE);
            clicked = true;
         }
      }

      if (clicked) {
         this.unloadedSomething = true;
         this.cooldown = 2;
         this.progress();
      }

      return clicked;
   }

   private boolean depositAllInOneTick() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return false;
      }

      int size = handler.slots.size();
      boolean clicked = false;

      for (int i = size - 36; i < size; i++) {
         ItemStack stack = handler.getSlot(i).getItem();
         if (!stack.isEmpty() && StashMoveLogic.shouldStoreInEnder(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
            this.clickSlot(i, ContainerInput.QUICK_MOVE);
            clicked = true;
         }
      }

      return clicked;
   }

   private boolean withdrawAllInOneTick() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return false;
      }

      int size = handler.slots.size();
      boolean clicked = false;

      for (int i = 0; i < size - 36; i++) {
         if (!handler.getSlot(i).getItem().isEmpty()) {
            this.clickSlot(i, ContainerInput.QUICK_MOVE);
            clicked = true;
         }
      }

      return clicked;
   }

   private int findInventorySlotToUnload() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = size - 36; i < size; i++) {
         ItemStack stack = handler.getSlot(i).getItem();
         if (this.isUnloadCandidate(stack)) {
            return i;
         }
      }

      return -1;
   }

   private boolean enderUsable() {
      return this.enderEnabled.get() && this.isMoverRole() && this.mc.player != null && this.mc.level != null;
   }

   private boolean enderChestOpen() {
      if (this.enderTarget != null && this.containerOpen()) {
         AbstractContainerMenu handler = this.containerHandler();
         if (!StashMoveLogic.isEnderScreenShape(handler instanceof ChestMenu, handler == null ? 0 : handler.slots.size())) {
            return false;
         } else {
            return !this.enderTarget.equals(this.openChest)
               ? false
               : this.mc.level != null && this.mc.level.getBlockState(this.enderTarget).getBlock() == Blocks.ENDER_CHEST;
         }
      } else {
         return false;
      }
   }

   private BlockPos resolveEnderTarget(boolean storageZone) {
      BlockPos coord = storageZone
         ? (this.mode.get() == StashMover.Mode.TRIO ? this.trioEnderStoreChest.get() : this.enderStoreChest.get())
         : (this.mode.get() == StashMover.Mode.TRIO ? this.trioEnderLootChest.get() : this.enderLootChest.get());
      boolean coordSet = coord != null && StashMoveLogic.isCoordSet(coord.getX(), coord.getY(), coord.getZ());
      if (coordSet) {
         boolean ok = this.mc.level != null && this.mc.level.getBlockState(coord).getBlock() == Blocks.ENDER_CHEST;
         if (ok) {
            this.debugMsg("[末影箱] 使用分区坐标指定的那台（" + (storageZone ? "存储区" : "取货区") + "）");
            return coord;
         }

         this.warnThrottled("末影箱分区坐标处不是末影箱（被挪走或填错？），本趟改用自动扫描");
      }

      return this.findNearbyEnderChest();
   }

   private BlockPos findNearbyEnderChest() {
      if (!this.enderUsable()) {
         return null;
      }

      if (this.enderChestCache != null) {
         if (this.mc.level.getBlockState(this.enderChestCache).getBlock() == Blocks.ENDER_CHEST) {
            return this.enderChestCache;
         }

         this.enderChestCache = null;
      }

      if (this.tick - this.enderChestCacheTick < 20L) {
         return null;
      }

      this.enderChestCacheTick = this.tick;
      int r = Math.max(2, this.enderSearchRadius.get());
      BlockPos base = this.mc.player.blockPosition();
      BlockPos best = null;
      double bestD = Double.MAX_VALUE;

      for (int dx = -r; dx <= r; dx++) {
         for (int dy = -r; dy <= r; dy++) {
            for (int dz = -r; dz <= r; dz++) {
               BlockPos p = base.offset(dx, dy, dz);
               if (this.mc.level.getBlockState(p).getBlock() == Blocks.ENDER_CHEST) {
                  double d = base.distSqr(p);
                  if (d < bestD) {
                     bestD = d;
                     best = p;
                  }
               }
            }
         }
      }

      this.enderChestCache = best;
      if (best != null) {
         this.debugMsg(
            "[末影箱] 附近找到一台，格距 "
               + String.format(Locale.ROOT, "%.1f", Math.sqrt(bestD))
               + "，眼→箱体 "
               + String.format(Locale.ROOT, "%.2f", this.eyeBoxDistance(best))
               + " 格（开箱距离 "
               + String.format(Locale.ROOT, "%.1f", this.openReach.get())
               + "）"
         );
      }

      return best;
   }

   private void invalidateEnderCache() {
      this.enderChestCache = null;
      this.enderChestCacheTick = 0L;
   }

   private boolean hasLootToDeposit() {
      if (this.mc.player == null) {
         return false;
      }

      Inventory inv = this.mc.player.getInventory();

      for (int i = 0; i < 36; i++) {
         ItemStack stack = inv.getItem(i);
         if (!stack.isEmpty() && StashMoveLogic.shouldStoreInEnder(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
            return true;
         }
      }

      return false;
   }

   private boolean tryEnterEnderPut(Runnable enterState) {
      if (!this.enderUsable() || this.enderPutDone) {
         return false;
      }

      if (!this.hasLootToDeposit()) {
         return false;
      }

      BlockPos ender = this.resolveEnderTarget(false);
      if (ender == null) {
         return false;
      }

      this.enderTarget = ender;
      this.enderStateStart = this.tick;
      this.enderCloseCount = 0;
      this.enderOpenLogged = false;
      this.closeScreen();
      enterState.run();
      this.debugMsg(
         "[末影箱] 背包满 → 先把货存进附近末影箱（眼→箱体 "
            + String.format(Locale.ROOT, "%.2f", this.eyeBoxDistance(ender))
            + " 格 / 开箱距离 "
            + String.format(Locale.ROOT, "%.1f", this.openReach.get())
            + "，"
            + (this.eyeBoxDistance(ender) <= this.openReach.get() ? "够得着" : "需要走近")
            + "）"
      );
      return true;
   }

   private boolean tryEnterEnderTake(Runnable enterState) {
      if (this.enderUsable() && this.enderPutDone && !this.enderTakeDone) {
         BlockPos ender = this.resolveEnderTarget(true);
         if (ender == null) {
            return false;
         }

         this.enderTarget = ender;
         this.enderStateStart = this.tick;
         this.enderCloseCount = 0;
         this.enderOpenLogged = false;
         enterState.run();
         this.debugMsg(
            "[末影箱] 背包卸空 → 去把末影箱里的货取出来（眼→箱体 "
               + String.format(Locale.ROOT, "%.2f", this.eyeBoxDistance(ender))
               + " 格 / 开箱距离 "
               + String.format(Locale.ROOT, "%.1f", this.openReach.get())
               + "）"
         );
         return true;
      } else {
         return false;
      }
   }

   private boolean enderPutTick() {
      if (this.enderTarget == null || this.mc.level.getBlockState(this.enderTarget).getBlock() != Blocks.ENDER_CHEST) {
         this.enderPutDone = true;
         return false;
      }

      if (this.tick - this.enderStateStart > 600L) {
         this.closeScreen();
         this.enderPutDone = true;
         this.warning("末影箱存货超时（30 秒），本趟不再存");
         return false;
      }

      if (!this.enderChestOpen()) {
         if (this.containerOpen()) {
            if (++this.enderCloseCount > 3) {
               this.closeScreen();
               this.enderPutDone = true;
               this.warning("末影箱界面识别异常（连续关掉 " + this.enderCloseCount + " 次非末影箱界面），本趟跳过中转；请确认末影箱位置没有被别的箱子挡住");
               return false;
            } else {
               this.debugMsg("[末影箱] 当前界面不是那台末影箱，先关掉（第 " + this.enderCloseCount + " 次）");
               this.closeScreen();
               this.cooldown = 5;
               return true;
            }
         } else if (!this.hasLootToDeposit()) {
            this.enderPutDone = true;
            return false;
         } else {
            this.goOpenChest(this.enderTarget, false);
            if (this.chestNoSpot.contains(this.enderTarget)) {
               this.closeScreen();
               this.enderPutDone = true;
               this.warning("末影箱四周没有可站的格子（或都超出开箱距离 " + String.format(Locale.ROOT, "%.1f", this.openReach.get()) + " 格），本趟跳过中转");
               return false;
            } else if (this.openAttempts >= 5) {
               this.closeScreen();
               this.enderPutDone = true;
               this.warning("末影箱打不开（已点 5 次），本趟跳过中转");
               return false;
            } else {
               return true;
            }
         }
      } else {
         if (!this.enderOpenLogged) {
            this.enderOpenLogged = true;
            this.enderCloseCount = 0;
            this.debugMsg("[末影箱] 界面已就绪（9x3 / 63 槽），开始存货");
         }

         if (this.oneTickTransfer.get()) {
            boolean full = this.containerIsFull();
            if (!full) {
               this.depositAllInOneTick();
            }

            this.closeScreen();
            this.enderPutDone = true;
            this.progress();
            if (full) {
               this.warning("末影箱已满（27 格），剩下的货继续背着走");
            }

            return false;
         } else if (this.containerIsFull()) {
            this.closeScreen();
            this.enderPutDone = true;
            this.warning("末影箱已满（27 格），剩下的货继续背着走");
            return false;
         } else {
            int slot = this.findEnderDepositSlot();
            if (slot < 0) {
               this.closeScreen();
               this.enderPutDone = true;
               return false;
            } else {
               this.clickSlot(slot, ContainerInput.QUICK_MOVE);
               this.cooldown = Math.max(1, this.clickDelay.get());
               this.progress();
               return true;
            }
         }
      }
   }

   private boolean enderTakeTick() {
      if (this.enderTarget == null || this.mc.level.getBlockState(this.enderTarget).getBlock() != Blocks.ENDER_CHEST) {
         this.enderTakeDone = true;
         return false;
      }

      if (this.tick - this.enderStateStart > 600L) {
         this.closeScreen();
         this.enderTakeDone = true;
         this.warning("末影箱取货超时（30 秒），剩余货物留在箱里");
         return false;
      }

      if (!this.enderChestOpen()) {
         if (!this.containerOpen()) {
            this.goOpenChest(this.enderTarget, false);
            if (this.chestNoSpot.contains(this.enderTarget)) {
               this.closeScreen();
               this.enderTakeDone = true;
               this.warning("末影箱四周没有可站的格子（或都超出开箱距离 " + String.format(Locale.ROOT, "%.1f", this.openReach.get()) + " 格），剩余货物留在箱里");
               return false;
            } else if (this.openAttempts >= 5) {
               this.closeScreen();
               this.enderTakeDone = true;
               this.warning("末影箱打不开（已点 5 次），剩余货物留在箱里");
               return false;
            } else {
               return true;
            }
         } else if (++this.enderCloseCount > 3) {
            this.closeScreen();
            this.enderTakeDone = true;
            this.warning("末影箱界面识别异常（连续关掉 " + this.enderCloseCount + " 次非末影箱界面），剩余货物留在箱里；请确认存储区末影箱位置");
            return false;
         } else {
            this.debugMsg("[末影箱] 当前界面不是那台末影箱，先关掉（第 " + this.enderCloseCount + " 次）");
            this.closeScreen();
            this.cooldown = 5;
            return true;
         }
      } else {
         if (!this.enderOpenLogged) {
            this.enderOpenLogged = true;
            this.enderCloseCount = 0;
            this.debugMsg("[末影箱] 界面已就绪（9x3 / 63 槽），开始取货");
         }

         if (this.oneTickTransfer.get()) {
            boolean room = this.findEmptyPlayerSlotInHandler() >= 0;
            boolean any = room && this.withdrawAllInOneTick();
            this.closeScreen();
            this.enderTakeDone = true;
            this.progress();
            if (!room) {
               this.warning("背包已满，取不了末影箱（请检查存储箱是否够空）");
            } else if (!any) {
               this.debugMsg("[末影箱] 是空的（本趟没存进去？），跳过");
            }

            return false;
         } else if (this.containerEmpty()) {
            this.closeScreen();
            this.enderTakeDone = true;
            this.debugMsg("[末影箱] 是空的（本趟没存进去？），跳过");
            return false;
         } else if (this.findEmptyPlayerSlotInHandler() < 0) {
            this.closeScreen();
            this.enderTakeDone = true;
            this.warning("背包已满，取不了末影箱（请检查存储箱是否够空）");
            return false;
         } else {
            int slot = this.findEnderWithdrawSlot();
            if (slot < 0) {
               this.closeScreen();
               this.enderTakeDone = true;
               return false;
            } else {
               this.clickSlot(slot, ContainerInput.QUICK_MOVE);
               this.cooldown = Math.max(1, this.clickDelay.get());
               this.progress();
               return true;
            }
         }
      }
   }

   private int findEnderDepositSlot() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = size - 36; i < size; i++) {
         ItemStack stack = handler.getSlot(i).getItem();
         if (!stack.isEmpty() && StashMoveLogic.shouldStoreInEnder(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString())) {
            return i;
         }
      }

      return -1;
   }

   private int findEnderWithdrawSlot() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = 0; i < size - 36; i++) {
         if (!handler.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private int findEmptyPlayerSlotInHandler() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = size - 36; i < size; i++) {
         if (handler.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private void resetEnderTrip() {
      this.enderPutDone = false;
      this.enderTakeDone = false;
      this.enderTarget = null;
      this.enderStateStart = 0L;
      this.enderCloseCount = 0;
      this.enderOpenLogged = false;
   }

   private boolean hasItemsToUnload() {
      Inventory inv = this.mc.player.getInventory();

      for (int i = 0; i < 36; i++) {
         if (this.isUnloadCandidate(inv.getItem(i))) {
            return true;
         }
      }

      return false;
   }

   private boolean isUnloadCandidate(ItemStack stack) {
      if (stack != null && !stack.isEmpty()) {
         String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
         return StashMoveLogic.shouldUnload(id, this.onlyShulker.get());
      } else {
         return false;
      }
   }

   private int findPearlSlotInContainer() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = 0; i < size - 36; i++) {
         if (handler.getSlot(i).getItem().is(Items.ENDER_PEARL)) {
            return i;
         }
      }

      return -1;
   }

   private int findPearlSlotInInventory() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = size - 36; i < size; i++) {
         if (handler.getSlot(i).getItem().is(Items.ENDER_PEARL)) {
            return i;
         }
      }

      return -1;
   }

   private int findEmptyInventorySlot() {
      AbstractContainerMenu handler = this.containerHandler();
      if (handler == null) {
         return -1;
      }

      int size = handler.slots.size();

      for (int i = size - 36; i < size; i++) {
         if (handler.getSlot(i).getItem().isEmpty()) {
            return i;
         }
      }

      return -1;
   }

   private int countPearls() {
      Inventory inv = this.mc.player.getInventory();
      int n = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack s = inv.getItem(i);
         if (s.is(Items.ENDER_PEARL)) {
            n += s.getCount();
         }
      }

      return n;
   }

   private int findPearlIndexMainInventory() {
      Inventory inv = this.mc.player.getInventory();

      for (int i = 9; i < 36; i++) {
         if (inv.getItem(i).is(Items.ENDER_PEARL)) {
            return i;
         }
      }

      return -1;
   }

   private int findPearlHotbarSlot() {
      Inventory inv = this.mc.player.getInventory();

      for (int i = 0; i < 9; i++) {
         if (inv.getItem(i).is(Items.ENDER_PEARL)) {
            return i;
         }
      }

      return -1;
   }

   private void walkToPrecise(BlockPos pos) {
      if (pos != null && !pos.equals(BlockPos.ZERO)) {
         if (!pos.equals(this.pathTarget)) {
            this.pathTarget = pos;
            this.pathGoal = null;
            this.pathStartTick = this.tick;
            this.pathToSince = this.tick;
            this.pathRetries = 0;
            if (PathManagers.get().isPathing()) {
               PathManagers.get().stop();
            }

            PathManagers.get().moveToPrecise(pos);
         } else if (this.tick - this.pathToSince > 400L) {
            this.enterStuck("走位超时（20 秒没到），请检查路是否被堵");
         } else {
            if (!PathManagers.get().isPathing() && this.tick - this.pathStartTick > 20L) {
               this.pathStartTick = this.tick;
               PathManagers.get().moveToPrecise(pos);
            }
         }
      }
   }

   private void clearPathTarget() {
      this.pathTarget = null;
      this.pathGoal = null;
      this.resetApproachTimer();
   }

   private void applyGoal(BlockPos pos, StashMover.PathGoal goal) {
      if (goal == StashMover.PathGoal.PRECISE) {
         PathManagers.get().moveToPrecise(pos);
      } else {
         PathManagers.get().moveToNear(pos, 1);
      }
   }

   private void pathTo(BlockPos pos, StashMover.PathGoal goal) {
      if (pos != null && !pos.equals(BlockPos.ZERO)) {
         if (!pos.equals(this.pathTarget) || this.pathGoal != goal) {
            this.pathTarget = pos;
            this.pathGoal = goal;
            this.pathStartTick = this.tick;
            this.pathRetries = 0;
            if (PathManagers.get().isPathing()) {
               PathManagers.get().stop();
            }

            this.applyGoal(pos, goal);
         } else if (PathManagers.get().isPathing()) {
            if (this.tick - this.pathStartTick > 240L && this.pathRetries < 2) {
               this.pathRetries++;
               this.pathStartTick = this.tick;
               PathManagers.get().stop();
               this.applyGoal(pos, goal);
               this.debugMsg("寻路超时，重设目标（第 " + this.pathRetries + " 次）");
            }
         } else {
            if (this.tick - this.pathStartTick > 20L) {
               this.pathStartTick = this.tick;
               this.applyGoal(pos, goal);
            }
         }
      }
   }

   private double eyeBoxDistance(BlockPos pos) {
      return this.mc.player != null && pos != null ? Math.sqrt(new AABB(pos).distanceToSqr(this.mc.player.getEyePosition())) : Double.MAX_VALUE;
   }

   private double eyeBoxDistanceAt(BlockPos feet, BlockPos chest) {
      Vec3 eye = new Vec3(feet.getX() + 0.5, feet.getY() + 1.62, feet.getZ() + 0.5);
      return Math.sqrt(new AABB(chest).distanceToSqr(eye));
   }

   private boolean canOpenFromHere(BlockPos pos) {
      return this.eyeBoxDistance(pos) <= this.openReach.get();
   }

   private StashMover.ChestApproach findChestApproach(BlockPos chest) {
      if (this.mc.level != null && this.mc.player != null && chest != null) {
         BlockState chestState = this.mc.level.getBlockState(chest);
         if (!(chestState.getBlock() instanceof ChestBlock)
            && !(chestState.getBlock() instanceof ShulkerBoxBlock)
            && !(chestState.getBlock() instanceof EnderChestBlock)) {
            return null;
         }

         if (this.chestNoSpot.contains(chest)) {
            return null;
         }

         StashMover.ChestApproach cached = this.chestApproachCache.get(chest);
         if (cached != null && this.isStandable(cached.spot()) && !this.isSpotFailed(chest, cached.spot())) {
            return cached;
         }

         BlockPos partner = this.chestPartner(chest);
         List<int[]> cands = new ArrayList<>(StashChestSpotLogic.candidates(chest.getX(), chest.getY(), chest.getZ()));
         BlockPos feet = this.mc.player.blockPosition();

         for (Direction h : HORIZONTAL_DIRS) {
            BlockPos n = feet.relative(h);
            cands.add(new int[]{n.getX(), n.getY(), n.getZ()});
         }

         for (int pass = 0; pass < 2; pass++) {
            StashMover.ChestApproach best = null;
            double bestScore = Double.MAX_VALUE;

            for (int[] c : cands) {
               BlockPos p = new BlockPos(c[0], c[1], c[2]);
               if ((pass != 0 || !this.isSpotFailed(chest, p)) && this.isStandable(p) && !(this.eyeBoxDistanceAt(p, chest) > this.openReach.get())) {
                  boolean los = this.hasLineOfSight(p, chest, partner);
                  double distSq = this.mc.player.blockPosition().distSqr(p);
                  double score = StashChestSpotLogic.score(los, distSq, c[1] - chest.getY());
                  if (score < bestScore) {
                     bestScore = score;
                     best = new StashMover.ChestApproach(p, los);
                  }
               }
            }

            if (best != null) {
               this.chestApproachCache.put(chest, best);
               double dist = Math.hypot(this.mc.player.getX() - (best.spot().getX() + 0.5), this.mc.player.getZ() - (best.spot().getZ() + 0.5));
               this.debugMsg("[接近] 落脚点" + (best.los() ? "有视线" : "无视线（发包开箱）") + "，水平距 " + String.format(Locale.ROOT, "%.1f", dist) + " 格");
               return best;
            }

            if (pass != 0 || !this.clearFailedSpots(chest)) {
               break;
            }

            this.debugMsg("[接近] 周围格子都试过一轮，重新逐个再试");
         }

         this.chestNoSpot.add(chest);
         this.chestApproachCache.remove(chest);
         this.debugMsg("[接近] 箱子四周 3 格内没有可站的格子 → 跳过（绝不站到箱子正上方）");
         return null;
      } else {
         return null;
      }
   }

   private boolean isSpotFailed(BlockPos chest, BlockPos spot) {
      LinkedHashMap<BlockPos, Long> failed = this.chestFailedSpots.get(chest);
      if (failed == null) {
         return false;
      }

      failed.values().removeIf(t -> this.tick - t > 1200L);
      return failed.containsKey(spot);
   }

   private boolean clearFailedSpots(BlockPos chest) {
      LinkedHashMap<BlockPos, Long> failed = this.chestFailedSpots.get(chest);
      if (failed != null && !failed.isEmpty()) {
         failed.clear();
         return true;
      } else {
         return false;
      }
   }

   private void markSpotFailed(BlockPos chest, BlockPos spot, String reason) {
      if (chest != null && spot != null) {
         this.chestFailedSpots.computeIfAbsent(chest, k -> new LinkedHashMap<>()).put(spot.immutable(), this.tick);
         this.chestApproachCache.remove(chest);
         this.debugMsg("[接近] 落脚点不行（" + reason + "）→ 换下一格");
      }
   }

   private boolean waitStorageDrain(BlockPos chest) {
      if (this.storageFullWaitStart == 0L || this.storageFullWaitChest == null || !chest.equals(this.storageFullWaitChest)) {
         this.storageFullWaitStart = this.tick;
         this.storageFullWaitChest = chest;
      }

      this.progress();
      long waitedSec = (this.tick - this.storageFullWaitStart) / 20L;
      this.warnThrottled("存储箱已满，等漏斗吸走物品（已等 " + waitedSec + " 秒，超时 180 秒）…");
      return waitedSec < 180L;
   }

   private boolean hasLineOfSight(BlockPos spot, BlockPos chest, BlockPos partner) {
      if (this.mc.level != null && this.mc.player != null) {
         Vec3 from = new Vec3(spot.getX() + 0.5, spot.getY() + 1.62, spot.getZ() + 0.5);
         Vec3 to = Vec3.atCenterOf(chest);
         BlockHitResult hit = this.mc.level.clip(new ClipContext(from, to, Block.COLLIDER, Fluid.NONE, this.mc.player));
         if (hit == null) {
            return false;
         }

         BlockPos hp = hit.getBlockPos();
         return hp.equals(chest) || partner != null && hp.equals(partner);
      } else {
         return false;
      }
   }

   private void stopApproachPath() {
      if (PathManagers.get().isPathing()) {
         PathManagers.get().stop();
      }

      this.releaseMovementKeys();
      this.clearPathTarget();
   }

   private void resetApproachTimer() {
      this.approachChest = null;
      this.approachStartTick = 0L;
   }

   private boolean approachForOpen(BlockPos pos) {
      if (pos == null || pos.equals(BlockPos.ZERO) || this.mc.player == null) {
         return false;
      } else if (this.canOpenFromHere(pos)) {
         this.stopApproachPath();
         return true;
      } else {
         this.pathTo(pos, StashMover.PathGoal.NEAR);
         return false;
      }
   }

   private boolean goOpenChest(BlockPos chest) {
      return this.goOpenChest(chest, true);
   }

   private boolean goOpenChest(BlockPos chest, boolean critical) {
      if (chest != null && !chest.equals(BlockPos.ZERO)) {
         StashMover.Approach a = this.approachChest(chest);
         if (a == StashMover.Approach.IN_RANGE) {
            this.openChestAt(chest);
            return true;
         }

         if (a == StashMover.Approach.NO_SPOT) {
            if (this.chestQueue.contains(chest)) {
               this.blacklistChest(chest);
               this.openChest = null;
               this.debugMsg("[接近] 已跳过这个箱子（四周没有落脚点）");
            } else if (critical) {
               this.enterStuck("箱子周围 3 格内没有可站的格子（不会站到箱子正上方），请检查结构");
            } else {
               this.warnThrottled("末影箱旁边没有可站的格子，本趟跳过末影箱中转");
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private StashMover.Approach approachChest(BlockPos pos) {
      if (pos != null && !pos.equals(BlockPos.ZERO) && this.mc.player != null) {
         int tries = pos.equals(this.openChest) ? this.openAttempts : 0;
         if (tries >= 2 && this.tick - this.lastSpotRotateTick > 40L) {
            StashMover.ChestApproach cur = this.chestApproachCache.get(pos);
            if (cur != null) {
               this.lastSpotRotateTick = this.tick;
               this.approachStartTick = this.tick;
               this.markSpotFailed(pos, cur.spot(), "点了 " + tries + " 次没开");
            }
         }

         if (this.canOpenFromHere(pos)) {
            this.stopApproachPath();
            return StashMover.Approach.IN_RANGE;
         }

         BlockState posState = this.mc.level.getBlockState(pos);
         if (!(posState.getBlock() instanceof ChestBlock)
            && !(posState.getBlock() instanceof ShulkerBoxBlock)
            && !(posState.getBlock() instanceof EnderChestBlock)) {
            return StashMover.Approach.MOVING;
         }

         StashMover.ChestApproach approach = this.findChestApproach(pos);
         if (approach == null) {
            this.resetApproachTimer();
            return StashMover.Approach.NO_SPOT;
         }

         if (!pos.equals(this.approachChest)) {
            this.approachChest = pos;
            this.approachStartTick = this.tick;
         } else if (this.tick - this.approachStartTick > 600L) {
            if (this.chestQueue.contains(pos)) {
               this.warning("走到箱子旁边超时（30 秒），跳过这个箱子");
               this.resetApproachTimer();
               this.blacklistChest(pos);
               return StashMover.Approach.NO_SPOT;
            }

            this.warning("走到箱子旁边超时（30 秒），换一个落脚点重走");
            StashMover.ChestApproach original = approach;
            this.markSpotFailed(pos, approach.spot(), "30 秒走不到");
            this.resetApproachTimer();
            approach = this.findChestApproach(pos);
            if (approach == null) {
               approach = original;
            }
         }

         BlockPos spot = approach.spot();
         double distSq = this.mc.player.blockPosition().distSqr(spot);
         this.pathTo(spot, distSq <= 64.0 ? StashMover.PathGoal.PRECISE : StashMover.PathGoal.NEAR);
         return StashMover.Approach.MOVING;
      } else {
         return StashMover.Approach.NO_SPOT;
      }
   }

   private void openChestAt(BlockPos pos) {
      if (pos != null) {
         if (!pos.equals(this.openChest)) {
            this.openAttempts = 0;
            if (this.debug.get()) {
               this.info("[开箱] 换目标，失败计数归零");
            }
         }

         this.openChest = pos;
         if (this.approachChest(pos) == StashMover.Approach.IN_RANGE) {
            if (this.openAttempts >= 8) {
               this.enterStuck("连续 8 次都打不开箱子（检查是否被方块挡住或位置填错）");
            } else {
               this.openAttempts++;
               Vec3 center = Vec3.atCenterOf(pos);
               this.debugMsg(
                  "[开箱] 点击第 "
                     + this.openAttempts
                     + " 次（眼→箱体 "
                     + String.format(Locale.ROOT, "%.2f", this.eyeBoxDistance(pos))
                     + " / 上限 "
                     + String.format(Locale.ROOT, "%.1f", this.openReach.get())
                     + "，界面="
                     + (this.mc.screen == null ? "无" : this.mc.screen.getClass().getSimpleName())
                     + "）"
               );
               this.realClick(pos);
               this.cooldown = 15;
               this.progress();
            }
         }
      }
   }

   private BlockPos nextLootChest() {
      StashMover.ChestMode m = this.mode.get() == StashMover.Mode.TRIO ? this.sourceChestMode.get() : this.chestMode.get();

      return switch (m) {
         case AUTO -> this.nextFromQueue(false);
         case SINGLE -> {
            BlockPos t = this.mode.get() == StashMover.Mode.TRIO ? this.sourceTarget.get() : this.targetChest.get();
            yield !t.equals(BlockPos.ZERO) && !this.blacklist.contains(t) && !this.isSkipped(t) ? t : null;
         }
         case RANGE -> this.nextFromQueue(true);
      };
   }

   private BlockPos nextFromQueue(boolean ranged) {
      if (this.chestQueue.isEmpty() || this.queueIndex >= this.chestQueue.size()) {
         this.chestQueue.clear();
         this.queueIndex = 0;
         if (ranged) {
            BlockPos a = this.mode.get() == StashMover.Mode.TRIO ? this.sourcePos1.get() : this.pos1.get();
            BlockPos b = this.mode.get() == StashMover.Mode.TRIO ? this.sourcePos2.get() : this.pos2.get();
            if (a.equals(BlockPos.ZERO) || b.equals(BlockPos.ZERO)) {
               return null;
            }

            this.scanChestsInBox(a, b, this.chestQueue, false);
         } else {
            BlockPos center = this.mc.player.blockPosition();
            this.scanChestsInBox(
               center.offset(-this.searchDistance.get(), -this.searchDistance.get(), -this.searchDistance.get()),
               center.offset(this.searchDistance.get(), this.searchDistance.get(), this.searchDistance.get()),
               this.chestQueue,
               this.ignoreSingleChest.get()
            );
            this.chestQueue.sort((x, y) -> Double.compare(this.mc.player.blockPosition().distSqr(x), this.mc.player.blockPosition().distSqr(y)));
         }

         this.chestQueue.removeIf(this::isStoreSideChest);
         if (this.chestQueue.isEmpty()) {
            return null;
         }
      }

      while (
         this.queueIndex < this.chestQueue.size()
            && (this.blacklist.contains(this.chestQueue.get(this.queueIndex)) || this.isSkipped(this.chestQueue.get(this.queueIndex)))
      ) {
         this.queueIndex++;
      }

      BlockPos firstAny = null;
      int looked = 0;

      for (int i = this.queueIndex; i < this.chestQueue.size() && looked < 4; i++) {
         BlockPos p = this.chestQueue.get(i);
         if (!this.blacklist.contains(p) && !this.isSkipped(p)) {
            looked++;
            if (firstAny == null) {
               firstAny = p;
            }

            StashMover.ChestApproach a = this.findChestApproach(p);
            if (a != null && a.los()) {
               this.queueIndex = i;
               return p;
            }
         }
      }

      return firstAny;
   }

   private void scanChestsInBox(BlockPos a, BlockPos b, List<BlockPos> out, boolean skipSingle) {
      int minX = Math.min(a.getX(), b.getX());
      int maxX = Math.max(a.getX(), b.getX());
      int minY = Math.min(a.getY(), b.getY());
      int maxY = Math.max(a.getY(), b.getY());
      int minZ = Math.min(a.getZ(), b.getZ());
      int maxZ = Math.max(a.getZ(), b.getZ());
      Set<BlockPos> seen = new HashSet<>();

      for (int x = minX; x <= maxX; x++) {
         for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
               BlockPos p = new BlockPos(x, y, z);
               BlockState state = this.mc.level.getBlockState(p);
               if (state.getBlock() instanceof ChestBlock) {
                  ChestType type = state.getValue(ChestBlock.TYPE);
                  if (type == ChestType.SINGLE) {
                     if (!skipSingle) {
                        out.add(p);
                     }
                  } else if (!seen.contains(p)) {
                     Direction facing = state.getValue(ChestBlock.FACING);
                     int[] off = StashMoveLogic.chestOtherHalfOffset(type == ChestType.LEFT, facing.getStepX(), facing.getStepZ());
                     BlockPos other = p.offset(off[0], 0, off[1]);
                     seen.add(p);
                     seen.add(other);
                     out.add(p);
                  }
               }
            }
         }
      }
   }

   private void blacklistChest(BlockPos pos) {
      if (pos != null) {
         this.blacklist.add(pos);
         BlockPos partner = this.chestPartner(pos);
         if (partner != null) {
            this.blacklist.add(partner);
         }
      }
   }

   private void skipChest(BlockPos pos) {
      if (pos != null) {
         this.skippedUntil.put(pos, this.tick + 200L);
         this.debugMsg("[取货] 箱内有物品但不符合过滤条件，跳过（10 秒后可重试）");
      }
   }

   private int filteredCount() {
      if (this.skippedUntil.isEmpty()) {
         return 0;
      }

      this.skippedUntil.entrySet().removeIf(e -> this.tick >= e.getValue());
      return this.skippedUntil.size();
   }

   private boolean isSkipped(BlockPos pos) {
      if (pos == null) {
         return false;
      } else {
         Long until = this.skippedUntil.get(pos);
         if (until == null) {
            return false;
         } else if (this.tick >= until) {
            this.skippedUntil.remove(pos);
            return false;
         } else {
            return true;
         }
      }
   }

   private void warnFiltered() {
      this.progress();
      if (this.tick - this.lastFilteredWarnTick >= 600L) {
         this.lastFilteredWarnTick = this.tick;
         this.warning("待搬运箱区有 " + this.filteredCount() + " 个箱子不符合「只拿潜影盒」，已跳过（不会搬空它们）；如果这不是你要的，请关掉「只拿潜影盒」");
      }
   }

   private BlockPos findNearestLava(BlockPos center, int radius) {
      BlockPos best = null;
      double bestD = Double.MAX_VALUE;
      int r = Math.min(radius, 100);

      for (int dx = -r; dx <= r; dx += 3) {
         for (int dy = -r; dy <= r; dy += 3) {
            for (int dz = -r; dz <= r; dz += 3) {
               BlockPos p = center.offset(dx, dy, dz);
               if (this.mc.level.getBlockState(p).getBlock() == Blocks.LAVA) {
                  double d = center.distSqr(p);
                  if (d < bestD) {
                     bestD = d;
                     best = p;
                  }
               }
            }
         }
      }

      return best;
   }

   private void faceBlock(BlockPos pos) {
      Vec3 center = Vec3.atCenterOf(pos);
      double dx = center.x - this.mc.player.getX();
      double dz = center.z - this.mc.player.getZ();
      this.mc.player.setYRot((float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
      this.mc.player.setXRot((float)(-Math.toDegrees(Math.atan2(center.y - this.mc.player.getEyePosition().y, Math.sqrt(dx * dx + dz * dz)))));
   }

   private void releaseForward() {
      if (this.forwardHeld && this.mc.options != null) {
         this.mc.options.keyUp.setDown(false);
         this.forwardHeld = false;
      }
   }

   private void releaseMovementKeys() {
      this.releaseForward();
      this.releaseSneak();
      if (this.mc.options != null) {
         this.mc.options.keyDown.setDown(false);
         this.mc.options.keyJump.setDown(false);
      }

      this.backoffTicks = 0;
   }

   private void warnThrottled(String msg) {
      if (this.tick - this.warnCooldown > 100L) {
         this.warning(msg);
         this.warnCooldown = (int)Math.min(this.tick, 2147483647L);
      }
   }

   private void debugMsg(String msg) {
      if (this.debug.get()) {
         this.info(msg);
      }
   }

   private void setTrioState(StashMover.TrioState next, String why) {
      if (this.trioState != next) {
         StashMover.TrioState prev = this.trioState;
         this.trioState = next;
         if (this.debug.get()) {
            this.info("[三号][状态] " + prev + " → " + next + (why != null && !why.isEmpty() ? "（" + why + "）" : ""));
         }
      }
   }

   private void setThrowSub(int next, String why) {
      if (this.throwSub != next) {
         int prev = this.throwSub;
         this.throwSub = next;
         if (this.debug.get()) {
            this.info("[投掷] 子步骤 " + prev + " → " + next + " " + THROW_SUB_NAMES[next] + (why != null && !why.isEmpty() ? "（" + why + "）" : ""));
         }
      }
   }

   private void trioHeartbeat() {
      if (this.debug.get()) {
         if (this.tick - this.lastHeartbeatTick >= 40L) {
            this.lastHeartbeatTick = this.tick;
            BlockPos td = this.trioTrapdoor();
            String zone = this.trioZone == StashMoveLogic.Zone.SOURCE ? "待搬运箱区" : (this.trioZone == StashMoveLogic.Zone.STORE ? "存储箱区" : "未知区");
            String dist = "-";
            String door = "-";
            if (td != null && !td.equals(BlockPos.ZERO)) {
               Vec3 c = Vec3.atCenterOf(td.below(1));
               double d = Math.hypot(c.x - this.mc.player.getX(), c.z - this.mc.player.getZ());
               dist = String.format(Locale.ROOT, "%.2f", d);
               door = this.trapdoorIsOpenOrAbsent(td) ? "开" : "关";
            }

            String summary = zone
               + " 状态="
               + this.trioState
               + (this.trioState == StashMover.TrioState.THROW ? "(子步骤" + this.throwSub + ":" + THROW_SUB_NAMES[Math.min(this.throwSub, 6)] + ")" : "")
               + " 珍珠="
               + this.countPearls()
               + " 距柱心="
               + dist
               + " 活板门="
               + door
               + " 在水里="
               + (this.mc.player.isInWater() ? "是" : "否");
            if (summary.equals(this.lastHeartbeatSummary)) {
               if (this.tick - this.lastHeartbeatPrintTick < 200L) {
                  return;
               }

               this.info("[三号][心跳] 仍在 " + summary);
            } else {
               this.info("[三号][心跳] " + summary);
            }

            this.lastHeartbeatSummary = summary;
            this.lastHeartbeatPrintTick = this.tick;
         }
      }
   }

   private void enterStuck(String reason) {
      this.stuckReason = reason;
      this.nextAlarmTick = this.tick;
      if (this.mode.get() == StashMover.Mode.TRIO) {
         if (this.debug.get()) {
            this.info("[卡住] 区域=" + this.zoneName() + " 状态=" + this.trioState + " 子步骤=" + this.throwSub + " 珍珠=" + this.countPearls() + " 原因：" + reason);
         }

         this.trioState = StashMover.TrioState.STUCK;
      } else {
         this.moverState = StashMover.MoverState.STUCK;
      }

      this.releaseMovementKeys();
      PathManagers.get().stop();
      this.warning("自动搬运卡住：" + reason + "（已暂停，等手动处理）");
      this.nextAlarmTick = this.tick + 200L;
   }

   @EventHandler
   private void onRender(Render3DEvent event) {
      if (this.mc.player != null && this.mc.level != null) {
         Color green = new Color(0, 255, 0, 100);
         Color blue = new Color(0, 170, 255, 100);
         Color yellow = new Color(255, 255, 0, 100);
         Color orange = new Color(255, 140, 0, 100);
         Color cyan = new Color(0, 255, 255, 100);
         Color source = new Color(255, 0, 200, 160);
         Color faint = new Color(255, 0, 200, 45);
         Color active = new Color(255, 255, 255, 220);
         if (this.isMoverRole()) {
            if (this.mode.get() == StashMover.Mode.MOVER) {
               this.drawIfSet(event, this.targetChest.get(), source);
               this.drawIfSet(event, this.trapdoor.get(), green);
               this.drawIfSet(event, this.pearlChest.get(), blue);
               this.drawIfSet(event, this.storeChest.get(), yellow);
            } else {
               this.drawIfSet(event, this.sourceTarget.get(), source);
               this.drawIfSet(event, this.sourceTrapdoor.get(), green);
               this.drawIfSet(event, this.storeTrapdoor.get(), green);
               this.drawIfSet(event, this.trioPearlChest.get(), blue);
               this.drawIfSet(event, this.trioStoreChest.get(), yellow);
            }

            for (BlockPos p : this.chestQueue) {
               if (!p.equals(this.openChest)) {
                  event.renderer.box(p, faint, faint, ShapeMode.Sides, 0);
               }
            }

            if (this.openChest != null && !this.openChest.equals(BlockPos.ZERO)) {
               event.renderer.box(this.openChest, active, active, ShapeMode.Both, 0);
            }

            for (BlockPos p : this.blacklist) {
               event.renderer.box(p, orange, orange, ShapeMode.Sides, 0);
            }
         }

         if (this.isPullerRole()) {
            for (String v : this.pearlPoints.get().values()) {
               int[] xyz = StashPearlLogic.parsePos(v);
               if (xyz != null) {
                  event.renderer.box(new BlockPos(xyz[0], xyz[1], xyz[2]), cyan, cyan, ShapeMode.Sides, 0);
               }
            }

            if (this.pullActive && this.pullPos != null) {
               event.renderer.box(this.pullPos, green, green, ShapeMode.Both, 0);
            }
         }
      }
   }

   private void drawIfSet(Render3DEvent event, BlockPos pos, Color color) {
      if (pos != null && !pos.equals(BlockPos.ZERO)) {
         event.renderer.box(pos, color, color, ShapeMode.Both, 0);
      }
   }

   private enum Approach {
      IN_RANGE,
      MOVING,
      NO_SPOT;
   }

   public enum ChatCommand {
      SLASH_M("/m"),
      TELL("/tell");

      private final String label;

      ChatCommand(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }

   private record ChestApproach(BlockPos spot, boolean los) {
   }

   public enum ChestMode {
      AUTO("自动搜索"),
      SINGLE("单箱子"),
      RANGE("区域框选");

      private final String label;

      ChestMode(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }

   public enum Mode {
      MOVER("搬运端 · 双号"),
      PEARL("拉珍珠端 · 双号"),
      TRIO("三号模式");

      private final String label;

      Mode(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }

   private enum MoverState {
      ZONE_CHECK,
      LOOT,
      ENDER_PUT,
      SEND,
      WAIT_ACK,
      WAIT_TELEPORT,
      ARRIVE_WAIT,
      SETTLE,
      UNLOAD,
      ENDER_TAKE,
      TAKE_PEARL,
      THROW,
      PUT_BACK,
      CONFIRM_PEARL,
      SUICIDE_PREP,
      SUICIDE_LAVA,
      DEAD_WAIT,
      REFILL,
      STUCK;
   }

   private enum PathGoal {
      PRECISE,
      NEAR;
   }

   private enum SettlePurpose {
      ESCAPE,
      THROW;
   }

   public enum SuicideMode {
      COMMAND("指令"),
      LAVA("岩浆");

      private final String label;

      SuicideMode(String label) {
         this.label = label;
      }

      @Override
      public String toString() {
         return this.label;
      }
   }

   private enum ThrowSeq {
      RUNNING,
      DONE,
      NO_PEARL,
      FAILED;
   }

   private enum TrioState {
      ARRIVE_WAIT,
      SETTLE,
      RESTOCK,
      THROW,
      LOOT,
      ENDER_PUT,
      UNLOAD,
      ENDER_TAKE,
      SEND,
      WAIT_TELEPORT,
      STUCK,
      REFILL;
   }
}

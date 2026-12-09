package dev.skillcontrol.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yesman.epicskills.neoforge.attachment.SkillTreeProgression.NodeState;
import com.yesman.epicskills.registry.entry.EpicSkillsAttachmentTypes;
import com.yesman.epicskills.skilltree.SkillTree;
import dev.skillcontrol.SkillPolicy;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import yesman.epicfight.registry.entries.EpicFightSkills;

@EventBusSubscriber(modid = "ef_skill_control_tests")
@PrefixGameTestTemplate(false)
public final class SkillTreeGameTests {
    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("epicskills")) event.register(SkillTreeGameTests.class);
    }

    @GameTest(template = "empty", templateNamespace = "ef_skill_control_tests", timeoutTicks = 200)
    public static void skillTreeRestrictions(GameTestHelper helper) throws CommandSyntaxException {
        var level = helper.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.fromString("be61b067-4497-4a63-acc8-bb7edc1d7bcf"), "TreePolicyTest"));
        var progression = player.getData(EpicSkillsAttachmentTypes.SKILL_TREE_PROGRESSION);
        var points = player.getData(EpicSkillsAttachmentTypes.ABILITY_POINTS);
        var tree = level.holderLookup(SkillTree.SKILL_TREE_REGISTRY_KEY).getOrThrow(ResourceKey.create(
                SkillTree.SKILL_TREE_REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("epicskills", "battleborn")));
        var roll = EpicFightSkills.ROLL.get();
        var step = EpicFightSkills.STEP.get();
        var phantomAscent = EpicFightSkills.PHANTOM_ASCENT.get();
        var technician = EpicFightSkills.TECHNICIAN.get();
        var emergencyEscape = EpicFightSkills.EMERGENCY_ESCAPE.get();
        var original = SkillPolicy.localDisabled();
        try {
            points.setAbilityPoints(10);
            SkillPolicy.setLocalPolicy(Set.of(roll.getRegistryName()));
            progression.reload(false);
            helper.assertTrue(!progression.canUnlockNode(tree, roll, points, true), "Disabled unlock must fail");
            helper.assertTrue(points.getAbilityPoints() == 10, "Denied unlock must not spend points");

            var commands = level.getServer().getCommands().getDispatcher();
            try {
                commands.execute("skilltree unlock @s epicskills:battleborn epicfight:roll true",
                        player.createCommandSourceStack().withPermission(4));
                helper.fail("Forced unlock must fail");
            } catch (CommandSyntaxException denied) {
                helper.assertTrue(denied.getRawMessage() instanceof Component message
                                && message.getContents() instanceof TranslatableContents contents
                                && contents.getKey().equals("commands.epicskills.skilltree_progression.unlock.failed"),
                        "The unlock command must reject the node, not fail to parse");
            }
            progression.unlockNode(tree, roll);
            helper.assertTrue(progression.getNodeState(tree, roll) == NodeState.UNLOCKABLE, "Direct unlock must fail");
            helper.assertTrue(progression.canUnlockNode(tree, phantomAscent, points, true) && points.getAbilityPoints() == 5,
                    "Phantom Ascent must cost five points and no longer require Roll");
            progression.unlockNode(tree, phantomAscent);
            helper.assertTrue(progression.getNodeState(tree, roll) == NodeState.UNLOCKABLE,
                    "Buying a dependent node must not buy the disabled prerequisite");
            helper.assertTrue(progression.canLockNode(tree, roll), "The disabled prerequisite must not have a dependent node");
            progression.lockNode(tree, roll, false);
            helper.assertTrue(progression.getNodeState(tree, phantomAscent) == NodeState.UNLOCKED,
                    "Locking a disabled prerequisite must not lock the purchased node");

            helper.assertTrue(progression.getNodeState(tree, emergencyEscape) == NodeState.LOCKED,
                    "Emergency Escape must still require Technician");
            helper.assertTrue(progression.canUnlockNode(tree, step, points, true), "Enabled unlock must succeed");
            progression.unlockNode(tree, step);
            helper.assertTrue(progression.canUnlockNode(tree, technician, points, true), "Technician must unlock after Step");
            progression.unlockNode(tree, technician);
            helper.assertTrue(progression.getNodeState(tree, emergencyEscape) == NodeState.UNLOCKABLE,
                    "Emergency Escape must unlock after its remaining prerequisite is met");
            helper.assertTrue(points.getAbilityPoints() == 2 && !progression.canUnlockNode(tree, emergencyEscape, points, true),
                    "A missing prerequisite must not reduce the point cost");

            CompoundTag save = new CompoundTag();
            progression.serializeTo(save);
            progression.reload(false);
            progression.deserializeFrom(save);
            helper.assertTrue(progression.getNodeState(tree, phantomAscent) == NodeState.UNLOCKED,
                    "Save loading must preserve purchases beyond a disabled node");

            SkillPolicy.setLocalPolicy(Set.of());
            progression.reload(true);
            helper.assertTrue(progression.getNodeState(tree, emergencyEscape) == NodeState.LOCKED,
                    "A re-enabled prerequisite must apply to unpurchased nodes again");
            helper.assertTrue(progression.getNodeState(tree, phantomAscent) == NodeState.UNLOCKED,
                    "Re-enabling a prerequisite must preserve purchases");
            helper.assertTrue(progression.canUnlockNode(tree, roll, points, true), "The restored node must be purchasable");
            progression.unlockNode(tree, roll);
            SkillPolicy.setLocalPolicy(Set.of(roll.getRegistryName()));
            progression.reload(true);
            helper.assertTrue(progression.getNodeState(tree, roll) == NodeState.UNLOCKED, "A disabled node must retain its purchase");
            progression.lockTree(tree, false);
            helper.assertTrue(progression.getNodeState(tree, phantomAscent) != NodeState.UNLOCKED,
                    "A tree-wide lock must reach nodes behind a disabled prerequisite");
            helper.succeed();
        } finally {
            SkillPolicy.setLocalPolicy(original);
        }
    }

    @GameTest(template = "empty", templateNamespace = "ef_skill_control_tests", timeoutTicks = 200)
    public static void skillTreeImportedAndConditionalPrerequisites(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.fromString("6a7db51e-f7cf-4bb5-980d-fb31f9230013"), "TreeLinksTest"));
        var progression = player.getData(EpicSkillsAttachmentTypes.SKILL_TREE_PROGRESSION);
        var trees = level.holderLookup(SkillTree.SKILL_TREE_REGISTRY_KEY);
        var battleborn = trees.getOrThrow(ResourceKey.create(
                SkillTree.SKILL_TREE_REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("epicskills", "battleborn")));
        var infernalMight = trees.getOrThrow(ResourceKey.create(
                SkillTree.SKILL_TREE_REGISTRY_KEY, ResourceLocation.fromNamespaceAndPath("epicskills", "infernal_might")));
        var adaptiveSkin = EpicFightSkills.ADAPTIVE_SKIN.get();
        var original = SkillPolicy.localDisabled();
        try {
            SkillPolicy.setLocalPolicy(Set.of(EpicFightSkills.ENDURANCE.get().getRegistryName(),
                    EpicFightSkills.IMPACT_GUARD.get().getRegistryName(), EpicFightSkills.DEMOLITION_LEAP.get().getRegistryName()));
            progression.reload(false);
            helper.assertTrue(progression.getNodeState(infernalMight, adaptiveSkin) == NodeState.LOCKED,
                    "An imported prerequisite must not remove other prerequisites");
            progression.unlockNode(infernalMight, EpicFightSkills.FORBIDDEN_STRENGTH.get());
            helper.assertTrue(progression.getNodeState(infernalMight, adaptiveSkin) == NodeState.UNLOCKABLE,
                    "A disabled import must not block a node on another page");
            helper.assertTrue(progression.getNodeState(battleborn, EpicFightSkills.METEOR_SLAM.get()) == NodeState.LOCKED,
                    "Removing all prerequisites must not remove the node's unlock condition");
            helper.succeed();
        } finally {
            SkillPolicy.setLocalPolicy(original);
        }
    }
}

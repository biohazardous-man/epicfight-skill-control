package dev.skillcontrol.mixin.epicskills;

import com.mojang.datafixers.util.Pair;
import com.yesman.epicskills.neoforge.attachment.AbilityPoints;
import com.yesman.epicskills.neoforge.attachment.SkillTreeProgression.NodeState;
import com.yesman.epicskills.neoforge.attachment.SkillTreeProgression.TopDownTreeNode;
import com.yesman.epicskills.skilltree.SkillTree;
import dev.skillcontrol.SkillPolicy;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.network.EpicFightNetworkManager.PayloadBundleBuilder;
import yesman.epicfight.skill.Skill;

@Pseudo
@Mixin(targets = "com.yesman.epicskills.neoforge.attachment.SkillTreeProgression", remap = false)
public abstract class SkillTreeProgressionMixin {
    @Shadow @Final private Map<Holder.Reference<SkillTree>, Map<Skill, TopDownTreeNode>> nodes;
    @Shadow @Final private Map<Holder.Reference<SkillTree>, Map<Skill, TopDownTreeNode>> achievedNodes;
    @Shadow @Final private List<Pair<Holder.Reference<SkillTree>, TopDownTreeNode>> unlockAwaitingNodes;

    @Inject(method = "canUnlockNode(Lnet/minecraft/core/Holder$Reference;Lyesman/epicfight/skill/Skill;Lcom/yesman/epicskills/neoforge/attachment/AbilityPoints;Z)Z", at = @At("HEAD"), cancellable = true)
    private void skillcontrol$denyPurchase(Holder.Reference<SkillTree> tree, Skill skill, AbilityPoints points,
                                           boolean consume, CallbackInfoReturnable<Boolean> callback) {
        if (SkillPolicy.isDisabled(skill)) callback.setReturnValue(false);
    }

    @Inject(method = "unlockNode(Lnet/minecraft/core/Holder$Reference;Lyesman/epicfight/skill/Skill;)V", at = @At("HEAD"), cancellable = true)
    private void skillcontrol$denyUnlock(Holder.Reference<SkillTree> tree, Skill skill, CallbackInfo callback) {
        if (SkillPolicy.isDisabled(skill)) callback.cancel();
    }

    @Inject(method = "reload", at = @At("RETURN"))
    private void skillcontrol$initializeUnpurchasedNodes(boolean readOldData, CallbackInfo callback) {
        if (!readOldData) skillcontrol$refreshPrerequisites();
    }

    @Inject(method = "deserializeFrom", at = @At("RETURN"))
    private void skillcontrol$restoreUnpurchasedNodes(CompoundTag save, CallbackInfo callback) {
        skillcontrol$refreshPrerequisites();
    }

    @Unique
    private void skillcontrol$refreshPrerequisites() {
        // Keep the original links for save loading and saving.
        for (var entry : nodes.entrySet()) {
            var tree = entry.getKey();
            for (var node : entry.getValue().values()) {
                if (node.isImported() || SkillPolicy.isDisabled(node.nodeInfo().skill()) || node.nodeState() == NodeState.UNLOCKED) continue;

                boolean skippedParent = false;
                boolean parentsMet = true;
                for (var parent : node.parents()) {
                    if (SkillPolicy.isDisabled(parent.nodeInfo().skill())) {
                        skippedParent = true;
                    } else if (parent.nodeState() != NodeState.UNLOCKED) {
                        parentsMet = false;
                        break;
                    }
                }
                if (!parentsMet) {
                    node.setNodeState(NodeState.LOCKED, false, false);
                } else if (skippedParent && node.nodeState() == NodeState.LOCKED) {
                    var info = node.nodeInfo();
                    if (info.noUnlockConditions() || achievedNodes.get(tree).containsKey(info.skill())) {
                        node.setNodeState(NodeState.UNLOCKABLE, false, false);
                    } else if (info.unlockCondition() != null && !info.hasCustomUnlockCondition()) {
                        var waiting = Pair.of(tree, node);
                        if (!unlockAwaitingNodes.contains(waiting)) unlockAwaitingNodes.add(waiting);
                    }
                }
            }
        }
    }

    @Inject(method = "lambda$tick$8", at = @At("HEAD"), cancellable = true)
    private void skillcontrol$checkWaitingNode(ServerPlayer player, PayloadBundleBuilder payloads,
            Pair<Holder.Reference<SkillTree>, TopDownTreeNode> waiting, CallbackInfoReturnable<Boolean> callback) {
        var node = waiting.getSecond();
        if (SkillPolicy.isDisabled(node.nodeInfo().skill()) || node.nodeState() != NodeState.LOCKED) {
            callback.setReturnValue(true);
            return;
        }
        for (var parent : node.parents()) {
            if (!SkillPolicy.isDisabled(parent.nodeInfo().skill()) && parent.nodeState() != NodeState.UNLOCKED) {
                callback.setReturnValue(false);
                return;
            }
        }
    }

    @Redirect(method = "canLockNode(Lnet/minecraft/core/Holder$Reference;Lyesman/epicfight/skill/Skill;)Z",
            slice = @Slice(from = @At(value = "FIELD", target = "Lcom/yesman/epicskills/neoforge/attachment/SkillTreeProgression$TopDownTreeNode;children:Ljava/util/List;")),
            at = @At(value = "INVOKE", target = "Lcom/yesman/epicskills/neoforge/attachment/SkillTreeProgression$TopDownTreeNode;nodeState()Lcom/yesman/epicskills/neoforge/attachment/SkillTreeProgression$NodeState;"),
            require = 2)
    private NodeState skillcontrol$checkDependentNode(TopDownTreeNode child, Holder.Reference<SkillTree> tree, Skill parent) {
        return SkillPolicy.isDisabled(parent) || SkillPolicy.isDisabled(child.nodeInfo().skill()) ? NodeState.LOCKED : child.nodeState();
    }

    @Redirect(method = {"lockTree(Lnet/minecraft/core/Holder$Reference;Z)V",
            "processSyncPacket(Lcom/yesman/epicskills/network/client/ClientBoundSetTreeState;)V"},
            slice = @Slice(from = @At(value = "FIELD", target = "Lcom/yesman/epicskills/neoforge/attachment/SkillTreeProgression;rootNodes:Ljava/util/Map;")),
            at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object skillcontrol$lockAllNodes(Map<?, ?> roots, Object tree) {
        // A tree-wide lock must reach nodes behind skipped prerequisites.
        return (SkillPolicy.hasDisabledSkills() ? nodes : roots).get(tree);
    }
}

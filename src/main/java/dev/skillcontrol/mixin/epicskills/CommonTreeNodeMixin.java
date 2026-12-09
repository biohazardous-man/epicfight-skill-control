package dev.skillcontrol.mixin.epicskills;

import com.yesman.epicskills.neoforge.attachment.SkillTreeProgression.NodeState;
import com.yesman.epicskills.neoforge.attachment.SkillTreeProgression.TopDownTreeNode;
import dev.skillcontrol.SkillPolicy;
import java.util.List;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.yesman.epicskills.neoforge.attachment.SkillTreeProgression$CommonTreeNode", remap = false)
public abstract class CommonTreeNodeMixin {
    @Inject(method = "setNodeState", at = @At("HEAD"), cancellable = true)
    private void skillcontrol$denyPropagatedUnlock(NodeState state, boolean propagate, boolean modifyEquip, CallbackInfo callback) {
        // Save loading restores node states without propagation.
        if (propagate && state == NodeState.UNLOCKED
                && SkillPolicy.isDisabled(((TopDownTreeNode) (Object) this).nodeInfo().skill())) {
            callback.cancel();
        }
    }

    @Redirect(method = {"setNodeState", "lambda$setNodeState$3", "lambda$setNodeState$4"},
            at = @At(value = "INVOKE", target = "Lcom/yesman/epicskills/neoforge/attachment/SkillTreeProgression$TopDownTreeNode;nodeState()Lcom/yesman/epicskills/neoforge/attachment/SkillTreeProgression$NodeState;"),
            require = 3)
    private NodeState skillcontrol$checkPrerequisite(TopDownTreeNode parent) {
        return SkillPolicy.isDisabled(parent.nodeInfo().skill()) ? NodeState.UNLOCKED : parent.nodeState();
    }

    @Redirect(method = "setNodeState", at = @At(value = "INVOKE", target = "Ljava/util/List;forEach(Ljava/util/function/Consumer;)V"), require = 5)
    private void skillcontrol$propagateToVisibleNodes(List<TopDownTreeNode> links, Consumer<TopDownTreeNode> action) {
        if (!SkillPolicy.hasDisabledSkills()) {
            links.forEach(action);
        } else if (!SkillPolicy.isDisabled(((TopDownTreeNode) (Object) this).nodeInfo().skill())) {
            for (TopDownTreeNode node : links) {
                if (!SkillPolicy.isDisabled(node.nodeInfo().skill())) action.accept(node);
            }
        }
    }
}

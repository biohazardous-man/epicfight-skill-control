package dev.skillcontrol.mixin.epicskills.client;

import com.yesman.epicskills.client.gui.screen.SkillTreeScreen.TreePage.NodeButton;
import com.yesman.epicskills.neoforge.attachment.SkillTreeProgression.TopDownTreeNode;
import com.yesman.epicskills.skilltree.SkillTreeEntry.ParentLink;
import dev.skillcontrol.SkillPolicy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.skill.Skill;

@Pseudo
@Mixin(targets = "com.yesman.epicskills.client.gui.screen.SkillTreeScreen$TreePage", remap = false)
public abstract class TreePageMixin {
    @Inject(method = "lambda$new$1", at = @At("HEAD"), cancellable = true)
    private void skillcontrol$hideNode(Skill skill, TopDownTreeNode node, CallbackInfo callback) {
        if (SkillPolicy.isDisabled(skill)) callback.cancel();
    }

    @Inject(method = "lambda$new$0", at = @At("HEAD"), cancellable = true)
    private void skillcontrol$hideLink(NodeButton button, TopDownTreeNode node, ParentLink parent, CallbackInfo callback) {
        if (SkillPolicy.isDisabled(parent.parentSkill())) callback.cancel();
    }
}

package dev.skillcontrol.mixin.epicskills;

import com.yesman.epicskills.skilltree.SkillTree;
import dev.skillcontrol.SkillPolicy;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.skill.Skill;

@Pseudo
@Mixin(targets = "com.yesman.epicskills.server.commands.PlayerSkillTreeCommand", remap = false)
public abstract class SkillTreeCommandMixin {
    @Inject(method = "unlockTreeNode", at = @At("HEAD"), cancellable = true)
    private static void skillcontrol$denyCommandUnlock(ServerPlayer player, Holder.Reference<SkillTree> tree,
                                                       Holder<Skill> skill, boolean force, CallbackInfoReturnable<Boolean> callback) {
        if (SkillPolicy.isDisabled(skill.value())) callback.setReturnValue(false);
    }
}

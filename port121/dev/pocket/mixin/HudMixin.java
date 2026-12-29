package dev.pocket.mixin;
import net.minecraft.client.gui.render.state.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(net.minecraft.client.renderer.GameRenderer.class)
public interface HudMixin {
    @Accessor("guiRenderState") GuiRenderState pocket$gui();
}

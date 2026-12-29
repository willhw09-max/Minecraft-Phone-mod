package dev.pocket;

import java.util.List;
import net.minecraft.client.Minecraft;

/** Sample only the visible player entities in this client's current world. */
final class PhotoNearby {
    static List<String> list(Minecraft mc) {
        if(mc.level==null||mc.player==null||!mc.isWindowActive())return List.of();
        var self=mc.player;
        return mc.level.players().stream()
            .filter(p->p!=self&&!p.isSpectator()&&!p.isRemoved()&&!p.isInvisibleTo(self))
            .filter(p->self.distanceToSqr(p)<=16*16)
            .map(p->p.getGameProfile().name())
            .filter(Wire::name).distinct().sorted().toList();
    }
}
